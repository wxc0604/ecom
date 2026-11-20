package com.ecom.ai.controller;

import com.ecom.ai.agent.ShopAssistant;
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

        long start = System.currentTimeMillis();
        String answer = shopAssistant.chat(sessionId, req.message());
        long cost = System.currentTimeMillis() - start;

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
        SseEmitter emitter = new SseEmitter(180_000L);
        emitter.onTimeout(emitter::complete);
        emitter.onError(e -> log.warn("SSE 异常: {}", e.getMessage()));

        // 让前端拿到 sessionId（首次对话时是后端生成的）
        send(emitter, "session", sid);

        TokenStream stream = shopAssistant.chatStream(sid, message);

        stream.beforeToolExecution(before ->
                        send(emitter, "tool", Map.of(
                                "name", before.request().name(),
                                "label", TOOL_LABEL.getOrDefault(before.request().name(), "正在处理…"))))
                .onToolExecuted(exec ->
                        send(emitter, "tool_end", Map.of(
                                "name", exec.request().name(),
                                "failed", exec.hasFailed())))
                .onPartialResponse(token -> send(emitter, "token", token))
                .onCompleteResponse(resp -> {
                    send(emitter, "done", "[DONE]");
                    emitter.complete();
                })
                .onError(err -> {
                    log.error("Agent 流式调用失败", err);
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
