package com.ecom.ai.controller;

import com.ecom.ai.service.RagService;
import com.ecom.ai.service.VectorStoreService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/rag")
@RequiredArgsConstructor
public class RagController {

    private final VectorStoreService vectorStore;
    private final RagService ragService;

    /** 重建知识库：文档改动后跑一次 */
    @PostMapping("/ingest")
    public Map<String, Object> ingest() {
        return vectorStore.rebuildAll();
    }

    /** 只检索不生成，用于调试"到底召回了什么" */
    @GetMapping("/search")
    public Map<String, Object> search(@RequestParam("q") String q,
                                      @RequestParam(value = "topK", defaultValue = "4") int topK) {
        List<VectorStoreService.ChunkHit> hits = vectorStore.search(q, topK);
        List<Map<String, Object>> rows = hits.stream().map(h -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("score", Math.round(h.score() * 1000) / 1000.0);
            m.put("来源", h.docTitle());
            m.put("类型", h.docType());
            m.put("块序号", h.chunkIndex());
            m.put("内容", h.content());
            return m;
        }).toList();
        return Map.of("问题", q, "命中", rows.size(), "结果", rows);
    }

    /** 完整 RAG 问答 */
    @GetMapping("/ask")
    public Map<String, Object> ask(@RequestParam("q") String q) {
        RagService.RagAnswer r = ragService.ask(q);
        List<Map<String, Object>> sources = r.sources().stream().map(h -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("来源", h.docTitle());
            m.put("score", Math.round(h.score() * 1000) / 1000.0);
            return m;
        }).toList();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("问题", q);
        result.put("回答", r.answer());
        result.put("参考来源", sources);
        result.put("最高相似度", Math.round(r.topScore() * 1000) / 1000.0);
        result.put("是否兜底", r.fallback());
        return result;
    }
}
