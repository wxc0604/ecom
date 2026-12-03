package com.ecom.ai.task;

import com.ecom.ai.service.SeckillService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 秒杀订单消费者（MQ-lite）。
 *
 * Redis List 当队列：抢购接口只负责 LPUSH，真正的建单/扣 DB 库存在这里做。
 * 好处是接口响应快，数据库只承受最终成功的那几十/几百次写入。
 * 挂掉重启也不怕：启动时会把所有 QUEUED 记录重新入队。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@Profile("!test")
public class SeckillOrderConsumer {

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final SeckillService seckillService;

    @Scheduled(fixedDelay = 300)
    public void consume() {
        // 一次最多处理 20 条，避免单个定时任务霸占线程
        for (int i = 0; i < 20; i++) {
            String message;
            try {
                message = redis.opsForList().rightPop(SeckillService.QUEUE_KEY);
            } catch (Exception e) {
                log.debug("Redis 不可用，跳过本轮秒杀队列: {}", e.getMessage());
                return;
            }
            if (message == null) {
                return;
            }

            Long recordId = null;
            try {
                JsonNode node = objectMapper.readTree(message);
                recordId = node.path("recordId").asLong();
                String orderNo = seckillService.createOrderFromRecord(recordId);
                if (orderNo != null) {
                    log.info("秒杀订单落库成功 record={} order={}", recordId, orderNo);
                }
            } catch (Exception e) {
                log.warn("秒杀落单失败 record={}: {}", recordId, e.getMessage());
                if (recordId != null && recordId > 0) {
                    seckillService.handleFailure(recordId, e.getMessage());
                }
            }
        }
    }
}
