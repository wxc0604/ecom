package com.ecom.ai.controller;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import dev.langchain4j.model.embedding.EmbeddingModel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Arrays;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ChatController {

    private final ChatModel chatModel;
    private final StreamingChatModel streamingChatModel;
    private final EmbeddingModel embeddingModel;

    /** 同步：一句话进，完整回答出 */
    @GetMapping("/chat/test")
    public Map<String, Object> test(@RequestParam("msg") String msg) {
        String answer = chatModel.chat(msg);
        return Map.of("question", msg, "answer", answer);
    }

    /**
     * 流式：SSE，模型每吐一个字就推一次。
     *
     * 事件协议（前端按这个对接）：
     *   event: token  data: 片段文字
     *   event: done   data: [DONE]
     *   event: error  data: 错误信息
     */
    @GetMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@RequestParam("msg") String msg) {
        // 超时 2 分钟，防止客户端断连后线程一直挂着
        SseEmitter emitter = new SseEmitter(120_000L);

        emitter.onTimeout(emitter::complete);
        emitter.onError(e -> log.warn("SSE 连接异常: {}", e.getMessage()));

        streamingChatModel.chat(msg, new StreamingChatResponseHandler() {

            @Override
            public void onPartialResponse(String token) {
                try {
                    emitter.send(SseEmitter.event().name("token").data(token));
                } catch (IOException e) {
                    // 浏览器刷新/关闭会走到这里，属于正常断连，不用报错
                    log.debug("客户端已断开: {}", e.getMessage());
                    emitter.complete();
                }
            }

            @Override
            public void onCompleteResponse(ChatResponse response) {
                try {
                    emitter.send(SseEmitter.event().name("done").data("[DONE]"));
                } catch (IOException ignored) {
                    // 同上
                }
                emitter.complete();
            }

            @Override
            public void onError(Throwable error) {
                log.error("模型调用失败", error);
                try {
                    emitter.send(SseEmitter.event().name("error")
                            .data(error.getMessage() == null ? "模型调用失败" : error.getMessage()));
                } catch (IOException ignored) {
                }
                emitter.complete();
            }
        });

        return emitter;
    }

    /** 确认 embedding 链路 */
    @GetMapping("/embedding/test")
    public Map<String, Object> embeddingTest(@RequestParam("msg") String msg) {
        float[] vector = embeddingModel.embed(msg).content().vector();
        return Map.of(
                "text", msg,
                "dimension", vector.length,
                "first5", Arrays.copyOf(vector, Math.min(5, vector.length))
        );
    }
}
