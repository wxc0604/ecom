package com.ecom.ai.controller;

import com.ecom.ai.agent.ShopAssistant;
import com.ecom.ai.security.AgentSessionRegistry;
import com.ecom.ai.security.UserContext;
import com.ecom.ai.service.ChatHistoryService;
import com.ecom.ai.service.ProductContextService;
import dev.langchain4j.service.TokenStream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Slf4j
@RestController
@RequestMapping("/api/agent")
@RequiredArgsConstructor
public class AgentController {

    private final ShopAssistant shopAssistant;
    private final ProductContextService productContext;
    private final AgentSessionRegistry sessionRegistry;
    private final ChatHistoryService chatHistoryService;

    /** 工具名 → 给用户看的提示语 */
    private static final Map<String, String> TOOL_LABEL = Map.of(
            "queryOrder", "正在查询订单…",
            "listUserOrders", "正在查询你的订单…",
            "checkStock", "正在查询库存…",
            "searchProducts", "正在搜索商品…",
            "searchKnowledge", "正在查阅店铺政策…"
    );

    public record ChatRequest(String sessionId, String message) {
    }

    // ============ 同步版（调试用） ============

    @PostMapping("/chat")
    public Map<String, Object> chat(@RequestBody ChatRequest req) {
        String sessionId = resolveSession(req.sessionId());
        // ThreadLocal 只在当前线程有效，先把身份绑定到会话
        if (UserContext.get() != null) {
            sessionRegistry.bind(sessionId, UserContext.get());
        }

        chatHistoryService.recordUser(sessionId, UserContext.get(), req.message());

        long start = System.currentTimeMillis();
        String answer = shopAssistant.chat(sessionId, req.message());
        long cost = System.currentTimeMillis() - start;
        chatHistoryService.recordAssistant(sessionId, answer);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sessionId", sessionId);
        result.put("question", req.message());
        result.put("answer", answer);
        result.put("耗时毫秒", cost);
        return result;
    }

    // ============ 流式版（前端用这个） ============

    /**
     * SSE 事件协议：
     *   event: tool        data: {"name":"queryOrder","label":"正在查询订单…"}
     *   event: tool_end    data: {"name":"queryOrder","failed":false}
     *   event: token       data: 文字片段
     *   event: done        data: [DONE]
     *   event: error       data: 错误描述
     */
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@RequestParam(value = "sessionId", required = false) String sessionId,
                             @RequestParam("message") String message) {

        String sid = resolveSession(sessionId);
        // 关键：SSE 的模型回调在别的线程执行，ThreadLocal 传不过去，
        // 必须在这里把"会话 → 用户"绑定好。
        // 只绑定真实登录用户——匿名访问不能冒用演示账号的身份。
        if (UserContext.get() != null) {
            sessionRegistry.bind(sid, UserContext.get());
        }

        SseEmitter emitter = new SseEmitter(180_000L);
        emitter.onTimeout(emitter::complete);
        emitter.onError(e -> log.warn("SSE 异常: {}", e.getMessage()));

        // 让前端拿到 sessionId（首次对话时是后端生成的）
        send(emitter, "session", sid);

        // 落库一份聊天记录，供平台端质检
        chatHistoryService.recordUser(sid, UserContext.get(), message);
        StringBuffer answerBuffer = new StringBuffer();

        TokenStream stream = shopAssistant.chatStream(sid, message);

        stream.beforeToolExecution(before ->
                        send(emitter, "tool", Map.of(
                                "name", before.request().name(),
                                "label", TOOL_LABEL.getOrDefault(before.request().name(), "正在处理…"))))
                .onToolExecuted(exec -> {
                    String toolName = exec.request().name();
                    send(emitter, "tool_end", Map.of(
                            "name", toolName,
                            "failed", exec.hasFailed()));

                    // 搜索商品后，把结构化卡片单独推给前端渲染
                    if ("searchProducts".equals(toolName)) {
                        send(emitter, "products", productContext.get(sid));
                    }
                })
                .onPartialResponse(token -> {
                    answerBuffer.append(token);
                    send(emitter, "token", token);
                })
                .onCompleteResponse(resp -> {
                    chatHistoryService.recordAssistant(sid, answerBuffer.toString());
                    send(emitter, "done", "[DONE]");
                    emitter.complete();
                })
                .onError(err -> {
                    log.error("Agent 流式调用失败", err);
                    chatHistoryService.recordAssistant(sid, answerBuffer.toString());
                    send(emitter, "error",
                            err.getMessage() == null ? "服务暂时不可用" : err.getMessage());
                    emitter.complete();
                })
                .start();

        return emitter;
    }

    private String resolveSession(String sessionId) {
        return (sessionId == null || sessionId.isBlank())
                ? UUID.randomUUID().toString()
                : sessionId;
    }

    /** 统一发送，客户端断开时静默处理，避免日志刷屏 */
    private void send(SseEmitter emitter, String event, Object data) {
        try {
            emitter.send(SseEmitter.event().name(event).data(data));
        } catch (IOException | IllegalStateException e) {
            log.debug("SSE 发送失败（客户端可能已断开）: {}", e.getMessage());
        }
    }
}
