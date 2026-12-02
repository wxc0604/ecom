package com.ecom.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ecom.ai.entity.Order;
import com.ecom.ai.entity.OrderItem;
import com.ecom.ai.entity.Product;
import com.ecom.ai.entity.Review;
import com.ecom.ai.entity.Sku;
import com.ecom.ai.mapper.OrderItemMapper;
import com.ecom.ai.mapper.OrderMapper;
import com.ecom.ai.mapper.ReviewMapper;
import com.ecom.ai.mapper.SkuMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 给商品列表补上「评价数 / 平均分 / 好评率 / 销量」这些非数据库字段。
 * 商品列表、语义搜索、推荐共用，避免每个接口各写一遍。
 */
@Service
@RequiredArgsConstructor
public class ProductEnrichmentService {

    private final ReviewMapper reviewMapper;
    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final SkuMapper skuMapper;

    public void enrich(List<Product> products) {
        if (products == null || products.isEmpty()) {
            return;
        }
        List<Long> ids = products.stream().map(Product::getId).toList();

        // 评价数 / 平均分 / 好评率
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

        // 销量：已付款/已发货/已完成订单里的商品件数
        List<Order> paidOrders = orderMapper.selectList(new LambdaQueryWrapper<Order>()
                .in(Order::getStatus, List.of("PAID", "SHIPPED", "DELIVERED")));
        Map<Long, Integer> soldMap = new HashMap<>();
        if (!paidOrders.isEmpty()) {
            List<Long> orderIds = paidOrders.stream().map(Order::getId).toList();
            Map<Long, Long> skuToProduct = new LinkedHashMap<>();
            skuMapper.selectList(new LambdaQueryWrapper<Sku>().in(Sku::getProductId, ids))
                    .forEach(s -> skuToProduct.put(s.getId(), s.getProductId()));

            orderItemMapper.selectList(new LambdaQueryWrapper<OrderItem>()
                            .in(OrderItem::getOrderId, orderIds))
                    .forEach(it -> {
                        Long pid = skuToProduct.get(it.getSkuId());
                        if (pid != null) {
                            soldMap.merge(pid, it.getQty(), Integer::sum);
                        }
                    });
        }
        for (Product p : products) {
            p.setSoldCount(soldMap.getOrDefault(p.getId(), 0));
        }
    }
}
