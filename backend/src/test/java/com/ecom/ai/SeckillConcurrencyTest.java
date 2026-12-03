package com.ecom.ai;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ecom.ai.entity.SeckillActivity;
import com.ecom.ai.entity.SeckillRecord;
import com.ecom.ai.mapper.SeckillActivityMapper;
import com.ecom.ai.mapper.SeckillRecordMapper;
import com.ecom.ai.service.SeckillService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 秒杀防超卖：20 个不同用户并发抢 5 个库存，只能成功 5 个。
 *
 * 需要真实 Redis，默认跳过；CI 里通过 RUN_REDIS_TESTS=true 开启：
 *   RUN_REDIS_TESTS=true mvn test
 */
@SpringBootTest
@ActiveProfiles("test")
@Sql(scripts = "/data-test.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD, config = @SqlConfig(encoding = "UTF-8"))
@EnabledIfEnvironmentVariable(named = "RUN_REDIS_TESTS", matches = "true")
class SeckillConcurrencyTest {

    private static final long ACTIVITY_ID = 9001L;
    private static final String STOCK_KEY = "seckill:stock:" + ACTIVITY_ID;
    private static final String USERS_KEY = "seckill:users:" + ACTIVITY_ID;

    @Autowired
    private SeckillService seckillService;

    @Autowired
    private SeckillActivityMapper activityMapper;

    @Autowired
    private SeckillRecordMapper recordMapper;

    @Autowired
    private StringRedisTemplate redis;

    @BeforeEach
    void warmUp() {
        redis.delete(List.of(STOCK_KEY, USERS_KEY, SeckillService.QUEUE_KEY));
        SeckillActivity activity = activityMapper.selectById(ACTIVITY_ID);
        seckillService.warm(activity);
    }

    @AfterEach
    void cleanRedis() {
        redis.delete(List.of(STOCK_KEY, USERS_KEY, SeckillService.QUEUE_KEY));
    }

    @Test
    void onlyFiveOfTwentyConcurrentUsersSucceed() throws Exception {
        int users = 20;
        ExecutorService pool = Executors.newFixedThreadPool(10);
        List<Future<Map<String, Object>>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < users; i++) {
                long userId = 9101L + i;
                futures.add(pool.submit(() -> seckillService.grab(userId, ACTIVITY_ID)));
            }

            int queued = 0;
            int soldOut = 0;
            for (Future<Map<String, Object>> future : futures) {
                String status = String.valueOf(future.get(30, TimeUnit.SECONDS).get("status"));
                if ("QUEUED".equals(status)) {
                    queued++;
                } else if ("SOLD_OUT".equals(status)) {
                    soldOut++;
                }
            }

            assertEquals(5, queued, "只能有 5 个人抢到");
            assertEquals(15, soldOut, "其余都应该是售罄");
        } finally {
            pool.shutdownNow();
        }

        assertEquals("0", redis.opsForValue().get(STOCK_KEY));
        assertEquals(5L, recordMapper.selectCount(new LambdaQueryWrapper<SeckillRecord>()
                .eq(SeckillRecord::getActivityId, ACTIVITY_ID)).longValue());
    }
}
