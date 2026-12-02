package com.ecom.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ecom.ai.entity.Product;
import com.ecom.ai.entity.ProductEmbedding;
import com.ecom.ai.mapper.ProductEmbeddingMapper;
import com.ecom.ai.mapper.ProductMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.util.DigestUtils;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * 商品语义搜索。
 *
 * 思路和知识库 RAG 一样：把商品文案向量化，查询时算余弦相似度。
 * 区别是这里做「混合检索」：
 *   最终分 = 向量相似度 + 关键词命中加成
 * 这样既支持「能降噪的耳机」这种自然语言，也不会漏掉「保温杯」这种精确词。
 *
 * 数据量只有几十个商品，所以向量放 MySQL、查询时在内存里暴力算；
 * 以后商品上万了再换 pgvector / Elasticsearch / Milvus。
 *
 * 降级策略：embedding 接口挂了（欠费/网络）时返回 semantic=false，
 * 由 Controller 退回原来的关键词搜索，搜索功能不会整个不可用。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProductSearchService {

    private final ProductMapper productMapper;
    private final ProductEmbeddingMapper embeddingMapper;
    private final EmbeddingService embeddingService;
    private final ObjectMapper objectMapper;

    /** 商品文本最长取这么多字，避免详情页长文把向量稀释 */
    private static final int MAX_TEXT_LEN = 1200;

    /**
     * 语义分低于这个值且关键词没命中 → 不展示。
     * bge-m3 在中文上的经验值：真正相关通常 0.55+，无关内容也能到 0.4~0.5，
     * 所以阈值太低会把整个商品库都搜出来。可在 application.yml 里调。
     */
    @Value("${ai.search.min-score:0.50}")
    private double minScore;

    /** 关键词命中加成：让精确词排在语义相近但没命中词的商品前面 */
    private static final double KEYWORD_BOOST = 0.08;

    /** 查询向量缓存条数（重复搜索不用再调接口） */
    private static final int MAX_QUERY_CACHE = 200;

    /** embedding 接口失败后，冷却这么久再重试，避免每次搜索都等超时 */
    private static final long EMBEDDING_COOLDOWN_MS = 60_000;

    /** productId → 向量；null 表示还没加载 */
    private volatile Map<Long, float[]> vectorCache;

    private volatile long embeddingDownUntil = 0;

    private final Map<String, float[]> queryCache = Collections.synchronizedMap(
            new LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, float[]> eldest) {
                    return size() > MAX_QUERY_CACHE;
                }
            });

    public record ScoredProduct(Product product, double score,
                                boolean keywordHit, boolean vectorized) {
    }

    /** 候选商品与种子商品的最高相似度，以及最像的那个种子商品 */
    public record SeedMatch(double score, Long seedProductId) {
    }

    /**
     * semantic=false 表示这次没走成向量检索（接口不可用或索引未就绪），
     * 调用方应该退回关键词搜索。
     */
    public record SearchOutcome(boolean semantic, List<ScoredProduct> results) {
    }

    // ============ 建索引 ============

    /** 应用启动后在后台补索引：只处理新增/文案变化的商品，不阻塞启动 */
    @EventListener(ApplicationReadyEvent.class)
    public void indexOnStartup() {
        CompletableFuture.runAsync(() -> {
            try {
                Map<String, Object> stat = ensureIndex();
                log.info("商品向量索引就绪: {}", stat);
            } catch (Exception e) {
                log.warn("商品向量索引构建失败，语义搜索将降级为关键词检索: {}", e.getMessage());
            }
        });
    }

    /**
     * 增量重建：上架商品里没有向量的、文案变了的才重新向量化。
     * 下架/删除商品的向量顺手清理。
     */
    public synchronized Map<String, Object> ensureIndex() {
        long start = System.currentTimeMillis();
        List<Product> active = productMapper.selectList(new LambdaQueryWrapper<Product>()
                .eq(Product::getStatus, 1));

        Map<Long, ProductEmbedding> existing = new LinkedHashMap<>();
        for (ProductEmbedding e : embeddingMapper.selectList(new LambdaQueryWrapper<>())) {
            existing.put(e.getProductId(), e);
        }

        Set<Long> activeIds = new HashSet<>();
        for (Product p : active) {
            activeIds.add(p.getId());
        }

        int removed = 0;
        for (ProductEmbedding e : existing.values()) {
            if (!activeIds.contains(e.getProductId())) {
                embeddingMapper.deleteById(e.getId());
                removed++;
            }
        }

        int added = 0;
        int updated = 0;
        int unchanged = 0;
        boolean failed = false;

        for (Product p : active) {
            String text = buildProductText(p);
            if (text.isBlank()) {
                continue;
            }
            String hash = md5(text);
            ProductEmbedding old = existing.get(p.getId());
            if (old != null && hash.equals(old.getContentHash())) {
                unchanged++;
                continue;
            }
            try {
                float[] vector = embeddingService.embed(text);
                if (old == null) {
                    ProductEmbedding row = new ProductEmbedding();
                    row.setProductId(p.getId());
                    row.setContentHash(hash);
                    row.setEmbedding(toJson(vector));
                    embeddingMapper.insert(row);
                    added++;
                } else {
                    old.setContentHash(hash);
                    old.setEmbedding(toJson(vector));
                    embeddingMapper.updateById(old);
                    updated++;
                }
            } catch (Exception e) {
                // 余额不足/网络异常时别再挨个超时，直接中止本次索引
                embeddingDownUntil = System.currentTimeMillis() + EMBEDDING_COOLDOWN_MS;
                failed = true;
                log.warn("商品「{}」向量化失败，中止本次索引: {}", p.getName(), e.getMessage());
                break;
            }
        }

        invalidateCache();

        Map<String, Object> stat = new LinkedHashMap<>();
        stat.put("上架商品", active.size());
        stat.put("新增向量", added);
        stat.put("更新向量", updated);
        stat.put("未变化", unchanged);
        stat.put("清理下架", removed);
        stat.put("耗时毫秒", System.currentTimeMillis() - start);
        if (failed) {
            stat.put("失败原因", "embedding 接口不可用，语义搜索暂时降级为关键词");
        }
        return stat;
    }

    /**
     * 单个商品改动后异步刷新向量（新建/编辑/上下架都会调用）。
     * 用传入的对象算文本，避免在事务提交前另起线程查库读到旧数据。
     */
    public void refreshAsync(Product product) {
        if (product == null || product.getId() == null) {
            return;
        }
        Product snapshot = product;
        CompletableFuture.runAsync(() -> {
            try {
                if (snapshot.getStatus() == null || snapshot.getStatus() != 1) {
                    embeddingMapper.delete(new LambdaQueryWrapper<ProductEmbedding>()
                            .eq(ProductEmbedding::getProductId, snapshot.getId()));
                    invalidateCache();
                    return;
                }
                String text = buildProductText(snapshot);
                if (text.isBlank()) {
                    return;
                }
                float[] vector = embeddingService.embed(text);
                ProductEmbedding row = embeddingMapper.selectOne(
                        new LambdaQueryWrapper<ProductEmbedding>()
                                .eq(ProductEmbedding::getProductId, snapshot.getId()));
                if (row == null) {
                    row = new ProductEmbedding();
                    row.setProductId(snapshot.getId());
                    row.setContentHash(md5(text));
                    row.setEmbedding(toJson(vector));
                    embeddingMapper.insert(row);
                } else {
                    row.setContentHash(md5(text));
                    row.setEmbedding(toJson(vector));
                    embeddingMapper.updateById(row);
                }
                invalidateCache();
                log.debug("商品 {} 向量已刷新", snapshot.getId());
            } catch (Exception e) {
                embeddingDownUntil = System.currentTimeMillis() + EMBEDDING_COOLDOWN_MS;
                log.warn("商品 {} 向量刷新失败: {}", snapshot.getId(), e.getMessage());
            }
        });
    }

    // ============ 检索 ============

    /**
     * 混合检索：向量相似度 + 关键词命中加成。
     *
     * @param candidates 已经按类目筛过的上架商品（调用方查好）
     */
    public SearchOutcome search(String query, List<Product> candidates) {
        if (query == null || query.isBlank() || candidates.isEmpty()) {
            return new SearchOutcome(true, List.of());
        }

        float[] queryVector = queryVector(query);
        if (queryVector == null) {
            return new SearchOutcome(false, List.of());
        }

        ensureCache();
        if (vectorCache.isEmpty()) {
            // 索引还没建好（启动后台任务没跑完 / 建索引失败）
            return new SearchOutcome(false, List.of());
        }

        Set<String> terms = keywordTerms(query);
        List<ScoredProduct> hits = new ArrayList<>();
        for (Product p : candidates) {
            float[] vector = vectorCache.get(p.getId());
            boolean vectorized = vector != null;
            double cosine = vectorized ? EmbeddingService.cosine(queryVector, vector) : 0;
            boolean keywordHit = matchesKeyword(p, terms);
            double score = Math.min(1.0, cosine + (keywordHit ? KEYWORD_BOOST : 0));

            if (!keywordHit && score < minScore) {
                continue;
            }
            if (!vectorized && !keywordHit) {
                continue;
            }
            hits.add(new ScoredProduct(p, score, keywordHit, vectorized));
        }

        hits.sort(Comparator.comparingDouble(ScoredProduct::score).reversed()
                .thenComparing(sp -> sp.product().getId()));

        return new SearchOutcome(true, hits);
    }

    /**
     * 候选商品 vs 一组种子商品（最近浏览/收藏）的最大余弦相似度。
     * 推荐系统用它回答「和你看过的哪件商品最像」。
     * 向量缓存未就绪或种子都没向量时返回空 Map，调用方自行降级为规则推荐。
     */
    public Map<Long, SeedMatch> similarityToSeeds(List<Long> seedIds, List<Product> candidates) {
        if (seedIds == null || seedIds.isEmpty() || candidates.isEmpty()) {
            return Map.of();
        }
        ensureCache();
        if (vectorCache.isEmpty()) {
            return Map.of();
        }

        Map<Long, float[]> seedVectors = new HashMap<>();
        for (Long id : seedIds) {
            float[] vector = vectorCache.get(id);
            if (vector != null) {
                seedVectors.put(id, vector);
            }
        }
        if (seedVectors.isEmpty()) {
            return Map.of();
        }

        Map<Long, SeedMatch> result = new HashMap<>();
        for (Product candidate : candidates) {
            float[] vector = vectorCache.get(candidate.getId());
            if (vector == null) {
                continue;
            }
            double best = -1;
            Long bestSeedId = null;
            for (Map.Entry<Long, float[]> seed : seedVectors.entrySet()) {
                double score = EmbeddingService.cosine(vector, seed.getValue());
                if (score > best) {
                    best = score;
                    bestSeedId = seed.getKey();
                }
            }
            result.put(candidate.getId(), new SeedMatch(best, bestSeedId));
        }
        return result;
    }

    /** 商品文案 → 用于向量化的文本。名称和卖点放前面，长描述截断。 */
    private String buildProductText(Product p) {
        StringBuilder sb = new StringBuilder();
        sb.append("商品：").append(nullToEmpty(p.getName())).append('\n');
        if (p.getBrand() != null && !p.getBrand().isBlank()) {
            sb.append("品牌：").append(p.getBrand()).append('\n');
        }
        if (p.getCategory() != null && !p.getCategory().isBlank()) {
            sb.append("类目：").append(p.getCategory()).append('\n');
        }
        if (p.getSellingPoints() != null && !p.getSellingPoints().isBlank()) {
            sb.append("卖点：").append(p.getSellingPoints()).append('\n');
        }
        if (p.getDescription() != null && !p.getDescription().isBlank()) {
            sb.append("详情：").append(p.getDescription());
        }
        String text = sb.toString().trim();
        return text.length() > MAX_TEXT_LEN ? text.substring(0, MAX_TEXT_LEN) : text;
    }

    private float[] queryVector(String query) {
        String key = query.trim().toLowerCase(Locale.ROOT);
        float[] cached = queryCache.get(key);
        if (cached != null) {
            return cached;
        }
        if (System.currentTimeMillis() < embeddingDownUntil) {
            return null;
        }
        try {
            float[] vector = embeddingService.embed(key);
            queryCache.put(key, vector);
            return vector;
        } catch (Exception e) {
            embeddingDownUntil = System.currentTimeMillis() + EMBEDDING_COOLDOWN_MS;
            log.warn("查询向量化失败，本次降级为关键词搜索: {}", e.getMessage());
            return null;
        }
    }

    // ============ 缓存 ============

    private void ensureCache() {
        if (vectorCache != null) {
            return;
        }
        synchronized (this) {
            if (vectorCache != null) {
                return;
            }
            reloadCache();
        }
    }

    private void reloadCache() {
        List<Product> active = productMapper.selectList(new LambdaQueryWrapper<Product>()
                .eq(Product::getStatus, 1));
        Set<Long> activeIds = new HashSet<>();
        for (Product p : active) {
            activeIds.add(p.getId());
        }

        Map<Long, float[]> map = new HashMap<>();
        for (ProductEmbedding e : embeddingMapper.selectList(new LambdaQueryWrapper<>())) {
            if (!activeIds.contains(e.getProductId())) {
                continue;
            }
            float[] vector = fromJson(e.getEmbedding());
            if (vector != null) {
                map.put(e.getProductId(), vector);
            }
        }
        vectorCache = map;
        log.debug("商品向量缓存已加载: {} 条", map.size());
    }

    private void invalidateCache() {
        vectorCache = null;
    }

    // ============ 工具方法 ============

    /**
     * 关键词加成只用「完整 query + 空格分段」，不做 2 字滑窗。
     *
     * 滑窗会把「通勤」这种词从「适合通勤的降噪耳机」里拆出来，
     * 结果雨伞、双肩包因为详情里写了「通勤」也拿到加成、冲进结果。
     * 自然语言本来就该交给向量去理解；滑窗留给关键词兜底路径。
     */
    private static Set<String> keywordTerms(String query) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        Set<String> terms = new LinkedHashSet<>();
        if (q.isEmpty()) {
            return terms;
        }
        terms.add(q);
        for (String seg : q.split("[\\s,，。！!？?、/]+")) {
            if (seg.length() >= 2) {
                terms.add(seg);
            }
        }
        return terms;
    }

    private static boolean matchesKeyword(Product p, Set<String> terms) {
        String haystack = (nullToEmpty(p.getName()) + " "
                + nullToEmpty(p.getSellingPoints()) + " "
                + nullToEmpty(p.getDescription()) + " "
                + nullToEmpty(p.getBrand()) + " "
                + nullToEmpty(p.getCategory())).toLowerCase(Locale.ROOT);
        for (String term : terms) {
            if (haystack.contains(term)) {
                return true;
            }
        }
        return false;
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    private static String md5(String text) {
        return DigestUtils.md5DigestAsHex(text.getBytes(StandardCharsets.UTF_8));
    }

    private String toJson(float[] vector) {
        try {
            return objectMapper.writeValueAsString(vector);
        } catch (Exception e) {
            throw new IllegalStateException("向量序列化失败", e);
        }
    }

    private float[] fromJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, float[].class);
        } catch (Exception e) {
            log.warn("商品向量反序列化失败: {}", e.getMessage());
            return null;
        }
    }
}
