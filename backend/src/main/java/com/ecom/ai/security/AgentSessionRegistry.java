package com.ecom.ai.security;

import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 会话 → 用户 注册表。
 *
 * 为什么需要它？
 *   ThreadLocal（UserContext）只在当前请求线程有效。
 *   SSE 流式对话里，模型回调、工具执行发生在 HTTP 客户端的回调线程上，
 *   拿不到请求线程的 ThreadLocal，会退化成"未登录"。
 *
 *   所以在开始流式对话时把 userId 绑定到 sessionId，
 *   工具通过 sessionId 反查用户，跨线程也不会丢身份。
 */
@Service
public class AgentSessionRegistry {

    private final Map<String, Long> sessionUser = new ConcurrentHashMap<>();

    public void bind(String sessionId, Long userId) {
        if (sessionId != null && !sessionId.isBlank() && userId != null) {
            sessionUser.put(sessionId, userId);
        }
    }

    public Long userIdOf(String sessionId) {
        return sessionId == null ? null : sessionUser.get(sessionId);
    }

    /**
     * 优先取会话绑定的用户；取不到就退回当前线程上下文（同步接口场景）；
     * 再取不到用演示用户兜底，保证匿名用户体验不中断。
     */
    public long userIdOfOrDefault(String sessionId) {
        Long bound = userIdOf(sessionId);
        if (bound != null) {
            return bound;
        }
        return UserContext.currentOrDefault();
    }
}
