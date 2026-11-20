package com.ecom.ai.service;

import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.model.embedding.EmbeddingModel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 把文字变成向量，并提供相似度计算。
 *
 * 用的是硅基流动的 BAAI/bge-m3，1024 维，中文效果很好。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmbeddingService {

    private final EmbeddingModel embeddingModel;

    /** 单条文本 → 1024 维向量 */
    public float[] embed(String text) {
        return embeddingModel.embed(text).content().vector();
    }

    /** 批量向量化（入库时用，省往返） */
    public List<float[]> embedAll(List<String> texts) {
        List<float[]> result = new ArrayList<>(texts.size());
        for (String t : texts) {
            result.add(embed(t));
        }
        return result;
    }

    /**
     * 余弦相似度：两个向量夹角的余弦，范围 -1 ~ 1。
     *
     * 直觉：方向越一致越相似。文本向量基本都是正相关，实际取值多在 0.2 ~ 0.9。
     * 经验阈值（bge-m3）：> 0.6 算相关，> 0.5 勉强能用，< 0.4 基本无关。
     *
     * 公式：dot(a,b) / (|a| * |b|)
     */
    public static double cosine(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length) {
            throw new IllegalArgumentException("向量维度不一致: "
                    + (a == null ? "null" : a.length) + " vs " + (b == null ? "null" : b.length));
        }
        double dot = 0, normA = 0, normB = 0;
        for (int i = 0; i < a.length; i++) {
            dot += (double) a[i] * b[i];
            normA += (double) a[i] * a[i];
            normB += (double) b[i] * b[i];
        }
        if (normA == 0 || normB == 0) {
            return 0;
        }
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }

    /** 方便调试：直接算两段文字的相似度 */
    public double similarity(String textA, String textB) {
        return cosine(embed(textA), embed(textB));
    }

    /** 向量与 Embedding 对象的重载 */
    public static double cosine(float[] a, Embedding b) {
        return cosine(a, b.vector());
    }
}
