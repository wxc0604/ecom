package com.ecom.ai.service;

import com.ecom.ai.config.AiProperties;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * RAG 核心：检索 → 拼 Prompt → 生成。
 *
 * 注意这里不是"把资料丢给模型让它自由发挥"，
 * 而是用 System Message 严格约束：只能用资料回答，没有就说不知道。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RagService {

    private final VectorStoreService vectorStore;
    private final ChatModel chatModel;
    private final AiProperties props;

    public record RagAnswer(String answer, List<VectorStoreService.ChunkHit> sources,
                            boolean fallback, double topScore) {
    }

    private static final String SYSTEM_PROMPT = """
            你是「星选商城」的在线客服，名字叫小星。

            回答规则（必须严格遵守）：
            1. 只能依据【参考资料】中的内容回答。资料里没有的信息，直接说"这个我不太确定"，
               并建议用户转人工客服，禁止编造任何价格、库存、时效、政策。
            2. 语气亲切自然，像真人客服，不要说"根据参考资料"这类话。
            3. 回答简洁，一般不超过 150 字；用户要求详细时才展开。
            4. 用户情绪不好时，先安抚，再解决问题。
            5. 不要主动推销，不要提及你是 AI 模型。
            """;

    public RagAnswer ask(String question) {
        int topK = props.getRag().getTopK();
        double minScore = props.getRag().getMinScore();

        List<VectorStoreService.ChunkHit> hits = vectorStore.search(question, topK);
        double topScore = hits.isEmpty() ? 0 : hits.get(0).score();

        if (hits.isEmpty() || topScore < minScore) {
            log.info("检索不到相关内容, topScore={}", topScore);
            return new RagAnswer(
                    "这个问题我不太确定，我帮你转接人工客服好吗？",
                    hits, true, topScore);
        }

        String context = IntStream.range(0, hits.size())
                .mapToObj(i -> "【资料" + (i + 1) + "｜" + hits.get(i).docTitle() + "】\n" + hits.get(i).content())
                .collect(Collectors.joining("\n\n"));

        String userPrompt = "【参考资料】\n" + context + "\n\n【用户问题】\n" + question;

        List<ChatMessage> messages = List.of(
                SystemMessage.from(SYSTEM_PROMPT),
                UserMessage.from(userPrompt)
        );

        String answer = chatModel.chat(messages).aiMessage().text();
        log.info("RAG 回答完成, topScore={}, 参考 {} 条", topScore, hits.size());

        return new RagAnswer(answer, hits, false, topScore);
    }
}
