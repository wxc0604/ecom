package com.ecom.ai.controller;

import com.ecom.ai.service.EmbeddingService;
import com.ecom.ai.service.TextChunker;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 阶段二调试接口：不依赖数据库，用来直观感受切块和相似度。
 */
@RestController
@RequestMapping("/api/rag/debug")
@RequiredArgsConstructor
public class RagDebugController {

    private final TextChunker chunker;
    private final EmbeddingService embeddingService;

    /** 看一段文字会被切成什么样 */
    @GetMapping("/chunk")
    public Map<String, Object> chunk(@RequestParam("text") String text,
                                     @RequestParam(value = "maxLen", defaultValue = "400") int maxLen,
                                     @RequestParam(value = "overlap", defaultValue = "60") int overlap) {
        List<String> chunks = chunker.chunk(text, maxLen, overlap);

        List<Map<String, Object>> detail = new ArrayList<>();
        for (int i = 0; i < chunks.size(); i++) {
            String c = chunks.get(i);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("index", i);
            m.put("length", c.length());
            m.put("content", c);
            detail.add(m);
        }

        return Map.of("chunkCount", chunks.size(), "maxLen", maxLen, "overlap", overlap, "chunks", detail);
    }

    /** 直接比较两段话的语义相似度 */
    @GetMapping("/similarity")
    public Map<String, Object> similarity(@RequestParam("a") String a,
                                          @RequestParam("b") String b) {
        double score = embeddingService.similarity(a, b);
        return Map.of(
                "a", a,
                "b", b,
                "similarity", Math.round(score * 1000) / 1000.0,
                "判断", judge(score)
        );
    }

    private String judge(double score) {
        if (score >= 0.7) return "非常相关";
        if (score >= 0.6) return "相关";
        if (score >= 0.45) return "有点关系";
        return "基本无关";
    }
}
