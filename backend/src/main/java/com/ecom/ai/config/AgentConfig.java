package com.ecom.ai.config;

import com.ecom.ai.agent.ShopAssistant;
import com.ecom.ai.agent.ShopTools;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.tool.ToolArgumentsErrorHandler;
import dev.langchain4j.service.tool.ToolExecutionErrorHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@RequiredArgsConstructor
public class AgentConfig {

    private final ChatModel chatModel;
    private final StreamingChatModel streamingChatModel;
    private final ShopTools shopTools;

    /**
     * 装配 Agent：
     *   chatModel          —— 大脑
     *   tools              —— 手脚（模型自己决定用哪个）
     *   chatMemoryProvider —— 记忆，按 sessionId 隔离，同一用户多轮对话能记住上下文
     *
     * 窗口 20 条消息：包含 user/assistant/tool 三种，够撑十几轮对话。
     * 记忆目前在内存里，重启会丢；阶段四再落库。
     */
    @Bean
    public ShopAssistant shopAssistant() {
        return AiServices.builder(ShopAssistant.class)
                .chatModel(chatModel)
                .streamingChatModel(streamingChatModel)
                .tools(shopTools)
                .chatMemoryProvider(sessionId ->
                        MessageWindowChatMemory.withMaxMessages(20))
                // 模型传错参数 → 把错误告诉它，让它自己改正重试
                .toolArgumentsErrorHandler(ToolArgumentsErrorHandler.sendExceptionMessageToLlm())
                // 工具内部异常 → 只给模型一句通用话术，绝不把 SQL 报错/堆栈/路径泄露出去
                .toolExecutionErrorHandler(
                        ToolExecutionErrorHandler.sendGenericMessageToLlmUnlessVisibleToLlm(
                                "查询服务暂时不可用，请稍后再试或转人工客服"))
                .build();
    }
}
