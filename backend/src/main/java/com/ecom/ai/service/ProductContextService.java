package com.ecom.ai.service;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 记住每个会话最近一次搜索到的商品，用于向前端推送商品卡片。
 *
 * 为什么需要它？
 *   工具只能把字符串返回给模型，没法直接告诉前端"渲染这几张卡片"。
 *   所以工具执行时顺手把结构化数据缓存下来，SSE 层再把它推给前端。
 *
 * 生产环境应该放 Redis 并设过期时间；这里是单机演示，用内存即可。
 */
@Service
public class ProductContextService {

    /** 前端渲染卡片需要的最小字段集 */
    public record ProductCard(Long id, Long shopId, String name, String category, BigDecimal price,
                              String coverUrl, String sellingPoints, int stock) {
    }

    private final Map<String, List<ProductCard>> cache = new ConcurrentHashMap<>();

    public void remember(String sessionId, List<ProductCard> cards) {
        if (sessionId != null && cards != null && !cards.isEmpty()) {
            cache.put(sessionId, cards);
        }
    }

    public List<ProductCard> get(String sessionId) {
        return cache.getOrDefault(sessionId, List.of());
    }

    public void clear(String sessionId) {
        cache.remove(sessionId);
    }
}
