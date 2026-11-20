package com.ecom.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.ecom.ai.entity.Order;
import com.ecom.ai.entity.OrderItem;
import com.ecom.ai.entity.Product;
import com.ecom.ai.entity.Sku;
import com.ecom.ai.mapper.OrderItemMapper;
import com.ecom.ai.mapper.OrderMapper;
import com.ecom.ai.mapper.ProductMapper;
import com.ecom.ai.mapper.SkuMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 下单闭环。
 *
 * 关键设计：AI 只能生成 DRAFT 订单，必须用户在前端确认后才扣库存。
 * 绝不允许模型自己把订单落成 PAID。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {

    private static final DateTimeFormatter NO_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final Long DEMO_USER_ID = 1001L;

    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final SkuMapper skuMapper;
    private final ProductMapper productMapper;

    /** 待确认订单信息，给前端渲染卡片用 */
    public record OrderDraft(String orderNo, Long skuId, String productName, String spec,
                             int qty, BigDecimal unitPrice, BigDecimal totalAmount) {
    }

    /**
     * 生成待确认订单（DRAFT），只校验库存，不扣减。
     */
    @Transactional
    public OrderDraft prepare(String sessionId, Long skuId, int qty) {
        if (qty <= 0) {
            throw new IllegalArgumentException("购买数量必须大于 0");
        }

        Sku sku = skuMapper.selectById(skuId);
        if (sku == null || sku.getStatus() == null || sku.getStatus() != 1) {
            throw new IllegalArgumentException("该规格不存在或已下架");
        }
        if (sku.getStock() < qty) {
            throw new IllegalArgumentException("库存不足，当前仅剩 " + sku.getStock() + " 件");
        }

        String productName = findProductName(sku.getProductId());
        BigDecimal total = sku.getPrice().multiply(BigDecimal.valueOf(qty));
        String orderNo = "SO" + LocalDateTime.now().format(NO_FMT)
                + ThreadLocalRandom.current().nextInt(100, 1000);

        Order order = new Order();
        order.setOrderNo(orderNo);
        order.setUserId(DEMO_USER_ID);
        order.setSessionId(sessionId);
        order.setStatus("DRAFT");
        order.setTotalAmount(total);
        order.setCreatedAt(LocalDateTime.now());
        orderMapper.insert(order);

        OrderItem item = new OrderItem();
        item.setOrderId(order.getId());
        item.setSkuId(skuId);
        item.setProductName(productName);
        item.setSpec(sku.getSpec());
        item.setQty(qty);
        item.setPrice(sku.getPrice());
        orderItemMapper.insert(item);

        log.info("生成待确认订单 {} sku={} qty={}", orderNo, skuId, qty);
        return new OrderDraft(orderNo, skuId, productName, sku.getSpec(), qty, sku.getPrice(), total);
    }

    /**
     * 用户确认下单：条件扣库存 + 状态流转，全在一个事务里。
     */
    @Transactional
    public OrderDraft confirm(String orderNo) {
        Order order = orderMapper.selectOne(
                new LambdaQueryWrapper<Order>().eq(Order::getOrderNo, orderNo));
        if (order == null) {
            throw new IllegalArgumentException("订单不存在：" + orderNo);
        }
        if (!"DRAFT".equals(order.getStatus())) {
            throw new IllegalStateException("订单状态是 " + order.getStatus() + "，不能重复确认");
        }

        OrderItem item = orderItemMapper.selectOne(
                new LambdaQueryWrapper<OrderItem>().eq(OrderItem::getOrderId, order.getId()));
        if (item == null) {
            throw new IllegalStateException("订单明细缺失，无法确认");
        }

        // 条件更新：stock >= qty 才扣，天然防超卖。不能用"先查再改"。
        int rows = skuMapper.update(null, new UpdateWrapper<Sku>()
                .setSql("stock = stock - " + item.getQty())
                .eq("id", item.getSkuId())
                .ge("stock", item.getQty()));

        if (rows == 0) {
            throw new IllegalStateException("库存不足，下单失败");
        }

        Order update = new Order();
        update.setId(order.getId());
        update.setStatus("PAID");
        orderMapper.updateById(update);

        log.info("订单已确认 {} 扣减 sku={} ×{}", orderNo, item.getSkuId(), item.getQty());
        return new OrderDraft(orderNo, item.getSkuId(), item.getProductName(), item.getSpec(),
                item.getQty(), item.getPrice(), order.getTotalAmount());
    }

    /** 取消待确认订单 */
    @Transactional
    public void cancel(String orderNo) {
        Order order = orderMapper.selectOne(
                new LambdaQueryWrapper<Order>().eq(Order::getOrderNo, orderNo));
        if (order == null) {
            throw new IllegalArgumentException("订单不存在：" + orderNo);
        }
        if (!"DRAFT".equals(order.getStatus())) {
            throw new IllegalStateException("只能取消待确认订单");
        }
        Order update = new Order();
        update.setId(order.getId());
        update.setStatus("CLOSED");
        orderMapper.updateById(update);
    }

    /** 查某个会话下最新的待确认订单，供前端渲染卡片 */
    public OrderDraft findLatestDraft(String sessionId) {
        Order order = orderMapper.selectOne(new LambdaQueryWrapper<Order>()
                .eq(Order::getSessionId, sessionId)
                .eq(Order::getStatus, "DRAFT")
                .orderByDesc(Order::getId)
                .last("limit 1"));
        if (order == null) {
            return null;
        }
        OrderItem item = orderItemMapper.selectOne(
                new LambdaQueryWrapper<OrderItem>().eq(OrderItem::getOrderId, order.getId()));
        if (item == null) {
            return null;
        }
        return new OrderDraft(order.getOrderNo(), item.getSkuId(), item.getProductName(),
                item.getSpec(), item.getQty(), item.getPrice(), order.getTotalAmount());
    }

    private String findProductName(Long productId) {
        Product p = productMapper.selectById(productId);
        return p == null ? "未知商品" : p.getName();
    }
}
