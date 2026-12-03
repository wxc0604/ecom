package com.ecom.ai.controller;

import com.ecom.ai.entity.Product;
import com.ecom.ai.entity.Shop;
import com.ecom.ai.entity.Sku;
import com.ecom.ai.security.RequireLogin;
import com.ecom.ai.security.UserContext;
import com.ecom.ai.service.MerchantService;
import com.ecom.ai.service.SeckillService;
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
    private final com.ecom.ai.service.AiContentService aiContentService;
    private final SeckillService seckillService;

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

    // ============ 运营数据 ============

    @GetMapping("/low-stock")
    public ResponseEntity<?> lowStock(@RequestParam(value = "threshold", defaultValue = "10") int threshold) {
        try {
            return ResponseEntity.ok(merchantService.lowStock(UserContext.require(), threshold));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/top-products")
    public ResponseEntity<?> topProducts(@RequestParam(value = "limit", defaultValue = "5") int limit) {
        try {
            return ResponseEntity.ok(merchantService.topProducts(UserContext.require(),
                    Math.min(Math.max(limit, 1), 20)));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/sales-trend")
    public ResponseEntity<?> salesTrend(@RequestParam(value = "days", defaultValue = "7") int days) {
        try {
            return ResponseEntity.ok(merchantService.salesTrend(UserContext.require(),
                    Math.min(Math.max(days, 1), 90)));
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

    // ============ 粉丝 ============

    @GetMapping("/followers")
    public ResponseEntity<?> followers() {
        try {
            return ResponseEntity.ok(merchantService.followers(UserContext.require()));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    // ============ AI 助手：生成商品文案 / 商品图 ============

    public record AiDescriptionRequest(String name, String category, String brand,
                                       String sellingPoints, String extra) {
    }

    public record AiImageRequest(String name, String category, String sellingPoints, String prompt) {
    }

    private boolean isMerchant(Long userId) {
        return merchantService.myShop(userId) != null;
    }

    public record AiDraftRequest(String name, String brand, Integer stock) {
    }

    /** 只给名称/品牌/库存，AI 生成整款商品信息 */
    @PostMapping("/ai/product-draft")
    public ResponseEntity<?> aiProductDraft(@RequestBody AiDraftRequest req) {
        try {
            Long uid = UserContext.require();
            if (!isMerchant(uid)) {
                return ResponseEntity.status(403).body(Map.of("error", "请先开通店铺"));
            }
            if (req.name() == null || req.name().isBlank()) {
                return ResponseEntity.badRequest().body(Map.of("error", "请先填写商品名称"));
            }
            return ResponseEntity.ok(aiContentService.generateProductDraft(
                    req.name(), req.brand(), req.stock()));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/ai/description")
    public ResponseEntity<?> aiDescription(@RequestBody AiDescriptionRequest req) {
        try {
            Long uid = UserContext.require();
            if (!isMerchant(uid)) {
                return ResponseEntity.status(403).body(Map.of("error", "请先开通店铺"));
            }
            if (req.name() == null || req.name().isBlank()) {
                return ResponseEntity.badRequest().body(Map.of("error", "请先填写商品名称"));
            }
            String desc = aiContentService.generateDescription(
                    req.name(), req.category(), req.brand(), req.sellingPoints(), req.extra());
            return ResponseEntity.ok(Map.of("description", desc));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/ai/image")
    public ResponseEntity<?> aiImage(@RequestBody AiImageRequest req) {
        try {
            Long uid = UserContext.require();
            if (!isMerchant(uid)) {
                return ResponseEntity.status(403).body(Map.of("error", "请先开通店铺"));
            }
            if (req.name() == null || req.name().isBlank()) {
                return ResponseEntity.badRequest().body(Map.of("error", "请先填写商品名称"));
            }

            String prompt = req.prompt() != null && !req.prompt().isBlank()
                    ? req.prompt()
                    : String.format("电商商品主图：%s。纯白或浅灰渐变背景，画面中只有这一件商品，"
                            + "单品居中占画面 65%%，45 度俯视角，专业影棚柔光箱布光，"
                            + "真实材质与细腻纹理，浅色自然投影，高分辨率商业摄影，"
                            + "画面干净，不含人物、文字、logo、水印、包装盒",
                    fullDescription(req.name(), req.category(), req.sellingPoints()));

            String url = aiContentService.generateImage(prompt);
            return ResponseEntity.ok(Map.of("coverUrl", url));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /** 拼出更具象的商品描述，让出图更贴合实际商品 */
    private String fullDescription(String name, String category, String sellingPoints) {
        StringBuilder sb = new StringBuilder(name);
        if (category != null && !category.isBlank()) {
            sb.append("（").append(category).append("类商品）");
        }
        if (sellingPoints != null && !sellingPoints.isBlank()) {
            sb.append("，特点：").append(sellingPoints);
        }
        return sb.toString();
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

    /** AI 批量分析本店未处理的评价（每次最多 10 条） */
    @PostMapping("/reviews/analyze-pending")
    public ResponseEntity<?> analyzePendingReviews(
            @RequestParam(value = "limit", defaultValue = "5") int limit) {
        try {
            return ResponseEntity.ok(reviewService.analyzePendingForMerchant(
                    UserContext.require(), limit));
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

    public record SkuCoverRequest(String coverUrl) {
    }

    @PutMapping("/skus/{id}/cover")
    public ResponseEntity<?> skuCover(@PathVariable Long id, @RequestBody SkuCoverRequest req) {
        try {
            merchantService.updateSkuCover(UserContext.require(), id, req.coverUrl());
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

    // ============ 秒杀活动 ============

    @GetMapping("/seckill")
    public ResponseEntity<?> seckillActivities() {
        try {
            return ResponseEntity.ok(seckillService.merchantList(UserContext.require()));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/seckill")
    public ResponseEntity<?> createSeckill(@RequestBody SeckillService.ActivityRequest req) {
        try {
            return ResponseEntity.ok(seckillService.merchantCreate(UserContext.require(), req));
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
