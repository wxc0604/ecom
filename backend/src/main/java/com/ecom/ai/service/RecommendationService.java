package com.ecom.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ecom.ai.entity.BrowseHistory;
import com.ecom.ai.entity.Order;
import com.ecom.ai.entity.OrderItem;
import com.ecom.ai.entity.Product;
import com.ecom.ai.entity.Sku;
import com.ecom.ai.entity.UserFavorite;
import com.ecom.ai.mapper.BrowseHistoryMapper;
import com.ecom.ai.mapper.OrderItemMapper;
import com.ecom.ai.mapper.OrderMapper;
import com.ecom.ai.mapper.ProductMapper;
import com.ecom.ai.mapper.SkuMapper;
import com.ecom.ai.mapper.UserFavoriteMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 推荐：首页「猜你喜欢」+ 详情页「看了又看」。
 *
 * 猜你喜欢（登录用户）：
 *   种子 = 最近浏览 + 收藏
 *   得分 = 0.55 * 与种子的最大向量相似度
 *        + 0.25 * 类目偏好
 *        + 0.10 * 品牌偏好
 *        + 0.10 * 热度（销量 + 好评率）
 * 已浏览/已收藏/已购买的商品会被排除；没有行为数据或未登录时退回热销。
 * embedding 不可用时自动去掉向量项，只靠类目/品牌/热度，推荐仍可用。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecommendationService {

    private final ProductMapper productMapper;
    private final BrowseHistoryMapper historyMapper;
    private final UserFavoriteMapper favoriteMapper;
    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final SkuMapper skuMapper;
    private final ProductSearchService productSearchService;
    private final ProductEnrichmentService enrichmentService;

    private static final int SEED_LIMIT = 20;

    /**
     * bge-m3 在中文商品文案上的相似度很「卷」：无关商品也能到 0.6+，
     * 所以不能卡绝对阈值。这里用相对窗口：只有落在「最高分 - 0.15」以内的才算相关。
     */
    private static final double SIMILARITY_WINDOW = 0.15;

    private record Scored(Product product, double score, String reason) {
    }

    // ============ 猜你喜欢 ============

    public List<Product> home(Long userId, int limit) {
        int n = clamp(limit, 4, 20);
        List<Product> candidates = activeProducts();
        if (candidates.isEmpty()) {
            return List.of();
        }
        enrichmentService.enrich(candidates);

        // 未登录：只按热度推荐
        if (userId == null) {
            return topPopular(candidates, n, "本周热销");
        }

        List<Long> seedIds = seedProductIds(userId);
        if (seedIds.isEmpty()) {
            return topPopular(candidates, n, "本周热销");
        }

        Set<Long> purchased = purchasedProductIds(userId);
        Set<Long> skip = new HashSet<>(seedIds);
        skip.addAll(purchased);

        List<Product> pool = candidates.stream()
                .filter(p -> !skip.contains(p.getId()))
                .toList();
        // 用户看过的商品太少时放宽条件：至少别再推荐已经买过的
        if (pool.size() < n) {
            pool = candidates.stream()
                    .filter(p -> !purchased.contains(p.getId()))
                    .toList();
        }
        if (pool.isEmpty()) {
            pool = candidates;
        }

        Map<Long, Product> seedProducts = new HashMap<>();
        Map<String, Integer> categoryCount = new HashMap<>();
        Map<String, Integer> brandCount = new HashMap<>();
        for (Product seed : productMapper.selectBatchIds(seedIds)) {
            seedProducts.put(seed.getId(), seed);
            if (seed.getCategory() != null) {
                categoryCount.merge(seed.getCategory(), 1, Integer::sum);
            }
            if (seed.getBrand() != null && !seed.getBrand().isBlank()) {
                brandCount.merge(seed.getBrand(), 1, Integer::sum);
            }
        }
        int maxCategory = categoryCount.values().stream().max(Integer::compareTo).orElse(0);
        int maxBrand = brandCount.values().stream().max(Integer::compareTo).orElse(0);
        int maxSold = maxSold(candidates);

        Map<Long, ProductSearchService.SeedMatch> matches =
                productSearchService.similarityToSeeds(seedIds, pool);
        boolean semanticReady = !matches.isEmpty();
        double topSimilarity = matches.values().stream()
                .mapToDouble(ProductSearchService.SeedMatch::score)
                .max().orElse(0);

        List<Scored> scored = new ArrayList<>();
        for (Product p : pool) {
            ProductSearchService.SeedMatch match = matches.get(p.getId());
            double similarity = relativeSimilarity(match == null ? 0 : match.score(), topSimilarity);
            double categoryScore = ratio(categoryCount.get(p.getCategory()), maxCategory);
            double brandScore = ratio(brandCount.get(p.getBrand()), maxBrand);
            double popularity = popularity(p, maxSold);

            double score = semanticReady
                    ? 0.55 * similarity + 0.25 * categoryScore + 0.10 * brandScore + 0.10 * popularity
                    : 0.60 * categoryScore + 0.20 * brandScore + 0.20 * popularity;

            String reason = reasonFor(p, match, topSimilarity, seedProducts, categoryCount);
            scored.add(new Scored(p, score, reason));
        }

        return pick(scored, n);
    }

    // ============ 看了又看 ============

    public List<Product> similar(Long productId, int limit) {
        int n = clamp(limit, 2, 12);
        Product anchor = productMapper.selectById(productId);
        if (anchor == null) {
            return List.of();
        }

        List<Product> candidates = activeProducts().stream()
                .filter(p -> !p.getId().equals(productId))
                .toList();
        if (candidates.isEmpty()) {
            return List.of();
        }
        enrichmentService.enrich(candidates);

        int maxSold = maxSold(candidates);
        Map<Long, ProductSearchService.SeedMatch> matches =
                productSearchService.similarityToSeeds(List.of(productId), candidates);
        boolean semanticReady = !matches.isEmpty();
        double topSimilarity = matches.values().stream()
                .mapToDouble(ProductSearchService.SeedMatch::score)
                .max().orElse(0);

        List<Scored> primary = new ArrayList<>();
        List<Scored> crossCategory = new ArrayList<>();
        for (Product p : candidates) {
            boolean sameCategory = Objects.equals(p.getCategory(), anchor.getCategory());
            boolean sameBrand = anchor.getBrand() != null && !anchor.getBrand().isBlank()
                    && anchor.getBrand().equals(p.getBrand());
            ProductSearchService.SeedMatch match = matches.get(p.getId());
            double similarity = relativeSimilarity(match == null ? 0 : match.score(), topSimilarity);
            double popularity = popularity(p, maxSold);

            if (sameCategory || sameBrand) {
                // 同品类/同品牌优先，相似度只负责排序
                double score = 0.70 * similarity
                        + (sameCategory ? 0.20 : 0)
                        + (sameBrand ? 0.10 : 0)
                        + 0.10 * popularity;
                primary.add(new Scored(p, score, sameCategory ? "同类好物" : "同品牌好物"));
            } else if (semanticReady && similarity > 0) {
                crossCategory.add(new Scored(p, 0.80 * similarity + 0.20 * popularity, "相似商品"));
            }
        }

        List<Product> result = pick(primary, n);
        // 同品类商品太少时，用语义最相近的跨品类商品补位（最多 3 个）
        if (result.size() < 3) {
            result.addAll(pick(crossCategory, Math.min(n - result.size(), 3)));
        }
        return result;
    }

    // ============ 数据准备 ============

    private List<Product> activeProducts() {
        return productMapper.selectList(new LambdaQueryWrapper<Product>()
                .eq(Product::getStatus, 1)
                .orderByAsc(Product::getId));
    }

    private List<Long> seedProductIds(Long userId) {
        Set<Long> ids = new LinkedHashSet<>();
        List<BrowseHistory> history = historyMapper.selectList(new LambdaQueryWrapper<BrowseHistory>()
                .eq(BrowseHistory::getUserId, userId)
                .orderByDesc(BrowseHistory::getViewedAt)
                .last("limit " + SEED_LIMIT));
        for (BrowseHistory h : history) {
            ids.add(h.getProductId());
        }
        List<UserFavorite> favorites = favoriteMapper.selectList(new LambdaQueryWrapper<UserFavorite>()
                .eq(UserFavorite::getUserId, userId)
                .orderByDesc(UserFavorite::getId)
                .last("limit " + SEED_LIMIT));
        for (UserFavorite f : favorites) {
            ids.add(f.getProductId());
        }
        return new ArrayList<>(ids);
    }

    /** 已购买（已付款/已发货/已完成）的商品，不再推荐 */
    private Set<Long> purchasedProductIds(Long userId) {
        List<Order> orders = orderMapper.selectList(new LambdaQueryWrapper<Order>()
                .eq(Order::getUserId, userId)
                .in(Order::getStatus, List.of("PAID", "SHIPPED", "DELIVERED")));
        if (orders.isEmpty()) {
            return Set.of();
        }
        List<Long> orderIds = orders.stream().map(Order::getId).toList();
        List<OrderItem> items = orderItemMapper.selectList(new LambdaQueryWrapper<OrderItem>()
                .in(OrderItem::getOrderId, orderIds));
        if (items.isEmpty()) {
            return Set.of();
        }

        Set<Long> skuIds = new HashSet<>();
        for (OrderItem item : items) {
            skuIds.add(item.getSkuId());
        }
        Map<Long, Long> skuToProduct = new LinkedHashMap<>();
        for (Sku sku : skuMapper.selectBatchIds(skuIds)) {
            skuToProduct.put(sku.getId(), sku.getProductId());
        }

        Set<Long> productIds = new HashSet<>();
        for (OrderItem item : items) {
            Long productId = skuToProduct.get(item.getSkuId());
            if (productId != null) {
                productIds.add(productId);
            }
        }
        return productIds;
    }

    // ============ 打分 / 排序 ============

    private List<Product> topPopular(List<Product> candidates, int n, String reason) {
        List<Scored> scored = new ArrayList<>();
        for (Product p : candidates) {
            scored.add(new Scored(p, p.getSoldCount() == null ? 0 : p.getSoldCount(), reason));
        }
        return pick(scored, n);
    }

    private List<Product> pick(List<Scored> scored, int n) {
        scored.sort((a, b) -> {
            int byScore = Double.compare(b.score(), a.score());
            if (byScore != 0) {
                return byScore;
            }
            return Integer.compare(nvl(b.product().getSoldCount()), nvl(a.product().getSoldCount()));
        });
        List<Product> result = new ArrayList<>();
        for (Scored s : scored) {
            if (result.size() >= n) {
                break;
            }
            s.product().setRecommendReason(s.reason());
            result.add(s.product());
        }
        return result;
    }

    private String reasonFor(Product p, ProductSearchService.SeedMatch match, double topSimilarity,
                             Map<Long, Product> seedProducts,
                             Map<String, Integer> categoryCount) {
        if (match != null && relativeSimilarity(match.score(), topSimilarity) >= 0.5) {
            Product seed = seedProducts.get(match.seedProductId());
            if (seed != null) {
                return "和你看过的「" + shorten(seed.getName(), 12) + "」相似";
            }
        }
        if (categoryCount.getOrDefault(p.getCategory(), 0) >= 2) {
            return "你常逛「" + p.getCategory() + "」类";
        }
        if (nvl(p.getSoldCount()) > 0) {
            return "同类热销";
        }
        return "为你推荐";
    }

    /** 热度：销量为主，好评率兜底（新品没销量时看评价） */
    private static double popularity(Product p, int maxSold) {
        double soldPart = maxSold == 0 ? 0
                : Math.log1p(nvl(p.getSoldCount())) / Math.log1p(maxSold);
        double ratePart = nvl(p.getReviewCount()) > 0 ? p.getGoodRate() / 100.0 : 0.5;
        return 0.7 * soldPart + 0.3 * ratePart;
    }

    private static int maxSold(List<Product> products) {
        int max = 0;
        for (Product p : products) {
            max = Math.max(max, nvl(p.getSoldCount()));
        }
        return max;
    }

    /**
     * 把绝对余弦分映射到 0~1：只有离最高分不超过 SIMILARITY_WINDOW 的才算「相关」。
     * 例：最高 0.98 → 0.83 以上有效；0.85 → 0.13，0.65 → 0。
     */
    private static double relativeSimilarity(double raw, double top) {
        if (top <= 0) {
            return 0;
        }
        double floor = Math.max(0, top - SIMILARITY_WINDOW);
        if (top - floor < 1e-6) {
            return 0;
        }
        return Math.max(0, Math.min(1, (raw - floor) / (top - floor)));
    }

    private static double ratio(Integer value, int max) {
        if (value == null || max <= 0) {
            return 0;
        }
        return value / (double) max;
    }

    private static int nvl(Integer v) {
        return v == null ? 0 : v;
    }

    private static String shorten(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }

    private static int clamp(int value, int min, int max) {
        return Math.min(Math.max(value, min), max);
    }
}
