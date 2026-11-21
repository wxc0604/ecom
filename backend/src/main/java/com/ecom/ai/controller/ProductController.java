package com.ecom.ai.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ecom.ai.entity.Product;
import com.ecom.ai.entity.Review;
import com.ecom.ai.entity.Sku;
import com.ecom.ai.mapper.ProductMapper;
import com.ecom.ai.mapper.ReviewMapper;
import com.ecom.ai.mapper.SkuMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 商品页接口：列表（支持分类/关键词/排序）、分类、SKU。
 */
@RestController
@RequestMapping("/api/products")
@RequiredArgsConstructor
public class ProductController {

    private final ProductMapper productMapper;
    private final SkuMapper skuMapper;
    private final ReviewMapper reviewMapper;

    /**
     * 商品列表。
     *
     * @param category 类目，如「数码」（可选）
     * @param keyword  关键词，支持中文拆分匹配（可选）
     * @param sort     default / price_asc / price_desc / newest
     */
    @GetMapping
    public List<Product> list(@RequestParam(value = "category", required = false) String category,
                              @RequestParam(value = "keyword", required = false) String keyword,
                              @RequestParam(value = "sort", defaultValue = "default") String sort,
                              @RequestParam(value = "size", defaultValue = "100") int size) {

        LambdaQueryWrapper<Product> q = new LambdaQueryWrapper<Product>()
                .eq(Product::getStatus, 1);

        if (category != null && !category.isBlank()) {
            q.eq(Product::getCategory, category);
        }

        if (keyword != null && !keyword.isBlank()) {
            List<String> terms = splitTerms(keyword.trim());
            q.and(w -> {
                for (int i = 0; i < terms.size(); i++) {
                    String t = terms.get(i);
                    if (i > 0) {
                        w.or();
                    }
                    w.like(Product::getName, t)
                     .or().like(Product::getSellingPoints, t)
                     .or().like(Product::getDescription, t)
                     .or().like(Product::getBrand, t)
                     .or().like(Product::getCategory, t);
                }
            });
        }

        switch (sort) {
            case "price_asc" -> q.orderByAsc(Product::getPrice);
            case "price_desc" -> q.orderByDesc(Product::getPrice);
            case "newest" -> q.orderByDesc(Product::getId);
            default -> q.orderByAsc(Product::getId);
        }

        q.last("limit " + Math.min(Math.max(size, 1), 100));
        List<Product> products = productMapper.selectList(q);

        // 一次性查出这些商品的评价，计算 评价数 / 平均分 / 好评率
        if (!products.isEmpty()) {
            List<Long> ids = products.stream().map(Product::getId).toList();
            Map<Long, List<Review>> byProduct = reviewMapper.selectList(
                            new LambdaQueryWrapper<Review>().in(Review::getProductId, ids))
                    .stream()
                    .collect(java.util.stream.Collectors.groupingBy(Review::getProductId));

            for (Product p : products) {
                List<Review> rs = byProduct.getOrDefault(p.getId(), List.of());
                p.setReviewCount(rs.size());
                if (rs.isEmpty()) {
                    p.setAvgScore(0.0);
                    p.setGoodRate(0);
                } else {
                    double avg = rs.stream().mapToInt(Review::getScore).average().orElse(0);
                    long good = rs.stream().filter(r -> r.getScore() >= 4).count();
                    p.setAvgScore(Math.round(avg * 10) / 10.0);
                    p.setGoodRate((int) Math.round(good * 100.0 / rs.size()));
                }
            }
        }
        return products;
    }

    /** 分类列表（带商品数），给前端做筛选条 */
    @GetMapping("/categories")
    public List<Map<String, Object>> categories() {
        List<Product> all = productMapper.selectList(
                new LambdaQueryWrapper<Product>().eq(Product::getStatus, 1));

        Map<String, Integer> counter = new LinkedHashMap<>();
        for (Product p : all) {
            counter.merge(p.getCategory() == null ? "其他" : p.getCategory(), 1, Integer::sum);
        }

        List<Map<String, Object>> result = new ArrayList<>();
        result.add(Map.of("name", "全部", "count", all.size()));
        counter.forEach((name, count) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", name);
            m.put("count", count);
            result.add(m);
        });
        return result;
    }

    @GetMapping("/{id}/skus")
    public List<Sku> skus(@PathVariable Long id) {
        return skuMapper.selectList(new LambdaQueryWrapper<Sku>()
                .eq(Sku::getProductId, id)
                .orderByAsc(Sku::getId));
    }

    /**
     * 中文关键词拆分：完整词 + 2 字滑窗（与 AI 工具保持同一套策略）。
     * "降噪耳机" → [降噪耳机, 降噪, 噪耳, 耳机]
     */
    private List<String> splitTerms(String keyword) {
        if (keyword.length() <= 2) {
            return List.of(keyword);
        }
        Set<String> terms = new LinkedHashSet<>();
        terms.add(keyword);
        for (int i = 0; i < keyword.length() - 1; i++) {
            terms.add(keyword.substring(i, i + 2));
        }
        return List.copyOf(terms);
    }
}
