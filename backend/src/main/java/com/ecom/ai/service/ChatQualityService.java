package com.ecom.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ecom.ai.entity.ChatMessage;
import com.ecom.ai.entity.ChatQuality;
import com.ecom.ai.entity.ChatSession;
import com.ecom.ai.mapper.ChatQualityMapper;
import com.ecom.ai.mapper.ChatSessionMapper;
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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 客服质检：读会话记录，给准确性/解决率/态度/效率打分。
 *
 * 质检结果是"管理视角"的数据：平台端看整体服务质量，
 * 后续可以按标签做 Bad Case 回归、优化 Prompt 和知识库。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChatQualityService {

    private final ChatSessionMapper sessionMapper;
    private final ChatQualityMapper qualityMapper;
    private final ChatHistoryService chatHistoryService;
    private final ChatModel chatModel;
    private final ObjectMapper objectMapper;

    private static final String SYSTEM = """
            你是电商平台的 AI 客服质检员。阅读用户与 AI 客服的对话，
            从四个维度打分（0-100）并给出综合分，只输出一个 JSON 对象。

            JSON 字段：
            - score：综合得分 0-100
            - accuracy：准确性，信息是否与事实一致，是否编造订单/库存/政策
            - resolution：解决率，是否真正解决用户问题，必要时是否转人工/建工单
            - attitude：服务态度，是否礼貌、有共情、不推诿
            - efficiency：效率，回答是否简洁、不绕圈、工具使用是否合理
            - tags：问题或亮点标签数组，最多 3 个，
              如 [回答准确, 成功下单, 答非所问, 信息错误, 未解决, 兜底及时]
            - summary：一句话总结本次会话
            - suggestion：一句改进建议（50 字以内）

            评分参考：
            - 答非所问、编造信息、态度生硬 → 低于 60
            - 基本正常但没解决问题 → 60-75
            - 信息准确且问题解决 → 80 以上

            示例：
            {"score":85,"accuracy":90,"resolution":80,"attitude":95,"efficiency":75,
             "tags":["回答准确","成功下单"],"summary":"用户咨询耳机降噪，客服推荐并完成下单",
             "suggestion":"可主动补充续航和保修信息"}
            """;

    public ChatQuality get(String sessionId) {
        return qualityMapper.selectOne(new LambdaQueryWrapper<ChatQuality>()
                .eq(ChatQuality::getSessionId, sessionId));
    }

    /**
     * 批量质检最近的会话，已质检过的跳过。
     * 由于聊天记录是最近才开始落库的，历史为空时返回 0 条。
     */
    public Map<String, Object> analyzePending(int limit) {
        int target = Math.min(Math.max(limit, 1), 10);
        List<ChatSession> sessions = chatHistoryService.recentSessions(200);

        int success = 0;
        int failed = 0;
        int skipped = 0;
        for (ChatSession session : sessions) {
            if (success + failed >= target) {
                break;
            }
            if (get(session.getId()) != null) {
                continue;
            }
            List<ChatMessage> messages = chatHistoryService.messages(session.getId());
            long assistantCount = messages.stream().filter(m -> "assistant".equals(m.getRole())).count();
            if (assistantCount == 0) {
                skipped++;
                continue;
            }
            try {
                analyze(session.getId());
                success++;
            } catch (Exception e) {
                failed++;
                log.warn("会话 {} 质检失败: {}", session.getId(), e.getMessage());
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("质检成功", success);
        result.put("质检失败", failed);
        result.put("跳过（无回答）", skipped);
        return result;
    }

    public ChatQuality analyze(String sessionId) {
        ChatQuality existing = get(sessionId);
        if (existing != null) {
            return existing;
        }
        ChatSession session = sessionMapper.selectById(sessionId);
        if (session == null) {
            return null;
        }
        List<ChatMessage> messages = chatHistoryService.messages(sessionId);
        if (messages.isEmpty()) {
            return null;
        }

        String transcript = buildTranscript(messages);
        if (transcript.isBlank()) {
            return null;
        }

        String raw = chatModel.chat(List.of(
                SystemMessage.from(SYSTEM),
                UserMessage.from("以下是本次会话记录：\n\n" + transcript)
        )).aiMessage().text();

        JsonNode node;
        try {
            node = objectMapper.readTree(extractJson(raw));
        } catch (Exception e) {
            throw new IllegalStateException("AI 返回格式异常: " + raw, e);
        }

        ChatQuality quality = new ChatQuality();
        quality.setSessionId(sessionId);
        quality.setUserId(session.getUserId());
        quality.setScore(score(node.path("score"), 75));
        quality.setAccuracy(score(node.path("accuracy"), 75));
        quality.setResolution(score(node.path("resolution"), 75));
        quality.setAttitude(score(node.path("attitude"), 75));
        quality.setEfficiency(score(node.path("efficiency"), 75));

        List<String> tags = new ArrayList<>();
        JsonNode tagsNode = node.path("tags");
        if (tagsNode.isArray()) {
            tagsNode.forEach(t -> {
                String tag = t.asText("").trim();
                if (!tag.isEmpty() && !tags.contains(tag)) {
                    tags.add(tag);
                }
            });
        }
        quality.setTags(tags.isEmpty() ? null : String.join(",", tags));
        quality.setSummary(cap(node.path("summary").asText(""), 300));
        quality.setSuggestion(cap(node.path("suggestion").asText(""), 300));
        quality.setMessageCount(messages.size());
        quality.setCreatedAt(LocalDateTime.now());

        try {
            qualityMapper.insert(quality);
        } catch (Exception e) {
            ChatQuality another = get(sessionId);
            if (another != null) {
                return another;
            }
            throw e;
        }

        log.info("会话 {} 质检完成：{} 分", sessionId, quality.getScore());
        return quality;
    }

    /** 平台端质检列表 */
    public List<Map<String, Object>> list(int limit) {
        int n = Math.min(Math.max(limit, 1), 50);
        List<ChatQuality> qualities = qualityMapper.selectList(new LambdaQueryWrapper<ChatQuality>()
                .orderByDesc(ChatQuality::getId)
                .last("limit " + n));

        List<Map<String, Object>> result = new ArrayList<>();
        for (ChatQuality q : qualities) {
            ChatSession session = sessionMapper.selectById(q.getSessionId());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("sessionId", q.getSessionId());
            m.put("userId", q.getUserId());
            m.put("title", session == null ? "会话" : session.getTitle());
            m.put("messageCount", q.getMessageCount());
            m.put("score", q.getScore());
            m.put("accuracy", q.getAccuracy());
            m.put("resolution", q.getResolution());
            m.put("attitude", q.getAttitude());
            m.put("efficiency", q.getEfficiency());
            m.put("tags", q.getTags() == null ? List.of() : List.of(q.getTags().split(",")));
            m.put("summary", q.getSummary());
            m.put("suggestion", q.getSuggestion());
            m.put("createdAt", q.getCreatedAt());
            result.add(m);
        }
        return result;
    }

    public Map<String, Object> stats() {
        List<ChatQuality> all = qualityMapper.selectList(new LambdaQueryWrapper<>());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("count", all.size());
        m.put("avg", all.isEmpty() ? 0
                : Math.round(all.stream().mapToInt(ChatQuality::getScore).average().orElse(0) * 10) / 10.0);
        m.put("low", all.stream().filter(q -> q.getScore() < 60).count());
        return m;
    }

    // ============ 工具 ============

    private static String buildTranscript(List<ChatMessage> messages) {
        StringBuilder sb = new StringBuilder();
        for (ChatMessage m : messages) {
            if (m.getContent() == null || m.getContent().isBlank()) {
                continue;
            }
            String role = "user".equals(m.getRole()) ? "用户" : "客服";
            sb.append(role).append("：").append(cap(m.getContent().trim(), 800)).append('\n');
            if (sb.length() > 6000) {
                break;
            }
        }
        return sb.toString();
    }

    private static int score(JsonNode node, int fallback) {
        int value = node.isNumber() ? node.asInt() : fallback;
        return Math.max(0, Math.min(100, value));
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
}
