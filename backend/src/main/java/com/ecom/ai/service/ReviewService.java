package com.ecom.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ecom.ai.entity.Order;
import com.ecom.ai.entity.OrderItem;
import com.ecom.ai.entity.Product;
import com.ecom.ai.entity.Review;
import com.ecom.ai.entity.Shop;
import com.ecom.ai.entity.Sku;
import com.ecom.ai.entity.User;
import com.ecom.ai.mapper.OrderItemMapper;
import com.ecom.ai.mapper.OrderMapper;
import com.ecom.ai.mapper.ProductMapper;
import com.ecom.ai.mapper.ReviewMapper;
import com.ecom.ai.mapper.ShopMapper;
import com.ecom.ai.mapper.SkuMapper;
import com.ecom.ai.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReviewService {

    private final ReviewMapper reviewMapper;
    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final SkuMapper skuMapper;
    private final ProductMapper productMapper;
    private final UserMapper userMapper;
    private final ShopMapper shopMapper;
    private final ReviewAnalysisService reviewAnalysisService;

    public record CreateRequest(String orderNo, Long productId, Integer score,
                                String content, List<String> images) {
    }

    /** 评价：只能评价自己已完成的订单，且每个商品只能评一次 */
    @Transactional
    public Review create(Long userId, CreateRequest req) {
        if (req.score() == null || req.score() < 1 || req.score() > 5) {
            throw new IllegalArgumentException("评分必须是 1-5 星");
        }

        Order order = orderMapper.selectOne(
                new LambdaQueryWrapper<Order>().eq(Order::getOrderNo, req.orderNo()));
        if (order == null || !order.getUserId().equals(userId)) {
            throw new IllegalArgumentException("订单不存在");
        }
        if (!"DELIVERED".equals(order.getStatus())) {
            throw new IllegalStateException("只有已完成的订单才能评价");
        }

        long exists = reviewMapper.selectCount(new LambdaQueryWrapper<Review>()
                .eq(Review::getOrderId, order.getId())
                .eq(Review::getProductId, req.productId()));
        if (exists > 0) {
            throw new IllegalStateException("该商品已经评价过了");
        }

        // 找到订单中对应商品的明细
        OrderItem target = null;
        Sku targetSku = null;
        for (OrderItem item : orderItemMapper.selectList(
                new LambdaQueryWrapper<OrderItem>().eq(OrderItem::getOrderId, order.getId()))) {
            Sku sku = skuMapper.selectById(item.getSkuId());
            if (sku != null && sku.getProductId().equals(req.productId())) {
                target = item;
                targetSku = sku;
                break;
            }
        }
        if (target == null) {
            throw new IllegalArgumentException("订单中没有该商品");
        }

        User user = userMapper.selectById(userId);

        Review review = new Review();
        review.setOrderId(order.getId());
        review.setOrderNo(order.getOrderNo());
        review.setUserId(userId);
        review.setUserNickname(user == null ? "匿名用户" : user.getNickname());
        review.setProductId(req.productId());
        review.setSkuId(targetSku.getId());
        review.setSpec(targetSku.getSpec());
        review.setScore(req.score());
        review.setContent(req.content());
        review.setImages(req.images() == null || req.images().isEmpty()
                ? null : String.join(",", req.images()));
        review.setCreatedAt(LocalDateTime.now());
        reviewMapper.insert(review);

        // 异步做情感分析/差评预警，不阻塞用户提交
        reviewAnalysisService.analyzeAsync(review.getId());

        log.info("用户 {} 评价商品 {} 分数 {}", userId, req.productId(), req.score());
        return review;
    }

    /** 商品评价列表 */
    public List<Map<String, Object>> listByProduct(Long productId) {
        Product product = productMapper.selectById(productId);
        return reviewMapper.selectList(new LambdaQueryWrapper<Review>()
                        .eq(Review::getProductId, productId)
                        .orderByDesc(Review::getId)
                        .last("limit 50"))
                .stream()
                .map(r -> toView(r, product, null))
                .toList();
    }

    /** 评分汇总：平均分、总数、各星级分布 */
    public Map<String, Object> summary(Long productId) {
        List<Review> all = reviewMapper.selectList(
                new LambdaQueryWrapper<Review>().eq(Review::getProductId, productId));

        Map<String, Object> m = new LinkedHashMap<>();
        if (all.isEmpty()) {
            m.put("count", 0);
            m.put("avg", 0);
            m.put("goodRate", 0);
            m.put("distribution", Map.of());
            return m;
        }

        double avg = all.stream().mapToInt(Review::getScore).average().orElse(0);
        Map<Integer, Long> dist = new LinkedHashMap<>();
        for (int s = 5; s >= 1; s--) {
            final int star = s;
            dist.put(star, all.stream().filter(r -> r.getScore() == star).count());
        }

        long good = all.stream().filter(r -> r.getScore() >= 4).count();

        m.put("count", all.size());
        m.put("avg", Math.round(avg * 10) / 10.0);
        m.put("goodRate", (int) Math.round(good * 100.0 / all.size()));
        m.put("distribution", dist);
        return m;
    }

    /** 商家查看自己商品的评价 */
    public List<Map<String, Object>> merchantReviews(Long userId) {
        Shop shop = shopMapper.selectOne(
                new LambdaQueryWrapper<Shop>().eq(Shop::getOwnerUserId, userId));
        if (shop == null) {
            throw new IllegalStateException("你还没有店铺");
        }
        List<Long> productIds = productMapper.selectList(
                        new LambdaQueryWrapper<Product>().eq(Product::getShopId, shop.getId()))
                .stream().map(Product::getId).toList();
        if (productIds.isEmpty()) {
            return List.of();
        }
        List<Review> list = reviewMapper.selectList(new LambdaQueryWrapper<Review>()
                .in(Review::getProductId, productIds)
                .orderByDesc(Review::getId)
                .last("limit 100"));

        // 批量查商品和 AI 分析，避免每条评价一次 selectById
        Map<Long, Product> productMap = new LinkedHashMap<>();
        for (Product p : productMapper.selectBatchIds(productIds)) {
            productMap.put(p.getId(), p);
        }
        Map<Long, com.ecom.ai.entity.ReviewAnalysis> analyses = reviewAnalysisService.mapByReviewIds(
                list.stream().map(Review::getId).toList());
        return list.stream()
                .map(r -> toView(r, productMap.get(r.getProductId()), analyses.get(r.getId())))
                .toList();
    }

    /** 商户端批量分析自己店铺的未处理评价 */
    public Map<String, Object> analyzePendingForMerchant(Long userId, int limit) {
        Shop shop = shopMapper.selectOne(
                new LambdaQueryWrapper<Shop>().eq(Shop::getOwnerUserId, userId));
        if (shop == null) {
            throw new IllegalStateException("你还没有店铺");
        }
        return reviewAnalysisService.analyzePendingForShop(shop.getId(), limit);
    }

    /** 商家回复评价 */
    @Transactional
    public void reply(Long userId, Long reviewId, String reply) {
        Shop shop = shopMapper.selectOne(
                new LambdaQueryWrapper<Shop>().eq(Shop::getOwnerUserId, userId));
        if (shop == null) {
            throw new IllegalStateException("你还没有店铺");
        }
        Review review = reviewMapper.selectById(reviewId);
        if (review == null) {
            throw new IllegalArgumentException("评价不存在");
        }
        Product product = productMapper.selectById(review.getProductId());
        if (product == null || !shop.getId().equals(product.getShopId())) {
            throw new IllegalArgumentException("该评价不属于你的店铺");
        }

        review.setMerchantReply(reply);
        review.setRepliedAt(LocalDateTime.now());
        reviewMapper.updateById(review);
    }

    private Map<String, Object> toView(Review r, Product p,
                                       com.ecom.ai.entity.ReviewAnalysis analysis) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.getId());
        m.put("orderNo", r.getOrderNo());
        m.put("userNickname", r.getUserNickname());
        m.put("productId", r.getProductId());
        m.put("productName", p == null ? "" : p.getName());
        m.put("spec", r.getSpec());
        m.put("score", r.getScore());
        m.put("content", r.getContent());
        m.put("images", r.getImages() == null || r.getImages().isBlank()
                ? List.of() : List.of(r.getImages().split(",")));
        m.put("merchantReply", r.getMerchantReply());
        m.put("createdAt", r.getCreatedAt());
        if (analysis != null) {
            m.put("sentiment", analysis.getSentiment());
            m.put("riskLevel", analysis.getRiskLevel());
            m.put("riskTags", analysis.getTags() == null
                    ? List.of() : List.of(analysis.getTags().split(",")));
            m.put("riskSummary", analysis.getSummary());
            m.put("suggestedReply", analysis.getSuggestedReply());
        }
        return m;
    }
}
