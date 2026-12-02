package com.ecom.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ecom.ai.entity.KbChunk;
import com.ecom.ai.entity.KbDocument;
import com.ecom.ai.mapper.KbChunkMapper;
import com.ecom.ai.mapper.KbDocumentMapper;
import java.util.LinkedHashSet;
import java.util.Set;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 向量库：负责「入库」和「检索」两件事。
 *
 * 阶段一版本用 MySQL 存向量 + 内存暴力算余弦。
 * 数据量小（几百块）时完全够用，且能让你看清每一步；
 * 上万块以后再换 pgvector / Elasticsearch / Milvus。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VectorStoreService {

    private final KbDocumentMapper documentMapper;
    private final KbChunkMapper chunkMapper;
    private final TextChunker chunker;
    private final EmbeddingService embeddingService;
    private final ObjectMapper objectMapper;

    /** 一条检索结果 */
    public record ChunkHit(Long docId, String docTitle, String docType,
                           int chunkIndex, String content, double score) {
    }

    // ============ 入库 ============

    /**
     * 全量重建知识库：删掉旧向量，把所有文档重新切块 + 向量化。
     * 文档改了内容或换了 embedding 模型时，必须重跑。
     */
    @Transactional
    public Map<String, Object> rebuildAll() {
        long start = System.currentTimeMillis();

        chunkMapper.delete(new QueryWrapper<>());
        List<KbDocument> docs = documentMapper.selectList(new QueryWrapper<>());

        int totalChunks = 0;
        for (KbDocument doc : docs) {
            List<String> pieces = chunker.chunk(doc.getContent());
            for (int i = 0; i < pieces.size(); i++) {
                String piece = pieces.get(i);

                KbChunk chunk = new KbChunk();
                chunk.setDocId(doc.getId());
                chunk.setChunkIndex(i);
                chunk.setContent(piece);
                chunk.setTokens(piece.length());
                chunk.setEmbedding(toJson(embeddingService.embed(piece)));
                chunkMapper.insert(chunk);
            }
            totalChunks += pieces.size();
            log.info("入库完成: [{}] 切出 {} 块", doc.getTitle(), pieces.size());
        }

        Map<String, Object> stat = new LinkedHashMap<>();
        stat.put("文档数", docs.size());
        stat.put("切块数", totalChunks);
        stat.put("耗时毫秒", System.currentTimeMillis() - start);
        return stat;
    }

    // ============ 检索 ============

    /**
     * 语义检索：问题 → 向量 → 和所有块算余弦 → 取 Top-K。
     */
    public List<ChunkHit> search(String question, int topK) {
        float[] queryVector;
        try {
            queryVector = embeddingService.embed(question);
        } catch (Exception e) {
            // embedding 服务不可用（欠费/网络/限流）时降级为关键词检索，
            // 宁可答案粗糙一点，也不要整个客服直接 500。
            log.warn("向量检索不可用，降级为关键词检索: {}", e.getMessage());
            return keywordSearch(question, topK);
        }

        List<KbChunk> allChunks = chunkMapper.selectList(new QueryWrapper<>());
        if (allChunks.isEmpty()) {
            return List.of();
        }

        // 文档标题缓存，避免每块都查一次库
        Map<Long, KbDocument> docCache = new LinkedHashMap<>();
        for (KbDocument d : documentMapper.selectList(new QueryWrapper<>())) {
            docCache.put(d.getId(), d);
        }

        List<ChunkHit> hits = new ArrayList<>();
        for (KbChunk chunk : allChunks) {
            float[] vector = fromJson(chunk.getEmbedding());
            if (vector == null) {
                continue;
            }
            double score = EmbeddingService.cosine(queryVector, vector);
            KbDocument doc = docCache.get(chunk.getDocId());
            hits.add(new ChunkHit(
                    chunk.getDocId(),
                    doc == null ? "" : doc.getTitle(),
                    doc == null ? "" : doc.getType(),
                    chunk.getChunkIndex(),
                    chunk.getContent(),
                    score
            ));
        }

        return hits.stream()
                .sorted(Comparator.comparingDouble(ChunkHit::score).reversed())
                .limit(topK)
                .toList();
    }

    // ============ 降级检索 ============

    /**
     * 关键词降级：在 kb_document 里按 2 字片段匹配。
     * 分数统一给 0.6，表示"关键词命中、可信度中等"，刚好能过 0.55 的兜底阈值。
     */
    private List<ChunkHit> keywordSearch(String question, int topK) {
        Set<String> terms = new LinkedHashSet<>();
        String q = question == null ? "" : question.trim();
        if (q.length() >= 2) {
            for (int i = 0; i < q.length() - 1; i++) {
                terms.add(q.substring(i, i + 2));
            }
        } else if (!q.isEmpty()) {
            terms.add(q);
        }

        List<ChunkHit> hits = new ArrayList<>();
        for (String term : terms) {
            List<KbDocument> docs = documentMapper.selectList(new LambdaQueryWrapper<KbDocument>()
                    .like(KbDocument::getTitle, term)
                    .or()
                    .like(KbDocument::getContent, term)
                    .last("limit 3"));
            for (KbDocument d : docs) {
                boolean exists = hits.stream().anyMatch(h -> h.docId().equals(d.getId()));
                if (!exists) {
                    hits.add(new ChunkHit(d.getId(), d.getTitle(), d.getType(), 0, d.getContent(), 0.6));
                }
            }
            if (hits.size() >= topK) {
                break;
            }
        }
        return hits;
    }

    // ============ 向量序列化 ============

    private String toJson(float[] vector) {
        try {
            return objectMapper.writeValueAsString(vector);
        } catch (Exception e) {
            throw new IllegalStateException("向量序列化失败", e);
        }
    }

    private float[] fromJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, float[].class);
        } catch (Exception e) {
            log.warn("向量反序列化失败: {}", e.getMessage());
            return null;
        }
    }
}
