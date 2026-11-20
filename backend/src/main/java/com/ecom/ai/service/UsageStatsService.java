package com.ecom.ai.service;

import com.ecom.ai.config.AiProperties;
import dev.langchain4j.model.chat.listener.ChatModelErrorContext;
import dev.langchain4j.model.chat.listener.ChatModelListener;
import dev.langchain4j.model.chat.listener.ChatModelResponseContext;
import dev.langchain4j.model.output.TokenUsage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Token 用量与成本统计。
 *
 * 挂成 ChatModelListener 之后，每一次模型调用（同步/流式/被工具循环触发的）
 * 都会自动经过这里，业务代码完全不用改动。
 *
 * 注意：这是进程内统计，重启清零。生产环境应该落库或上报 Prometheus。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UsageStatsService implements ChatModelListener {

    private final AiProperties props;

    private final AtomicLong calls = new AtomicLong();
    private final AtomicLong inputTokens = new AtomicLong();
    private final AtomicLong outputTokens = new AtomicLong();
    private final AtomicLong errors = new AtomicLong();

    @Override
    public void onResponse(ChatModelResponseContext ctx) {
        try {
            TokenUsage usage = ctx.chatResponse().metadata().tokenUsage();
            if (usage == null) {
                return;
            }
            calls.incrementAndGet();
            inputTokens.addAndGet(nz(usage.inputTokenCount()));
            outputTokens.addAndGet(nz(usage.outputTokenCount()));
        } catch (Exception e) {
            log.debug("统计 token 用量失败: {}", e.getMessage());
        }
    }

    @Override
    public void onError(ChatModelErrorContext ctx) {
        errors.incrementAndGet();
        log.warn("模型调用异常: {}", ctx.error() == null ? "unknown" : ctx.error().getMessage());
    }

    public Map<String, Object> snapshot() {
        long in = inputTokens.get();
        long out = outputTokens.get();
        double cost = in / 1_000_000.0 * props.getCost().getInputPerMillion()
                + out / 1_000_000.0 * props.getCost().getOutputPerMillion();

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("模型调用次数", calls.get());
        m.put("失败次数", errors.get());
        m.put("输入tokens", in);
        m.put("输出tokens", out);
        m.put("总tokens", in + out);
        m.put("预估费用(元)", Math.round(cost * 10000) / 10000.0);
        return m;
    }

    private long nz(Integer v) {
        return v == null ? 0 : v;
    }
}
