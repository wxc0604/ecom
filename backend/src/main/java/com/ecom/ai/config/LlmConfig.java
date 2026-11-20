package com.ecom.ai.config;

import com.ecom.ai.service.UsageStatsService;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.openai.OpenAiEmbeddingModel;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.util.List;

/**
 * 模型装配。
 *
 * DeepSeek 和硅基流动都提供 OpenAI 兼容接口，所以统一用 langchain4j-open-ai 适配，
 * 只换 baseUrl / modelName 就能切换厂商。
 */
@Configuration
@RequiredArgsConstructor
public class LlmConfig {

    private final AiProperties props;
    private final UsageStatsService usageStats;

    /** 同步对话模型：给需要完整结果的场景用（RAG、工具调用） */
    @Bean
    public ChatModel chatModel() {
        AiProperties.Chat c = props.getChat();
        return OpenAiChatModel.builder()
                .baseUrl(c.getBaseUrl())
                .apiKey(c.getApiKey())
                .modelName(c.getModel())
                .temperature(c.getTemperature())
                .timeout(Duration.ofSeconds(60))
                .logRequests(false)
                .logResponses(false)
                .listeners(List.of(usageStats))
                .build();
    }

    /** 流式对话模型：给前端打字机效果用 */
    @Bean
    public StreamingChatModel streamingChatModel() {
        AiProperties.Chat c = props.getChat();
        return OpenAiStreamingChatModel.builder()
                .baseUrl(c.getBaseUrl())
                .apiKey(c.getApiKey())
                .modelName(c.getModel())
                .temperature(c.getTemperature())
                .timeout(Duration.ofSeconds(60))
                .listeners(List.of(usageStats))
                .build();
    }

    /** Embedding 模型：第一次真正用到是在阶段二（RAG） */
    @Bean
    public EmbeddingModel embeddingModel() {
        AiProperties.Embedding e = props.getEmbedding();
        return OpenAiEmbeddingModel.builder()
                .baseUrl(e.getBaseUrl())
                .apiKey(e.getApiKey())
                .modelName(e.getModel())
                .timeout(Duration.ofSeconds(60))
                .build();
    }
}
