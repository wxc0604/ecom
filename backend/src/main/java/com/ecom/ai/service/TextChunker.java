package com.ecom.ai.service;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 文本切块器。
 *
 * 为什么要切块？
 *   1. 模型上下文有限，整篇文档塞不进去
 *   2. 检索要"精准"，一整篇文章的向量会稀释主题，小块才能命中真正相关的那一段
 *
 * 参数经验值（中文）：
 *   maxLen  = 400 字符  —— 太大则检索不准，太小则语义不完整
 *   overlap = 60  字符  —— 相邻块重叠，防止一句话被切断丢掉语义
 */
@Component
public class TextChunker {

    public static final int DEFAULT_MAX_LEN = 400;
    public static final int DEFAULT_OVERLAP = 60;

    public List<String> chunk(String text) {
        return chunk(text, DEFAULT_MAX_LEN, DEFAULT_OVERLAP);
    }

    public List<String> chunk(String text, int maxLen, int overlap) {
        List<String> chunks = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return chunks;
        }

        // 第一步：按空行/换行拆段落，保留段落边界（语义通常以段落为界）
        String[] paragraphs = text.split("\\n+");

        StringBuilder buffer = new StringBuilder();

        for (String raw : paragraphs) {
            String para = raw.trim();
            if (para.isEmpty()) {
                continue;
            }

            // 单段就超长 → 先把这个段落硬切，再继续
            if (para.length() > maxLen) {
                flush(chunks, buffer);
                chunks.addAll(hardSplit(para, maxLen, overlap));
                continue;
            }

            // 装不下了 → 吐出去，并把上一个块的尾巴留作重叠
            if (buffer.length() > 0 && buffer.length() + para.length() > maxLen) {
                String tail = tailOf(buffer.toString(), overlap);
                flush(chunks, buffer);
                buffer.append(tail);
            }

            buffer.append(para).append("\n");
        }

        flush(chunks, buffer);
        return chunks;
    }

    private void flush(List<String> chunks, StringBuilder buffer) {
        String s = buffer.toString().trim();
        if (!s.isEmpty()) {
            chunks.add(s);
        }
        buffer.setLength(0);
    }

    private String tailOf(String s, int overlap) {
        if (overlap <= 0 || s.length() <= overlap) {
            return "";
        }
        return s.substring(s.length() - overlap);
    }

    /** 没有任何段落边界的超长文本，按固定长度 + 重叠硬切 */
    private List<String> hardSplit(String text, int maxLen, int overlap) {
        List<String> parts = new ArrayList<>();
        int step = Math.max(1, maxLen - overlap);
        for (int i = 0; i < text.length(); i += step) {
            int end = Math.min(i + maxLen, text.length());
            parts.add(text.substring(i, end));
            if (end >= text.length()) {
                break;
            }
        }
        return parts;
    }
}
