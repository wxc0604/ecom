package com.ecom.ai.controller;

import com.ecom.ai.security.RequireLogin;
import com.ecom.ai.security.UserContext;
import com.ecom.ai.service.OrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 下单接口。
 *
 * 注意：confirm 只能由「用户点击确认」触发，绝不能让 Agent 工具直接调用。
 */
@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;

    // ============ 交易闭环 ============

    public record CreateFromCartRequest(Long addressId, String payChannel, String remark,
                                        Long userCouponId, String invoiceType,
                                        String invoiceTitle, String invoiceTaxNo, Integer usePoints) {
    }

    /** 从购物车创建待支付订单 */
    @RequireLogin
    @PostMapping("/create-from-cart")
    public ResponseEntity<?> createFromCart(@RequestBody CreateFromCartRequest req) {
        try {
            return ResponseEntity.ok(orderService.createFromCart(
                    UserContext.require(), req.addressId(), req.payChannel(), req.remark(),
                    req.userCouponId(), req.invoiceType(), req.invoiceTitle(), req.invoiceTaxNo(),
                    req.usePoints() == null ? 0 : req.usePoints()));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /** 我的订单列表 */
    @RequireLogin
    @GetMapping
    public List<OrderService.OrderSummary> list(@RequestParam(value = "status", required = false) String status) {
        return orderService.listOrders(UserContext.require(), status);
    }

    /** 订单详情 */
    @RequireLogin
    @GetMapping("/{orderNo}")
    public ResponseEntity<?> detail(@PathVariable String orderNo) {
        try {
            return ResponseEntity.ok(orderService.getDetail(UserContext.require(), orderNo));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /** 买家查自己订单的物流 */
    @RequireLogin
    @GetMapping("/{orderNo}/logistics")
    public ResponseEntity<?> logistics(@PathVariable String orderNo) {
        try {
            return ResponseEntity.ok(orderService.logistics(UserContext.require(), orderNo));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /** 用户取消待支付订单（回滚库存、归还优惠券） */
    @RequireLogin
    @PostMapping("/{orderNo}/cancel-pending")
    public ResponseEntity<?> cancelPending(@PathVariable String orderNo) {
        try {
            orderService.cancelPending(UserContext.require(), orderNo);
            return ResponseEntity.ok(Map.of("success", true, "status", "CLOSED"));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /** 模拟支付 */
    @RequireLogin
    @PostMapping("/{orderNo}/pay")
    public ResponseEntity<?> pay(@PathVariable String orderNo) {
        try {
            orderService.pay(UserContext.require(), orderNo);
            return ResponseEntity.ok(Map.of("success", true, "status", "PAID"));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /** 模拟发货（正式版由商户端触发） */
    @RequireLogin
    @PostMapping("/{orderNo}/ship")
    public ResponseEntity<?> ship(@PathVariable String orderNo) {
        try {
            orderService.ship(UserContext.require(), orderNo);
            return ResponseEntity.ok(Map.of("success", true, "status", "SHIPPED"));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /** 确认收货 */
    @RequireLogin
    @PostMapping("/{orderNo}/receive")
    public ResponseEntity<?> receive(@PathVariable String orderNo) {
        try {
            orderService.receive(UserContext.require(), orderNo);
            return ResponseEntity.ok(Map.of("success", true, "status", "DELIVERED"));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /** 查当前会话下最新的待确认订单，前端用来渲染确认卡片 */
    @GetMapping("/draft")
    public ResponseEntity<?> draft(@RequestParam("sessionId") String sessionId) {
        Long uid = UserContext.get();
        if (uid == null) {
            return ResponseEntity.status(401).body(Map.of("error", "请先登录"));
        }
        OrderService.OrderDraft d = orderService.findLatestDraft(uid, sessionId);
        return d == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(d);
    }

    /** 用户点「确认下单」→ 真正扣库存、生成已付款订单 */
    @PostMapping("/confirm")
    public ResponseEntity<?> confirm(@RequestParam("orderNo") String orderNo) {
        try {
            Long uid = UserContext.get();
            if (uid == null) {
                return ResponseEntity.status(401).body(Map.of("error", "请先登录"));
            }
            return ResponseEntity.ok(orderService.confirm(orderNo, uid));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 商品页「立即购买」：用户已在弹窗里确认规格和数量，直接下单。
     * 语义上等价于 prepare + confirm，放在一个事务里。
     */
    @PostMapping("/direct")
    public ResponseEntity<?> direct(@RequestParam("skuId") Long skuId,
                                    @RequestParam(value = "qty", defaultValue = "1") int qty,
                                    @RequestParam(value = "sessionId", required = false) String sessionId,
                                    @RequestParam(value = "addressId", required = false) Long addressId,
                                    @RequestParam(value = "payChannel", required = false) String payChannel,
                                    @RequestParam(value = "remark", required = false) String remark,
                                    @RequestParam(value = "userCouponId", required = false) Long userCouponId,
                                    @RequestParam(value = "invoiceType", required = false) String invoiceType,
                                    @RequestParam(value = "invoiceTitle", required = false) String invoiceTitle,
                                    @RequestParam(value = "invoiceTaxNo", required = false) String invoiceTaxNo,
                                    @RequestParam(value = "usePoints", defaultValue = "0") int usePoints) {
        try {
            Long uid = UserContext.get();
            if (uid == null) {
                return ResponseEntity.status(401).body(Map.of("error", "请先登录后再购买"));
            }
            if (addressId == null) {
                return ResponseEntity.badRequest().body(Map.of("error", "请选择收货地址"));
            }
            return ResponseEntity.ok(orderService.directBuy(
                    uid, sessionId, skuId, qty, addressId, payChannel, remark, userCouponId,
                    invoiceType, invoiceTitle, invoiceTaxNo, usePoints));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /** 用户点「取消」 */
    @PostMapping("/cancel")
    public ResponseEntity<?> cancel(@RequestParam("orderNo") String orderNo) {
        try {
            Long uid = UserContext.get();
            if (uid == null) {
                return ResponseEntity.status(401).body(Map.of("error", "请先登录"));
            }
            orderService.cancel(orderNo, uid);
            return ResponseEntity.ok(Map.of("status", "CANCELLED", "orderNo", orderNo));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }
}
