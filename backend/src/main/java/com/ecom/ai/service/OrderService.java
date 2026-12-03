package com.ecom.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.ecom.ai.entity.CartItem;
import com.ecom.ai.entity.Order;
import com.ecom.ai.entity.OrderItem;
import com.ecom.ai.entity.OrderLogistics;
import com.ecom.ai.entity.Product;
import com.ecom.ai.entity.Refund;
import com.ecom.ai.entity.Sku;
import com.ecom.ai.entity.UserAddress;
import com.ecom.ai.mapper.CartItemMapper;
import com.ecom.ai.mapper.OrderItemMapper;
import com.ecom.ai.mapper.OrderLogisticsMapper;
import com.ecom.ai.mapper.OrderMapper;
import com.ecom.ai.mapper.ProductMapper;
import com.ecom.ai.mapper.RefundMapper;
import com.ecom.ai.mapper.SkuMapper;
import com.ecom.ai.mapper.UserAddressMapper;
import com.ecom.ai.security.UserContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 下单闭环。
 *
 * 关键设计：AI 只能生成 DRAFT 订单，必须用户在前端确认后才扣库存。
 * 绝不允许模型自己把订单落成 PAID。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {

    private static final DateTimeFormatter NO_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final SkuMapper skuMapper;
    private final ProductMapper productMapper;
    private final RefundMapper refundMapper;
    private final OrderLogisticsMapper logisticsMapper;
    private final CartItemMapper cartMapper;
    private final UserAddressMapper addressMapper;
    private final CouponService couponService;
    private final com.ecom.ai.mapper.UserCouponMapper userCouponMapper;
    private final com.ecom.ai.mapper.UserMapper userMapper;
    private final com.ecom.ai.mapper.ShopMapper shopMapper;
    private final MessageService messageService;
    private final WalletService walletService;
    private final SeckillService seckillService;

    /** 积分抵扣规则：100 积分 = 1 元，最多抵订单金额的 20% */
    private static final int POINTS_PER_YUAN = 100;
    private static final BigDecimal MAX_POINTS_RATE = new BigDecimal("0.20");

    private record PointsResult(int points, BigDecimal discount) {
    }

    private PointsResult applyPoints(Long userId, BigDecimal payable, int requestedPoints) {
        if (requestedPoints <= 0) {
            return new PointsResult(0, BigDecimal.ZERO);
        }
        com.ecom.ai.entity.User user = userMapper.selectById(userId);
        int available = (user == null || user.getPoints() == null) ? 0 : user.getPoints();
        int usable = Math.min(requestedPoints, available);

        BigDecimal byPoints = BigDecimal.valueOf(usable)
                .divide(BigDecimal.valueOf(POINTS_PER_YUAN), 2, java.math.RoundingMode.DOWN);
        BigDecimal cap = payable.multiply(MAX_POINTS_RATE).setScale(2, java.math.RoundingMode.DOWN);
        BigDecimal discount = byPoints.min(cap);

        int used = discount.multiply(BigDecimal.valueOf(POINTS_PER_YUAN)).intValue();
        if (used <= 0) {
            return new PointsResult(0, BigDecimal.ZERO);
        }
        user.setPoints(available - used);
        userMapper.updateById(user);
        return new PointsResult(used, discount);
    }

    /** 待确认订单信息，给前端渲染卡片用 */
    public record OrderDraft(String orderNo, Long skuId, String productName, String spec,
                             int qty, BigDecimal unitPrice, BigDecimal totalAmount) {
    }

    /**
     * 生成待确认订单（DRAFT），只校验库存，不扣减。
     */
    @Transactional
    public OrderDraft prepare(Long userId, String sessionId, Long skuId, int qty) {
        return prepare(userId, sessionId, skuId, qty, null, null, null, null, null, null, null, 0);
    }

    /**
     * @param addressId    收货地址；AI 对话生成的草稿单可以为 null（用户在前端补）
     * @param payChannel   支付方式，可空
     * @param remark       买家留言，可空
     * @param userCouponId 使用的优惠券，可空
     */
    @Transactional
    public OrderDraft prepare(Long userId, String sessionId, Long skuId, int qty,
                              Long addressId, String payChannel, String remark, Long userCouponId,
                              String invoiceType, String invoiceTitle, String invoiceTaxNo,
                              int usePoints) {
        if (qty <= 0) {
            throw new IllegalArgumentException("购买数量必须大于 0");
        }

        Sku sku = skuMapper.selectById(skuId);
        if (sku == null || sku.getStatus() == null || sku.getStatus() != 1) {
            throw new IllegalArgumentException("该规格不存在或已下架");
        }
        if (sku.getStock() < qty) {
            throw new IllegalArgumentException("库存不足，当前仅剩 " + sku.getStock() + " 件");
        }

        Product product = productMapper.selectById(sku.getProductId());
        String productName = product == null ? "未知商品" : product.getName();
        BigDecimal total = sku.getPrice().multiply(BigDecimal.valueOf(qty));

        BigDecimal discount = BigDecimal.ZERO;
        if (userCouponId != null) {
            CouponService.CouponView coupon = couponService.requireUsable(userId, userCouponId, total);
            discount = couponService.calculate(coupon, total);
        }
        BigDecimal afterCoupon = total.subtract(discount).max(BigDecimal.ZERO);
        PointsResult pointResult = applyPoints(userId, afterCoupon, usePoints);
        BigDecimal payable = afterCoupon.subtract(pointResult.discount()).max(BigDecimal.ZERO);
        String orderNo = "SO" + LocalDateTime.now().format(NO_FMT)
                + ThreadLocalRandom.current().nextInt(100, 1000);

        Order order = new Order();
        order.setOrderNo(orderNo);
        // 用户身份由调用方（已校验登录态）传入，模型无法伪造
        order.setUserId(userId);
        order.setShopId(product == null ? null : product.getShopId());

        // 收货信息快照
        if (addressId != null) {
            UserAddress addr = addressMapper.selectById(addressId);
            if (addr == null || !addr.getUserId().equals(userId)) {
                throw new IllegalArgumentException("收货地址不存在");
            }
            order.setReceiver(addr.getReceiver());
            order.setReceiverPhone(addr.getPhone());
            order.setAddress(addr.getProvince() + addr.getCity() + addr.getDistrict() + addr.getDetail());
        }
        order.setSessionId(sessionId);
        order.setStatus("DRAFT");
        order.setPayChannel(payChannel);
        order.setRemark(remark);
        order.setInvoiceType(invoiceType == null || invoiceType.isBlank() ? "NONE" : invoiceType);
        order.setInvoiceTitle(invoiceTitle);
        order.setInvoiceTaxNo(invoiceTaxNo);
        order.setDiscountAmount(discount);
        order.setPointsUsed(pointResult.points());
        order.setPointsDiscount(pointResult.discount());
        order.setTotalAmount(payable);
        order.setCreatedAt(LocalDateTime.now());
        orderMapper.insert(order);

        if (userCouponId != null) {
            couponService.markUsed(userCouponId, orderNo);
        }

        OrderItem item = new OrderItem();
        item.setOrderId(order.getId());
        item.setSkuId(skuId);
        item.setProductName(productName);
        item.setSpec(sku.getSpec());
        item.setQty(qty);
        item.setPrice(sku.getPrice());
        orderItemMapper.insert(item);

        log.info("生成待确认订单 {} sku={} qty={}", orderNo, skuId, qty);
        return new OrderDraft(orderNo, skuId, productName, sku.getSpec(), qty, sku.getPrice(), payable);
    }

    /**
     * 用户确认下单：条件扣库存 + 状态流转，全在一个事务里。
     */
    @Transactional
    public OrderDraft confirm(String orderNo, Long userId) {
        Order order = orderMapper.selectOne(
                new LambdaQueryWrapper<Order>().eq(Order::getOrderNo, orderNo));
        if (order == null || !order.getUserId().equals(userId)) {
            throw new IllegalArgumentException("订单不存在：" + orderNo);
        }
        if (!"DRAFT".equals(order.getStatus())) {
            throw new IllegalStateException("订单状态是 " + order.getStatus() + "，不能重复确认");
        }

        OrderItem item = orderItemMapper.selectOne(
                new LambdaQueryWrapper<OrderItem>().eq(OrderItem::getOrderId, order.getId()));
        if (item == null) {
            throw new IllegalStateException("订单明细缺失，无法确认");
        }

        // 条件更新：stock >= qty 才扣，天然防超卖。不能用"先查再改"。
        int rows = skuMapper.update(null, new UpdateWrapper<Sku>()
                .setSql("stock = stock - " + item.getQty())
                .eq("id", item.getSkuId())
                .ge("stock", item.getQty()));

        if (rows == 0) {
            throw new IllegalStateException("库存不足，下单失败");
        }

        Order update = new Order();
        update.setId(order.getId());
        update.setStatus("PAID");
        orderMapper.updateById(update);

        log.info("订单已确认 {} 扣减 sku={} ×{}", orderNo, item.getSkuId(), item.getQty());
        return new OrderDraft(orderNo, item.getSkuId(), item.getProductName(), item.getSpec(),
                item.getQty(), item.getPrice(), order.getTotalAmount());
    }

    /**
     * 商品页「立即购买」：一步完成 生成 + 确认。
     * 用户是在弹窗里点了「确认支付」才调用，所以不需要再走 DRAFT 流程。
     */
    @Transactional
    public OrderDraft directBuy(Long userId, String sessionId, Long skuId, int qty,
                                Long addressId, String payChannel, String remark,
                                Long userCouponId, String invoiceType,
                                String invoiceTitle, String invoiceTaxNo, int usePoints) {
        OrderDraft draft = prepare(userId, sessionId, skuId, qty,
                addressId, payChannel, remark, userCouponId,
                invoiceType, invoiceTitle, invoiceTaxNo, usePoints);
        return confirm(draft.orderNo(), userId);
    }

    /** 取消待确认订单 */
    @Transactional
    public void cancel(String orderNo, Long userId) {
        Order order = orderMapper.selectOne(
                new LambdaQueryWrapper<Order>().eq(Order::getOrderNo, orderNo));
        if (order == null || !order.getUserId().equals(userId)) {
            throw new IllegalArgumentException("订单不存在：" + orderNo);
        }
        if (!"DRAFT".equals(order.getStatus())) {
            throw new IllegalStateException("只能取消待确认订单");
        }
        Order update = new Order();
        update.setId(order.getId());
        update.setStatus("CLOSED");
        orderMapper.updateById(update);
    }

    // ============ 售后 ============

    /**
     * 取消已付款但未发货的订单，并把库存还回去。
     */
    @Transactional
    public String cancelPaidOrder(String orderNo) {
        Order order = findOrder(orderNo);
        if (!"PAID".equals(order.getStatus())) {
            throw new IllegalStateException("当前订单状态是 " + statusText(order.getStatus())
                    + "，只有未发货的订单可以直接取消");
        }

        OrderItem item = findItem(order.getId());
        skuMapper.update(null, new UpdateWrapper<Sku>()
                .setSql("stock = stock + " + item.getQty())
                .eq("id", item.getSkuId()));

        updateStatus(order.getId(), "CLOSED");
        log.info("订单已取消并回滚库存 {}", orderNo);
        return "订单 " + orderNo + " 已取消，库存已回滚，退款将在 1-3 个工作日内原路退回。";
    }

    /**
     * 申请退款：PAID / SHIPPED / DELIVERED 都可以提交，进入 REFUNDING 等待审核。
     */
    @Transactional
    public String applyRefund(String orderNo, String reason) {
        Order order = findOrder(orderNo);

        if ("REFUNDING".equals(order.getStatus())) {
            throw new IllegalStateException("该订单已经在退款处理中，请耐心等待审核");
        }
        if ("CLOSED".equals(order.getStatus())) {
            throw new IllegalStateException("该订单已关闭，无法申请退款");
        }
        if (!List.of("PAID", "SHIPPED", "DELIVERED").contains(order.getStatus())) {
            throw new IllegalStateException("当前状态不支持申请退款");
        }

        Refund refund = new Refund();
        refund.setOrderId(order.getId());
        refund.setOrderNo(orderNo);
        refund.setUserId(order.getUserId());
        refund.setReason(reason);
        refund.setAmount(order.getTotalAmount());
        refund.setStatus("PENDING");
        refund.setCreatedAt(LocalDateTime.now());
        refundMapper.insert(refund);

        updateStatus(order.getId(), "REFUNDING");

        // 通知商家有退款申请
        if (order.getShopId() != null) {
            com.ecom.ai.entity.Shop shop = shopMapper.selectById(order.getShopId());
            if (shop != null) {
                messageService.send(shop.getOwnerUserId(), "REFUND", "有新的退款申请",
                        "订单 " + orderNo + " 申请退款 ¥" + order.getTotalAmount() + "，请及时处理",
                        "refund:" + orderNo);
            }
        }

        log.info("退款申请已提交 {} 金额={}", orderNo, order.getTotalAmount());
        return String.format("已提交退款申请（申请编号 #%d），订单 %s，金额 %s 元，原因：%s。"
                        + "审核通过后 1-3 个工作日原路退回。",
                refund.getId(), orderNo, order.getTotalAmount(), reason);
    }

    /**
     * 查物流轨迹。
     */
    public String queryLogistics(String orderNo) {
        Order order = findOrder(orderNo);
        List<OrderLogistics> traces = logisticsMapper.selectList(
                new LambdaQueryWrapper<OrderLogistics>()
                        .eq(OrderLogistics::getOrderId, order.getId())
                        .orderByDesc(OrderLogistics::getHappenedAt));

        if (traces.isEmpty()) {
            return "订单 " + orderNo + " 目前状态是「" + statusText(order.getStatus())
                    + "」，还没有物流信息。";
        }

        StringBuilder sb = new StringBuilder("订单 " + orderNo + " 物流轨迹（最新在上）：\n");
        for (OrderLogistics t : traces) {
            sb.append("· ").append(t.getHappenedAt()
                            .format(DateTimeFormatter.ofPattern("MM-dd HH:mm")))
              .append("【").append(t.getNode()).append("】")
              .append(t.getDescription()).append("\n");
        }
        return sb.toString();
    }

    // ============ 购物车结算 → 订单 ============

    /** 订单摘要，给"我的订单"列表用 */
    public record OrderSummary(String orderNo, String status, String statusText,
                               BigDecimal totalAmount, BigDecimal discountAmount,
                               LocalDateTime createdAt, LocalDateTime payAt,
                               LocalDateTime shipAt, LocalDateTime finishAt,
                               String receiver, String receiverPhone, String address,
                               String payChannel, String remark,
                               String invoiceType, String invoiceTitle, String invoiceTaxNo,
                               List<ItemView> items) {
    }

    public record ItemView(String productName, String spec, Integer qty, BigDecimal price,
                           Long productId, Long skuId, String coverUrl) {
    }

    /**
     * 从购物车创建待支付订单。
     *
     * 步骤：校验选中项 → 校验地址 → 生成订单 → 逐项条件扣库存 → 清空已结算的购物车行。
     * 全程一个事务，任何一步失败都回滚，不会出现"扣了库存没订单"。
     */
    @Transactional
    public OrderSummary createFromCart(Long userId, Long addressId, String payChannel,
                                       String remark, Long userCouponId,
                                       String invoiceType, String invoiceTitle, String invoiceTaxNo,
                                       int usePoints) {
        List<CartItem> cartItems = cartMapper.selectList(new LambdaQueryWrapper<CartItem>()
                .eq(CartItem::getUserId, userId)
                .eq(CartItem::getSelected, 1));
        if (cartItems.isEmpty()) {
            throw new IllegalStateException("购物车中没有选中的商品");
        }

        UserAddress addr = addressMapper.selectById(addressId);
        if (addr == null || !addr.getUserId().equals(userId)) {
            throw new IllegalArgumentException("收货地址不存在");
        }

        // 第一轮：校验 + 算总价（顺便记下店铺，当前按单店铺结算处理）
        BigDecimal total = BigDecimal.ZERO;
        Long shopId = null;
        for (CartItem ci : cartItems) {
            Sku sku = skuMapper.selectById(ci.getSkuId());
            if (sku == null || sku.getStatus() == null || sku.getStatus() != 1) {
                throw new IllegalStateException("有商品已下架，请刷新购物车");
            }
            if (sku.getStock() < ci.getQty()) {
                throw new IllegalStateException("商品库存不足，请调整数量后重试");
            }
            Product p = productMapper.selectById(sku.getProductId());
            if (p != null && shopId == null) {
                shopId = p.getShopId();
            }
            total = total.add(sku.getPrice().multiply(BigDecimal.valueOf(ci.getQty())));
        }

        // 优惠券
        BigDecimal discount = BigDecimal.ZERO;
        if (userCouponId != null) {
            CouponService.CouponView coupon = couponService.requireUsable(userId, userCouponId, total);
            discount = couponService.calculate(coupon, total);
        }
        BigDecimal afterCoupon = total.subtract(discount).max(BigDecimal.ZERO);
        PointsResult points = applyPoints(userId, afterCoupon, usePoints);
        BigDecimal payable = afterCoupon.subtract(points.discount()).max(BigDecimal.ZERO);

        String orderNo = "SO" + LocalDateTime.now().format(NO_FMT)
                + ThreadLocalRandom.current().nextInt(100, 1000);

        Order order = new Order();
        order.setOrderNo(orderNo);
        order.setUserId(userId);
        order.setShopId(shopId);
        order.setReceiver(addr.getReceiver());
        order.setReceiverPhone(addr.getPhone());
        order.setAddress(addr.getProvince() + addr.getCity() + addr.getDistrict() + addr.getDetail());
        order.setStatus("PENDING");
        order.setPayChannel(payChannel);
        order.setRemark(remark);
        order.setInvoiceType(invoiceType == null || invoiceType.isBlank() ? "NONE" : invoiceType);
        order.setInvoiceTitle(invoiceTitle);
        order.setInvoiceTaxNo(invoiceTaxNo);
        order.setDiscountAmount(discount);
        order.setPointsUsed(points.points());
        order.setPointsDiscount(points.discount());
        order.setTotalAmount(payable);
        order.setCreatedAt(LocalDateTime.now());
        orderMapper.insert(order);

        if (userCouponId != null) {
            couponService.markUsed(userCouponId, orderNo);
        }

        // 第二轮：扣库存 + 写明细
        for (CartItem ci : cartItems) {
            Sku sku = skuMapper.selectById(ci.getSkuId());

            int rows = skuMapper.update(null, new UpdateWrapper<Sku>()
                    .setSql("stock = stock - " + ci.getQty())
                    .eq("id", sku.getId())
                    .ge("stock", ci.getQty()));
            if (rows == 0) {
                // 并发下库存被抢光，抛异常触发整体回滚
                throw new IllegalStateException("商品库存不足，请调整数量后重试");
            }

            Product product = productMapper.selectById(sku.getProductId());
            OrderItem item = new OrderItem();
            item.setOrderId(order.getId());
            item.setSkuId(sku.getId());
            item.setProductName(product == null ? "未知商品" : product.getName());
            item.setSpec(sku.getSpec());
            item.setQty(ci.getQty());
            item.setPrice(sku.getPrice());
            orderItemMapper.insert(item);
        }

        cartMapper.delete(new LambdaQueryWrapper<CartItem>()
                .eq(CartItem::getUserId, userId)
                .eq(CartItem::getSelected, 1));

        log.info("购物车下单成功 {} 用户={} 金额={}", orderNo, userId, total);
        return toSummary(order);
    }

    // ============ 订单关闭（超时 / 主动取消） ============

    /**
     * 关闭超时未支付的订单：回滚库存 + 归还优惠券。
     * 由 OrderTimeoutTask 定时调用。
     */
    @Transactional
    public void closeExpired(Long orderId) {
        Order order = orderMapper.selectById(orderId);
        if (order == null || !"PENDING".equals(order.getStatus())) {
            return;
        }
        restoreAndClose(order, "超时未支付，订单已自动关闭");
    }

    /**
     * 用户主动取消待支付订单。
     */
    @Transactional
    public void cancelPending(Long userId, String orderNo) {
        Order order = findOwnOrder(userId, orderNo);
        if (!"PENDING".equals(order.getStatus())) {
            throw new IllegalStateException("当前状态是「" + statusText(order.getStatus())
                    + "」，不能取消。已付款请申请退款。");
        }
        restoreAndClose(order, "用户主动取消订单");
    }

    /** 回滚库存 → 归还优惠券 → 订单置为已关闭 */
    private void restoreAndClose(Order order, String reason) {
        // 1. 库存回滚
        List<OrderItem> items = orderItemMapper.selectList(
                new LambdaQueryWrapper<OrderItem>().eq(OrderItem::getOrderId, order.getId()));
        for (OrderItem item : items) {
            skuMapper.update(null, new UpdateWrapper<Sku>()
                    .setSql("stock = stock + " + item.getQty())
                    .eq("id", item.getSkuId()));
        }

        // 2. 优惠券归还
        userCouponMapper.update(null, new UpdateWrapper<com.ecom.ai.entity.UserCoupon>()
                .set("status", "UNUSED")
                .set("order_no", null)
                .set("used_at", null)
                .eq("order_no", order.getOrderNo())
                .eq("status", "USED"));

        // 3. 状态关闭
        order.setStatus("CLOSED");
        orderMapper.updateById(order);

        // 4. 秒杀名额回补必须等数据库事务提交后再做，避免事务回滚但 Redis 已经加回去
        Runnable restoreSeckill = () -> {
            try {
                seckillService.restoreForOrder(order.getOrderNo());
            } catch (Exception e) {
                log.warn("订单 {} 秒杀名额回补失败: {}", order.getOrderNo(), e.getMessage());
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    restoreSeckill.run();
                }
            });
        } else {
            restoreSeckill.run();
        }

        log.info("订单 {} 已关闭（{}），回滚 {} 个商品行库存", order.getOrderNo(), reason, items.size());
    }

    /** 模拟支付：待支付 → 已付款 */
    @Transactional
    public void pay(Long userId, String orderNo) {
        Order order = findOwnOrder(userId, orderNo);
        if (!"PENDING".equals(order.getStatus())) {
            throw new IllegalStateException("当前状态是「" + statusText(order.getStatus()) + "」，不能支付");
        }
        // 余额支付先扣款，扣款失败直接抛异常，订单保持待支付
        if ("BALANCE".equals(order.getPayChannel())) {
            walletService.deduct(userId, order.getTotalAmount(), "订单支付 " + orderNo);
        }

        order.setStatus("PAID");
        order.setPayAt(LocalDateTime.now());
        orderMapper.updateById(order);
        log.info("订单支付成功 {}", orderNo);

        // 通知商家有新订单
        if (order.getShopId() != null) {
            com.ecom.ai.entity.Shop shop = shopMapper.selectById(order.getShopId());
            if (shop != null) {
                messageService.send(shop.getOwnerUserId(), "ORDER", "新订单待发货",
                        "订单 " + orderNo + " 已付款，金额 ¥" + order.getTotalAmount() + "，请及时发货",
                        "order:" + orderNo);
            }
        }
    }

    /** 模拟发货（正式版由商户端触发） */
    @Transactional
    public void ship(Long userId, String orderNo) {
        Order order = findOwnOrder(userId, orderNo);
        if (!"PAID".equals(order.getStatus())) {
            throw new IllegalStateException("只有已付款的订单才能发货");
        }
        order.setStatus("SHIPPED");
        order.setShipAt(LocalDateTime.now());
        orderMapper.updateById(order);

        OrderLogistics logistics = new OrderLogistics();
        logistics.setOrderId(order.getId());
        logistics.setNode("已揽收");
        logistics.setDescription("商家已发货，顺丰速运已揽收");
        logistics.setHappenedAt(LocalDateTime.now());
        logisticsMapper.insert(logistics);

        messageService.send(order.getUserId(), "ORDER", "你的包裹已发出",
                "订单 " + orderNo + " 已发货，可在「我的订单」查看物流", "order:" + orderNo);
    }

    /** 确认收货：已发货 → 已完成 */
    @Transactional
    public void receive(Long userId, String orderNo) {
        Order order = findOwnOrder(userId, orderNo);
        if (!"SHIPPED".equals(order.getStatus())) {
            throw new IllegalStateException("只有已发货的订单才能确认收货");
        }
        order.setStatus("DELIVERED");
        order.setFinishAt(LocalDateTime.now());
        orderMapper.updateById(order);

        OrderLogistics logistics = new OrderLogistics();
        logistics.setOrderId(order.getId());
        logistics.setNode("已签收");
        logistics.setDescription("用户已确认收货");
        logistics.setHappenedAt(LocalDateTime.now());
        logisticsMapper.insert(logistics);
    }

    /** 我的订单列表 */
    public List<OrderSummary> listOrders(Long userId, String status) {
        LambdaQueryWrapper<Order> q = new LambdaQueryWrapper<Order>()
                .eq(Order::getUserId, userId)
                .ne(Order::getStatus, "DRAFT")
                .orderByDesc(Order::getId)
                .last("limit 50");
        if (status != null && !status.isBlank()) {
            q.eq(Order::getStatus, status);
        }
        return orderMapper.selectList(q).stream().map(this::toSummary).toList();
    }

    /** 订单详情 */
    public OrderSummary getDetail(Long userId, String orderNo) {
        return toSummary(findOwnOrder(userId, orderNo));
    }

    /** 买家查自己订单的物流轨迹 */
    public List<OrderLogistics> logistics(Long userId, String orderNo) {
        Order order = findOwnOrder(userId, orderNo);
        return logisticsMapper.selectList(new LambdaQueryWrapper<OrderLogistics>()
                .eq(OrderLogistics::getOrderId, order.getId())
                .orderByDesc(OrderLogistics::getHappenedAt));
    }

    private OrderSummary toSummary(Order order) {
        List<ItemView> items = orderItemMapper.selectList(
                        new LambdaQueryWrapper<OrderItem>().eq(OrderItem::getOrderId, order.getId()))
                .stream()
                .map(i -> {
                    Sku sku = skuMapper.selectById(i.getSkuId());
                    Long productId = sku == null ? null : sku.getProductId();
                    Product product = productId == null ? null : productMapper.selectById(productId);
                    return new ItemView(i.getProductName(), i.getSpec(), i.getQty(), i.getPrice(),
                            productId, i.getSkuId(),
                            product == null ? null : product.getCoverUrl());
                })
                .toList();

        return new OrderSummary(order.getOrderNo(), order.getStatus(),
                statusText(order.getStatus()), order.getTotalAmount(), order.getDiscountAmount(),
                order.getCreatedAt(), order.getPayAt(), order.getShipAt(), order.getFinishAt(),
                order.getReceiver(), order.getReceiverPhone(), order.getAddress(),
                order.getPayChannel(), order.getRemark(),
                order.getInvoiceType(), order.getInvoiceTitle(), order.getInvoiceTaxNo(),
                items);
    }

    private Order findOwnOrder(Long userId, String orderNo) {
        Order order = orderMapper.selectOne(
                new LambdaQueryWrapper<Order>().eq(Order::getOrderNo, orderNo));
        if (order == null || !order.getUserId().equals(userId)) {
            throw new IllegalArgumentException("订单不存在：" + orderNo);
        }
        return order;
    }

    private Order findOrder(String orderNo) {
        Order order = orderMapper.selectOne(
                new LambdaQueryWrapper<Order>().eq(Order::getOrderNo, orderNo));
        if (order == null) {
            throw new IllegalArgumentException("订单不存在：" + orderNo);
        }
        return order;
    }

    private OrderItem findItem(Long orderId) {
        OrderItem item = orderItemMapper.selectOne(
                new LambdaQueryWrapper<OrderItem>().eq(OrderItem::getOrderId, orderId));
        if (item == null) {
            throw new IllegalStateException("订单明细缺失");
        }
        return item;
    }

    private void updateStatus(Long orderId, String status) {
        Order update = new Order();
        update.setId(orderId);
        update.setStatus(status);
        orderMapper.updateById(update);
    }

    private String statusText(String status) {
        return switch (status) {
            case "DRAFT" -> "待确认";
            case "PENDING" -> "待支付";
            case "PAID" -> "已付款待发货";
            case "SHIPPED" -> "已发货在途";
            case "DELIVERED" -> "已签收";
            case "REFUNDING" -> "退款处理中";
            case "CLOSED" -> "已关闭";
            default -> status;
        };
    }

    /** 查某个会话下最新的待确认订单，供前端渲染卡片 */
    public OrderDraft findLatestDraft(Long userId, String sessionId) {
        Order order = orderMapper.selectOne(new LambdaQueryWrapper<Order>()
                .eq(Order::getSessionId, sessionId)
                .eq(Order::getUserId, userId)
                .eq(Order::getStatus, "DRAFT")
                .orderByDesc(Order::getId)
                .last("limit 1"));
        if (order == null) {
            return null;
        }
        OrderItem item = orderItemMapper.selectOne(
                new LambdaQueryWrapper<OrderItem>().eq(OrderItem::getOrderId, order.getId()));
        if (item == null) {
            return null;
        }
        return new OrderDraft(order.getOrderNo(), item.getSkuId(), item.getProductName(),
                item.getSpec(), item.getQty(), item.getPrice(), order.getTotalAmount());
    }

    private String findProductName(Long productId) {
        Product p = productMapper.selectById(productId);
        return p == null ? "未知商品" : p.getName();
    }
}
