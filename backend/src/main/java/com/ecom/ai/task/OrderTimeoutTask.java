package com.ecom.ai.task;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ecom.ai.entity.Order;
import com.ecom.ai.mapper.OrderMapper;
import com.ecom.ai.service.OrderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 待支付订单超时关闭。
 *
 * 真实电商里这一步很关键：下单即扣库存，如果用户不付款又不管，
 * 库存会被"僵尸订单"占着，别人买不到。
 *
 * 这里用最朴素的定时轮询（单机够用）。
 * 生产环境更常见的做法是：下单时发一条 15 分钟的延时消息（RocketMQ / RabbitMQ），
 * 到点消费，避免全表扫描。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@Profile("!test")
public class OrderTimeoutTask {

    /** 超时分钟数 */
    private static final int TIMEOUT_MINUTES = 15;

    private final OrderMapper orderMapper;
    private final OrderService orderService;

    @Scheduled(fixedDelay = 60_000, initialDelay = 30_000)
    public void closeExpiredOrders() {
        LocalDateTime deadline = LocalDateTime.now().minusMinutes(TIMEOUT_MINUTES);

        List<Order> expired = orderMapper.selectList(new LambdaQueryWrapper<Order>()
                .eq(Order::getStatus, "PENDING")
                .lt(Order::getCreatedAt, deadline)
                .last("limit 50"));

        if (expired.isEmpty()) {
            return;
        }

        log.info("发现 {} 笔超时未支付订单，开始关闭", expired.size());
        for (Order order : expired) {
            try {
                orderService.closeExpired(order.getId());
            } catch (Exception e) {
                log.warn("关闭超时订单 {} 失败: {}", order.getOrderNo(), e.getMessage());
            }
        }
    }
}
