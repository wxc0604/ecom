package com.ecom.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ecom.ai.entity.ChatMessage;
import com.ecom.ai.entity.ChatSession;
import com.ecom.ai.mapper.ChatMessageMapper;
import com.ecom.ai.mapper.ChatSessionMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 聊天历史落库。
 *
 * LangChain4j 的 ChatMemory 只存在内存里，进程重启就没了，
 * 也拿不到历史给质检用。这里把用户问题和最终回答单独存一份，
 * 不影响 Agent 的对话记忆。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChatHistoryService {

    private final ChatSessionMapper sessionMapper;
    private final ChatMessageMapper messageMapper;

    public void recordUser(String sessionId, Long userId, String message) {
        ensureSession(sessionId, userId, message);
        save(sessionId, "user", message);
    }

    public void recordAssistant(String sessionId, String content) {
        if (content == null || content.isBlank()) {
            return;
        }
        save(sessionId, "assistant", content);
    }

    public List<ChatMessage> messages(String sessionId) {
        return messageMapper.selectList(new LambdaQueryWrapper<ChatMessage>()
                .eq(ChatMessage::getSessionId, sessionId)
                .orderByAsc(ChatMessage::getId));
    }

    public List<ChatSession> recentSessions(int limit) {
        return sessionMapper.selectList(new LambdaQueryWrapper<ChatSession>()
                .orderByDesc(ChatSession::getCreatedAt)
                .last("limit " + Math.min(Math.max(limit, 1), 500)));
    }

    private void ensureSession(String sessionId, Long userId, String firstMessage) {
        try {
            if (sessionMapper.selectById(sessionId) != null) {
                return;
            }
            ChatSession session = new ChatSession();
            session.setId(sessionId);
            session.setUserId(userId);
            session.setTitle(shorten(firstMessage, 60));
            session.setCreatedAt(LocalDateTime.now());
            sessionMapper.insert(session);
        } catch (Exception e) {
            // 并发首条消息：唯一键冲突，忽略
            log.debug("会话 {} 创建失败（可能已存在）: {}", sessionId, e.getMessage());
        }
    }

    private void save(String sessionId, String role, String content) {
        try {
            ChatMessage m = new ChatMessage();
            m.setSessionId(sessionId);
            m.setRole(role);
            m.setContent(content == null ? "" : content);
            m.setTokensIn(0);
            m.setTokensOut(0);
            m.setCreatedAt(LocalDateTime.now());
            messageMapper.insert(m);
        } catch (Exception e) {
            log.warn("聊天消息落库失败 session={} role={}: {}", sessionId, role, e.getMessage());
        }
    }

    private static String shorten(String s, int max) {
        if (s == null) {
            return "新会话";
        }
        String t = s.trim().replaceAll("\\s+", " ");
        return t.length() <= max ? t : t.substring(0, max);
    }
}
