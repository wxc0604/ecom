package com.ecom.ai.controller;

import com.ecom.ai.entity.Product;
import com.ecom.ai.entity.Shop;
import com.ecom.ai.entity.Sku;
import com.ecom.ai.security.RequireLogin;
import com.ecom.ai.security.UserContext;
import com.ecom.ai.service.MerchantService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RequireLogin
@RestController
@RequestMapping("/api/merchant")
@RequiredArgsConstructor
public class MerchantController {

    private final MerchantService merchantService;
    private final com.ecom.ai.service.ReviewService reviewService;

    public record OpenShopRequest(String name, String description) {
    }

    // ============ 店铺 ============

    @GetMapping("/shop")
    public ResponseEntity<?> myShop() {
        Shop shop = merchantService.myShop(UserContext.require());
        return shop == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(shop);
    }

    @PostMapping("/shop")
    public ResponseEntity<?> openShop(@RequestBody OpenShopRequest req) {
        try {
            return ResponseEntity.ok(merchantService.openShop(
                    UserContext.require(), req.name(), req.description()));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PutMapping("/shop")
    public ResponseEntity<?> updateShop(@RequestBody OpenShopRequest req) {
        try {
            return ResponseEntity.ok(merchantService.updateShop(
                    UserContext.require(), req.name(), req.description()));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    // ============ 售后 ============

    @GetMapping("/refunds")
    public ResponseEntity<?> refunds(@RequestParam(value = "status", required = false) String status) {
        try {
            return ResponseEntity.ok(merchantService.refunds(UserContext.require(), status));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/refunds/{id}/approve")
    public ResponseEntity<?> approveRefund(@PathVariable Long id) {
        try {
            merchantService.approveRefund(UserContext.require(), id);
            return ResponseEntity.ok(Map.of("success", true));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/refunds/{id}/reject")
    public ResponseEntity<?> rejectRefund(@PathVariable Long id,
                                          @RequestParam(value = "reason", required = false) String reason) {
        try {
            merchantService.rejectRefund(UserContext.require(), id, reason);
            return ResponseEntity.ok(Map.of("success", true));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    // ============ 优惠券 ============

    @GetMapping("/coupons")
    public ResponseEntity<?> coupons() {
        try {
            return ResponseEntity.ok(merchantService.coupons(UserContext.require()));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/coupons")
    public ResponseEntity<?> createCoupon(@RequestBody MerchantService.CouponRequest req) {
        try {
            return ResponseEntity.ok(merchantService.createCoupon(UserContext.require(), req));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    // ============ 评价 ============

    @GetMapping("/reviews")
    public ResponseEntity<?> reviews() {
        try {
            return ResponseEntity.ok(reviewService.merchantReviews(UserContext.require()));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/reviews/{id}/reply")
    public ResponseEntity<?> replyReview(@PathVariable Long id,
                                         @RequestParam("reply") String reply) {
        try {
            reviewService.reply(UserContext.require(), id, reply);
            return ResponseEntity.ok(Map.of("success", true));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    // ============ 商品 ============

    @GetMapping("/products")
    public ResponseEntity<?> products() {
        try {
            return ResponseEntity.ok(merchantService.products(UserContext.require()));
        } catch (IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/products")
    public ResponseEntity<?> createProduct(@RequestBody MerchantService.ProductRequest req) {
        try {
            Product p = merchantService.createProduct(UserContext.require(), req);
            return ResponseEntity.ok(p);
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PutMapping("/products/{id}")
    public ResponseEntity<?> updateProduct(@PathVariable Long id,
                                           @RequestBody MerchantService.ProductRequest req) {
        try {
            return ResponseEntity.ok(merchantService.updateProduct(UserContext.require(), id, req));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/products/{id}/shelf")
    public ResponseEntity<?> shelf(@PathVariable Long id, @RequestParam("on") boolean on) {
        try {
            merchantService.setShelf(UserContext.require(), id, on);
            return ResponseEntity.ok(Map.of("success", true, "status", on ? 1 : 0));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/products/{id}/skus")
    public ResponseEntity<?> skus(@PathVariable Long id) {
        try {
            List<Sku> list = merchantService.productSkus(UserContext.require(), id);
            return ResponseEntity.ok(list);
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PutMapping("/skus/{id}/stock")
    public ResponseEntity<?> stock(@PathVariable Long id, @RequestParam("stock") int stock) {
        try {
            merchantService.updateStock(UserContext.require(), id, stock);
            return ResponseEntity.ok(Map.of("success", true));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PutMapping("/skus/{id}/price")
    public ResponseEntity<?> price(@PathVariable Long id, @RequestParam("price") BigDecimal price) {
        try {
            merchantService.updateSkuPrice(UserContext.require(), id, price);
            return ResponseEntity.ok(Map.of("success", true));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    // ============ 订单 ============

    @GetMapping("/orders")
    public ResponseEntity<?> orders(@RequestParam(value = "status", required = false) String status) {
        try {
            return ResponseEntity.ok(merchantService.orders(UserContext.require(), status));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/orders/{orderNo}/ship")
    public ResponseEntity<?> ship(@PathVariable String orderNo) {
        try {
            merchantService.ship(UserContext.require(), orderNo);
            return ResponseEntity.ok(Map.of("success", true));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    // ============ 看板 ============

    @GetMapping("/stats")
    public ResponseEntity<?> stats() {
        try {
            return ResponseEntity.ok(merchantService.stats(UserContext.require()));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }
}
