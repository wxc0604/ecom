package com.ecom.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ecom.ai.entity.Product;
import com.ecom.ai.entity.Review;
import com.ecom.ai.entity.ReviewAnalysis;
import com.ecom.ai.entity.Shop;
import com.ecom.ai.mapper.ProductMapper;
import com.ecom.ai.mapper.ReviewAnalysisMapper;
import com.ecom.ai.mapper.ReviewMapper;
import com.ecom.ai.mapper.ShopMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * AI 评价情感分析 / 差评预警。
 *
 * 新评价入库后异步分析；老评价可以用商户端/平台端按钮批量补分析。
 * 高风险（1-2 星或明确投诉）会给店主发站内信，并带上 AI 建议回复。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReviewAnalysisService {

    private final ReviewMapper reviewMapper;
    private final ReviewAnalysisMapper analysisMapper;
    private final ProductMapper productMapper;
    private final ShopMapper shopMapper;
    private final MessageService messageService;
    private final ChatModel chatModel;
    private final ObjectMapper objectMapper;

    private static final String SYSTEM = """
            你是电商平台的评价分析助手。根据星级和评价内容判断用户情绪与风险，
            只输出一个 JSON 对象，不要解释、不要 Markdown。

            JSON 字段：
            - sentiment: POSITIVE / NEUTRAL / NEGATIVE
            - risk: LOW / MEDIUM / HIGH
            - tags: 问题标签数组，从 [质量, 物流, 客服, 价格, 描述不符, 尺寸, 售后, 安全, 其他] 里选，最多 3 个
            - summary: 一句话概括用户的核心反馈（30 字以内）
            - suggestedReply: 给商家的回复建议（50 字以内，真诚具体、不推诿）

            风险规则：
            - 1-2 星、要求退款/退货、质量问题、安全问题、明显愤怒 → HIGH
            - 3 星或褒贬参半 → MEDIUM
            - 4-5 星且无负面内容 → LOW

            示例：
            {"sentiment":"NEGATIVE","risk":"HIGH","tags":["质量","售后"],
             "summary":"耳机左声道有杂音，用户要求退换","suggestedReply":"非常抱歉影响使用，请私信订单号，我们马上为您安排换新。"}
            """;

    /** 已分析过的直接返回 */
    public ReviewAnalysis get(Long reviewId) {
        return analysisMapper.selectOne(new LambdaQueryWrapper<ReviewAnalysis>()
                .eq(ReviewAnalysis::getReviewId, reviewId));
    }

    public Map<Long, ReviewAnalysis> mapByReviewIds(Collection<Long> reviewIds) {
        if (reviewIds == null || reviewIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, ReviewAnalysis> map = new HashMap<>();
        for (ReviewAnalysis a : analysisMapper.selectList(new LambdaQueryWrapper<ReviewAnalysis>()
                .in(ReviewAnalysis::getReviewId, reviewIds))) {
            map.put(a.getReviewId(), a);
        }
        return map;
    }

    /** 新评价入库后异步跑，不阻塞用户提交 */
    public void analyzeAsync(Long reviewId) {
        CompletableFuture.runAsync(() -> {
            try {
                analyze(reviewId);
            } catch (Exception e) {
                log.warn("评价 {} AI 分析失败: {}", reviewId, e.getMessage());
            }
        });
    }

    /** 分析一条评价；已存在则直接返回。失败抛异常，由调用方决定是否吞掉。 */
    public ReviewAnalysis analyze(Long reviewId) {
        ReviewAnalysis existing = get(reviewId);
        if (existing != null) {
            return existing;
        }
        Review review = reviewMapper.selectById(reviewId);
        if (review == null) {
            return null;
        }
        Product product = productMapper.selectById(review.getProductId());

        String user = String.format("""
                商品：%s
                星级：%d 星（满分 5 星）
                评价内容：%s
                """,
                product == null ? "未知商品" : product.getName(),
                review.getScore() == null ? 0 : review.getScore(),
                review.getContent() == null || review.getContent().isBlank()
                        ? "（用户没有填写文字）" : review.getContent());

        String raw = chatModel.chat(List.of(
                SystemMessage.from(SYSTEM),
                UserMessage.from(user)
        )).aiMessage().text();

        JsonNode node;
        try {
            node = objectMapper.readTree(extractJson(raw));
        } catch (Exception e) {
            throw new IllegalStateException("AI 返回格式异常: " + raw, e);
        }
        String sentiment = normalizeSentiment(node.path("sentiment").asText("NEUTRAL"));
        String risk = normalizeRisk(node.path("risk").asText("LOW"));

        // 模型偶尔会把低星判成低风险，这里用星级兜底
        if (review.getScore() != null && review.getScore() <= 2) {
            risk = "HIGH";
            if ("POSITIVE".equals(sentiment)) {
                sentiment = "NEGATIVE";
            }
        }

        List<String> tags = new ArrayList<>();
        JsonNode tagsNode = node.path("tags");
        if (tagsNode.isArray()) {
            tagsNode.forEach(t -> {
                String tag = t.asText("").trim();
                if (!tag.isEmpty() && !tags.contains(tag)) {
                    tags.add(tag);
                }
            });
        } else if (!tagsNode.asText("").isBlank()) {
            for (String tag : tagsNode.asText("").split("[,，]")) {
                if (!tag.isBlank()) {
                    tags.add(tag.trim());
                }
            }
        }

        ReviewAnalysis analysis = new ReviewAnalysis();
        analysis.setReviewId(reviewId);
        analysis.setSentiment(sentiment);
        analysis.setRiskLevel(risk);
        analysis.setTags(tags.isEmpty() ? null : String.join(",", tags));
        analysis.setSummary(cap(node.path("summary").asText(""), 300));
        analysis.setSuggestedReply(cap(node.path("suggestedReply").asText(""), 300));
        analysis.setCreatedAt(LocalDateTime.now());
        try {
            analysisMapper.insert(analysis);
        } catch (Exception e) {
            // 并发重复分析：唯一键冲突，返回已有记录
            ReviewAnalysis another = get(reviewId);
            if (another != null) {
                return another;
            }
            throw e;
        }

        log.info("评价 {} 分析完成：{} / {}", reviewId, sentiment, risk);
        if ("HIGH".equals(risk)) {
            notifyMerchant(review, analysis);
        }
        return analysis;
    }

    /** 平台端：批量分析全站未处理评价 */
    public Map<String, Object> analyzePending(int limit) {
        // 先分析低分评价，差评预警才有意义；低分分析完再轮到高分
        List<Review> recent = reviewMapper.selectList(new LambdaQueryWrapper<Review>()
                .orderByAsc(Review::getScore)
                .orderByDesc(Review::getId)
                .last("limit 200"));
        return analyzeMissing(recent, limit);
    }

    /** 商户端：只分析自己店铺商品的评价 */
    public Map<String, Object> analyzePendingForShop(Long shopId, int limit) {
        List<Long> productIds = productMapper.selectList(new LambdaQueryWrapper<Product>()
                        .eq(Product::getShopId, shopId))
                .stream().map(Product::getId).toList();
        if (productIds.isEmpty()) {
            return zeroResult();
        }
        List<Review> recent = reviewMapper.selectList(new LambdaQueryWrapper<Review>()
                .in(Review::getProductId, productIds)
                .orderByAsc(Review::getScore)
                .orderByDesc(Review::getId)
                .last("limit 200"));
        return analyzeMissing(recent, limit);
    }

    private Map<String, Object> analyzeMissing(List<Review> reviews, int requestedLimit) {
        int limit = Math.min(Math.max(requestedLimit, 1), 10);
        Map<Long, ReviewAnalysis> analyzed = mapByReviewIds(
                reviews.stream().map(Review::getId).toList());

        int success = 0;
        int failed = 0;
        for (Review review : reviews) {
            if (success + failed >= limit) {
                break;
            }
            if (analyzed.containsKey(review.getId())) {
                continue;
            }
            try {
                analyze(review.getId());
                success++;
            } catch (Exception e) {
                failed++;
                log.warn("评价 {} 批量分析失败: {}", review.getId(), e.getMessage());
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("分析成功", success);
        result.put("分析失败", failed);
        return result;
    }

    // ============ 查询 / 统计 ============

    public long countHighRisk() {
        return analysisMapper.selectCount(new LambdaQueryWrapper<ReviewAnalysis>()
                .eq(ReviewAnalysis::getRiskLevel, "HIGH"));
    }

    public Map<String, Object> stats() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("HIGH", analysisMapper.selectCount(new LambdaQueryWrapper<ReviewAnalysis>()
                .eq(ReviewAnalysis::getRiskLevel, "HIGH")));
        m.put("MEDIUM", analysisMapper.selectCount(new LambdaQueryWrapper<ReviewAnalysis>()
                .eq(ReviewAnalysis::getRiskLevel, "MEDIUM")));
        m.put("total", analysisMapper.selectCount(new LambdaQueryWrapper<>()));
        return m;
    }

    /** 平台端差评预警列表：HIGH + MEDIUM */
    public List<Map<String, Object>> riskReviews(int limit) {
        int n = Math.min(Math.max(limit, 1), 50);
        List<ReviewAnalysis> analyses = analysisMapper.selectList(
                new LambdaQueryWrapper<ReviewAnalysis>()
                        .in(ReviewAnalysis::getRiskLevel, List.of("HIGH", "MEDIUM"))
                        .orderByDesc(ReviewAnalysis::getId)
                        .last("limit " + n));

        List<Map<String, Object>> result = new ArrayList<>();
        for (ReviewAnalysis a : analyses) {
            Review r = reviewMapper.selectById(a.getReviewId());
            if (r == null) {
                continue;
            }
            Product p = productMapper.selectById(r.getProductId());
            Shop shop = p == null ? null : shopMapper.selectById(p.getShopId());

            Map<String, Object> m = new LinkedHashMap<>();
            m.put("reviewId", r.getId());
            m.put("productName", p == null ? "" : p.getName());
            m.put("shopName", shop == null ? "" : shop.getName());
            m.put("userNickname", r.getUserNickname());
            m.put("score", r.getScore());
            m.put("content", r.getContent());
            m.put("createdAt", r.getCreatedAt());
            m.put("sentiment", a.getSentiment());
            m.put("riskLevel", a.getRiskLevel());
            m.put("tags", a.getTags() == null ? List.of() : List.of(a.getTags().split(",")));
            m.put("summary", a.getSummary());
            m.put("suggestedReply", a.getSuggestedReply());
            result.add(m);
        }
        return result;
    }

    // ============ 通知 ============

    private void notifyMerchant(Review review, ReviewAnalysis analysis) {
        try {
            Product product = productMapper.selectById(review.getProductId());
            if (product == null) {
                return;
            }
            Shop shop = shopMapper.selectById(product.getShopId());
            if (shop == null || shop.getOwnerUserId() == null) {
                return;
            }
            String content = String.format(
                    "商品「%s」收到 %d 星评价：%s%nAI 判断：%s%n建议回复：%s",
                    product.getName(),
                    review.getScore() == null ? 0 : review.getScore(),
                    review.getContent() == null || review.getContent().isBlank()
                            ? "（无文字）" : review.getContent(),
                    analysis.getSummary() == null ? "" : analysis.getSummary(),
                    analysis.getSuggestedReply() == null ? "" : analysis.getSuggestedReply());
            messageService.send(shop.getOwnerUserId(), "REVIEW_RISK",
                    "⚠️ 高风险差评预警", cap(content, 500), "reviews");
        } catch (Exception e) {
            log.warn("差评预警站内信发送失败 review={}: {}", review.getId(), e.getMessage());
        }
    }

    // ============ 工具 ============

    private static String normalizeSentiment(String raw) {
        String s = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        return List.of("POSITIVE", "NEUTRAL", "NEGATIVE").contains(s) ? s : "NEUTRAL";
    }

    private static String normalizeRisk(String raw) {
        String s = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        return List.of("LOW", "MEDIUM", "HIGH").contains(s) ? s : "LOW";
    }

    private static String cap(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max);
    }

    private static String extractJson(String text) {
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) {
            throw new IllegalArgumentException("AI 未返回 JSON");
        }
        return text.substring(start, end + 1);
    }

    private static Map<String, Object> zeroResult() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("分析成功", 0);
        m.put("分析失败", 0);
        return m;
    }
}
