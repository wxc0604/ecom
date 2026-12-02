package com.ecom.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.ecom.ai.entity.Order;
import com.ecom.ai.entity.OrderItem;
import com.ecom.ai.entity.Product;
import com.ecom.ai.entity.SeckillActivity;
import com.ecom.ai.entity.SeckillRecord;
import com.ecom.ai.entity.Shop;
import com.ecom.ai.entity.Sku;
import com.ecom.ai.entity.User;
import com.ecom.ai.entity.UserAddress;
import com.ecom.ai.mapper.OrderItemMapper;
import com.ecom.ai.mapper.OrderMapper;
import com.ecom.ai.mapper.ProductMapper;
import com.ecom.ai.mapper.SeckillActivityMapper;
import com.ecom.ai.mapper.SeckillRecordMapper;
import com.ecom.ai.mapper.ShopMapper;
import com.ecom.ai.mapper.SkuMapper;
import com.ecom.ai.mapper.UserAddressMapper;
import com.ecom.ai.mapper.UserMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 秒杀（简化版，但链路完整）：
 *
 *   校验活动 → Redis Lua 原子扣库存 + 一人一单
 *            → 写抢购记录 QUEUED
 *            → 扔进 Redis List 队列（MQ-lite）
 *            → 定时消费者异步建订单、扣 DB 库存
 *            → 失败回补 Redis 库存并允许重试
 *
 * 为什么用 Redis：秒杀瞬间的并发远高于 MySQL 单行锁能承受的量。
 * Redis 单线程 + Lua 脚本保证「查库存 + 扣减 + 记人」三步原子执行，
 * 第 N+1 个请求直接返回售罄，不会打到数据库。
 *
 * 数据库仍然是最终事实来源：订单、库存以 MySQL 为准。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SeckillService {

    private final SeckillActivityMapper activityMapper;
    private final SeckillRecordMapper recordMapper;
    private final ProductMapper productMapper;
    private final SkuMapper skuMapper;
    private final ShopMapper shopMapper;
    private final UserMapper userMapper;
    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final UserAddressMapper addressMapper;
    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public static final String QUEUE_KEY = "seckill:queue";

    private static final String STOCK_KEY = "seckill:stock:";
    private static final String USERS_KEY = "seckill:users:";

    private static final DateTimeFormatter NO_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    /**
     * KEYS[1]=库存 key，KEYS[2]=已抢用户集合，ARGV[1]=userId
     * 返回：1 成功 / 0 售罄 / -1 重复 / -2 库存未预热
     */
    private static final DefaultRedisScript<Long> GRAB_SCRIPT = new DefaultRedisScript<>("""
            if redis.call('SISMEMBER', KEYS[2], ARGV[1]) == 1 then return -1 end
            local stock = tonumber(redis.call('GET', KEYS[1]))
            if stock == nil then return -2 end
            if stock <= 0 then return 0 end
            redis.call('DECR', KEYS[1])
            redis.call('SADD', KEYS[2], ARGV[1])
            return 1
            """, Long.class);

    public record ActivityRequest(Long productId, Long skuId, String title,
                                  BigDecimal seckillPrice, Integer totalStock,
                                  LocalDateTime startAt, LocalDateTime endAt) {
    }

    // ============ 启动预热 / 队列恢复 ============

    @EventListener(ApplicationReadyEvent.class)
    public void warmOnStartup() {
        CompletableFuture.runAsync(() -> {
            try {
                LocalDateTime now = LocalDateTime.now();
                List<SeckillActivity> activities = activityMapper.selectList(
                        new LambdaQueryWrapper<SeckillActivity>()
                                .eq(SeckillActivity::getStatus, "ACTIVE")
                                .gt(SeckillActivity::getEndAt, now));
                for (SeckillActivity a : activities) {
                    warm(a);
                }

                // 上次进程崩溃/Redis 重启导致的「已抢到但没落单」记录，重新入队
                List<SeckillRecord> queued = recordMapper.selectList(
                        new LambdaQueryWrapper<SeckillRecord>()
                                .eq(SeckillRecord::getStatus, "QUEUED"));
                for (SeckillRecord r : queued) {
                    try {
                        pushQueue(r);
                    } catch (Exception e) {
                        log.warn("秒杀记录 {} 重新入队失败: {}", r.getId(), e.getMessage());
                    }
                }
                log.info("秒杀预热完成：{} 个活动，{} 条待落单记录", activities.size(), queued.size());
            } catch (Exception e) {
                log.warn("秒杀预热失败（Redis 未启动？）：{}", e.getMessage());
            }
        });
    }

    /** 把活动库存和已抢用户写进 Redis。启动或库存 key 丢失时调用。 */
    public void warm(SeckillActivity activity) {
        try {
            List<SeckillRecord> used = recordMapper.selectList(new LambdaQueryWrapper<SeckillRecord>()
                    .eq(SeckillRecord::getActivityId, activity.getId())
                    .in(SeckillRecord::getStatus, List.of("QUEUED", "SUCCESS")));
            int remaining = Math.max(0, activity.getTotalStock() - used.size());

            String stockKey = STOCK_KEY + activity.getId();
            String usersKey = USERS_KEY + activity.getId();
            redis.opsForValue().set(stockKey, String.valueOf(remaining));

            Duration ttl = null;
            if (activity.getEndAt() != null) {
                long seconds = Duration.between(LocalDateTime.now(), activity.getEndAt().plusDays(1)).getSeconds();
                if (seconds > 0) {
                    ttl = Duration.ofSeconds(seconds);
                    redis.expire(stockKey, ttl);
                }
            }

            redis.delete(usersKey);
            if (!used.isEmpty()) {
                String[] userIds = used.stream().map(r -> String.valueOf(r.getUserId())).toArray(String[]::new);
                redis.opsForSet().add(usersKey, userIds);
                if (ttl != null) {
                    redis.expire(usersKey, ttl);
                }
            }
            log.debug("秒杀活动 {} 预热：库存 {}", activity.getId(), remaining);
        } catch (Exception e) {
            log.warn("秒杀活动 {} 预热失败: {}", activity.getId(), e.getMessage());
        }
    }

    // ============ 用户端 ============

    public List<Map<String, Object>> list() {
        LocalDateTime now = LocalDateTime.now();
        List<SeckillActivity> activities = activityMapper.selectList(
                new LambdaQueryWrapper<SeckillActivity>()
                        .eq(SeckillActivity::getStatus, "ACTIVE")
                        .gt(SeckillActivity::getEndAt, now)
                        .orderByAsc(SeckillActivity::getStartAt)
                        .last("limit 6"));
        List<Map<String, Object>> result = new ArrayList<>();
        for (SeckillActivity a : activities) {
            result.add(view(a, now));
        }
        return result;
    }

    public Map<String, Object> detail(Long activityId) {
        SeckillActivity a = activityMapper.selectById(activityId);
        if (a == null) {
            throw new IllegalArgumentException("活动不存在");
        }
        return view(a, LocalDateTime.now());
    }

    /**
     * 抢购：Redis 原子扣减成功后立即返回，订单由后台消费者异步创建。
     * 返回值 status：QUEUED / SOLD_OUT / DUPLICATE / SUCCESS
     */
    public Map<String, Object> grab(Long userId, Long activityId) {
        SeckillActivity activity = activityMapper.selectById(activityId);
        if (activity == null || !"ACTIVE".equals(activity.getStatus())) {
            throw new IllegalArgumentException("活动不存在或已下线");
        }
        LocalDateTime now = LocalDateTime.now();
        if (now.isBefore(activity.getStartAt())) {
            throw new IllegalStateException("活动还没开始");
        }
        if (now.isAfter(activity.getEndAt())) {
            throw new IllegalStateException("活动已结束");
        }

        SeckillRecord existing = findRecord(activityId, userId);
        if (existing != null) {
            if ("QUEUED".equals(existing.getStatus()) || "SUCCESS".equals(existing.getStatus())) {
                return recordResult(existing, "你已经抢到过这件商品");
            }
            // FAILED / CANCELLED：删掉旧记录，允许重新抢
            recordMapper.deleteById(existing.getId());
        }

        long code;
        try {
            code = grabInRedis(activity, userId);
            if (code == -2) {
                warm(activity);
                code = grabInRedis(activity, userId);
            }
        } catch (Exception e) {
            log.warn("Redis 秒杀扣减失败: {}", e.getMessage());
            throw new IllegalStateException("秒杀服务暂不可用，请稍后再试");
        }

        if (code == 0) {
            return Map.of("status", "SOLD_OUT", "message", "手慢了，已经抢光啦");
        }
        if (code == -1) {
            return Map.of("status", "DUPLICATE", "message", "你已参与过本场秒杀");
        }
        if (code != 1) {
            throw new IllegalStateException("秒杀失败，请重试");
        }

        SeckillRecord record = new SeckillRecord();
        record.setActivityId(activityId);
        record.setUserId(userId);
        record.setStatus("QUEUED");
        try {
            recordMapper.insert(record);
        } catch (Exception e) {
            // 唯一键冲突 = 并发重复请求
            rollbackRedis(activityId, userId);
            return Map.of("status", "DUPLICATE", "message", "你已参与过本场秒杀");
        }

        try {
            pushQueue(record);
        } catch (Exception e) {
            recordMapper.deleteById(record.getId());
            rollbackRedis(activityId, userId);
            throw new IllegalStateException("秒杀服务繁忙，请重新尝试");
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", "QUEUED");
        result.put("message", "抢到了！正在生成订单…");
        result.put("recordId", record.getId());
        return result;
    }

    /** 前端轮询抢购结果 */
    public Map<String, Object> result(Long userId, Long activityId) {
        SeckillRecord record = findRecord(activityId, userId);
        if (record == null) {
            return Map.of("status", "NOT_JOINED", "message", "还没有参与本场秒杀");
        }
        return recordResult(record, switch (record.getStatus()) {
            case "SUCCESS" -> "订单已生成";
            case "QUEUED" -> "正在生成订单…";
            case "FAILED" -> "抢购失败，名额已退回，可以重新抢";
            case "CANCELLED" -> "订单已取消，名额已退回";
            default -> record.getStatus();
        });
    }

    // ============ 异步落单（由消费者调用） ============

    /**
     * 把一条 QUEUED 记录变成真实订单：
     * 扣 SKU 库存 → 建订单 + 明细 → 记录置为 SUCCESS。整体一个事务。
     */
    @Transactional
    public String createOrderFromRecord(Long recordId) {
        SeckillRecord record = recordMapper.selectById(recordId);
        if (record == null || !"QUEUED".equals(record.getStatus())) {
            return null;
        }
        SeckillActivity activity = activityMapper.selectById(record.getActivityId());
        if (activity == null) {
            throw new IllegalStateException("活动不存在");
        }
        Sku sku = skuMapper.selectById(activity.getSkuId());
        if (sku == null) {
            throw new IllegalStateException("规格不存在");
        }
        Product product = productMapper.selectById(activity.getProductId());

        // 条件更新：DB 库存也是最终防线
        int rows = skuMapper.update(null, new UpdateWrapper<Sku>()
                .setSql("stock = stock - 1")
                .eq("id", sku.getId())
                .ge("stock", 1));
        if (rows == 0) {
            throw new IllegalStateException("库存不足");
        }

        UserAddress addr = addressMapper.selectOne(new LambdaQueryWrapper<UserAddress>()
                .eq(UserAddress::getUserId, record.getUserId())
                .orderByDesc(UserAddress::getIsDefault)
                .orderByDesc(UserAddress::getId)
                .last("limit 1"));
        User user = userMapper.selectById(record.getUserId());

        String orderNo = "SK" + LocalDateTime.now().format(NO_FMT)
                + ThreadLocalRandom.current().nextInt(1000, 10000);

        Order order = new Order();
        order.setOrderNo(orderNo);
        order.setUserId(record.getUserId());
        order.setShopId(activity.getShopId());
        order.setReceiver(addr != null ? addr.getReceiver() : (user == null ? "秒杀用户" : user.getNickname()));
        order.setReceiverPhone(addr != null ? addr.getPhone() : (user == null ? "" : user.getPhone()));
        order.setAddress(addr != null
                ? addr.getProvince() + addr.getCity() + addr.getDistrict() + addr.getDetail()
                : "待补充收货地址");
        order.setStatus("PENDING");
        order.setRemark("秒杀活动：" + activity.getTitle());
        order.setInvoiceType("NONE");
        order.setDiscountAmount(BigDecimal.ZERO);
        order.setPointsUsed(0);
        order.setPointsDiscount(BigDecimal.ZERO);
        order.setTotalAmount(activity.getSeckillPrice().setScale(2, RoundingMode.HALF_UP));
        order.setCreatedAt(LocalDateTime.now());
        orderMapper.insert(order);

        OrderItem item = new OrderItem();
        item.setOrderId(order.getId());
        item.setSkuId(sku.getId());
        item.setProductName(product == null ? "秒杀商品" : product.getName());
        item.setSpec(sku.getSpec());
        item.setQty(1);
        item.setPrice(activity.getSeckillPrice());
        orderItemMapper.insert(item);

        record.setStatus("SUCCESS");
        record.setOrderNo(orderNo);
        record.setFailReason(null);
        recordMapper.updateById(record);

        log.info("秒杀订单已生成 {} 活动={} 用户={}", orderNo, activity.getId(), record.getUserId());
        return orderNo;
    }

    /** 落单失败：标记 FAILED 并把名额退回 Redis，用户可重新抢 */
    public void handleFailure(Long recordId, String reason) {
        SeckillRecord record = recordMapper.selectById(recordId);
        if (record == null || !"QUEUED".equals(record.getStatus())) {
            return;
        }
        record.setStatus("FAILED");
        record.setFailReason(reason == null ? "系统繁忙" : reason.substring(0, Math.min(reason.length(), 200)));
        recordMapper.updateById(record);
        rollbackRedis(record.getActivityId(), record.getUserId());
        log.warn("秒杀记录 {} 落单失败，名额已退回: {}", recordId, reason);
    }

    /**
     * 订单关闭（超时/取消）后归还秒杀名额。
     * 由 OrderService.restoreAndClose 调用；非秒杀订单直接忽略。
     */
    public void restoreForOrder(String orderNo) {
        SeckillRecord record = recordMapper.selectOne(new LambdaQueryWrapper<SeckillRecord>()
                .eq(SeckillRecord::getOrderNo, orderNo));
        if (record == null || !"SUCCESS".equals(record.getStatus())) {
            return;
        }
        record.setStatus("CANCELLED");
        recordMapper.updateById(record);
        rollbackRedis(record.getActivityId(), record.getUserId());
        log.info("秒杀订单 {} 关闭，名额已归还活动 {}", orderNo, record.getActivityId());
    }

    // ============ 商户端 ============

    public List<Map<String, Object>> merchantList(Long userId) {
        Shop shop = requireShop(userId);
        LocalDateTime now = LocalDateTime.now();
        List<SeckillActivity> list = activityMapper.selectList(new LambdaQueryWrapper<SeckillActivity>()
                .eq(SeckillActivity::getShopId, shop.getId())
                .orderByDesc(SeckillActivity::getId)
                .last("limit 20"));
        List<Map<String, Object>> result = new ArrayList<>();
        for (SeckillActivity a : list) {
            result.add(view(a, now));
        }
        return result;
    }

    @Transactional
    public SeckillActivity merchantCreate(Long userId, ActivityRequest req) {
        Shop shop = requireShop(userId);
        if (req.title() == null || req.title().isBlank()) {
            throw new IllegalArgumentException("活动标题不能为空");
        }
        Product product = productMapper.selectById(req.productId());
        if (product == null || !shop.getId().equals(product.getShopId())) {
            throw new IllegalArgumentException("商品不存在或不属于你的店铺");
        }
        Sku sku = skuMapper.selectById(req.skuId());
        if (sku == null || !product.getId().equals(sku.getProductId())) {
            throw new IllegalArgumentException("规格不存在");
        }
        if (req.seckillPrice() == null || req.seckillPrice().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("秒杀价必须大于 0");
        }
        if (req.seckillPrice().compareTo(sku.getPrice()) >= 0) {
            throw new IllegalArgumentException("秒杀价必须低于原价");
        }
        if (req.totalStock() == null || req.totalStock() <= 0) {
            throw new IllegalArgumentException("活动库存必须大于 0");
        }
        if (req.totalStock() > sku.getStock()) {
            throw new IllegalArgumentException("活动库存不能超过 SKU 当前库存（" + sku.getStock() + "）");
        }
        if (req.startAt() == null || req.endAt() == null || !req.startAt().isBefore(req.endAt())) {
            throw new IllegalArgumentException("开始时间必须早于结束时间");
        }

        SeckillActivity a = new SeckillActivity();
        a.setShopId(shop.getId());
        a.setProductId(product.getId());
        a.setSkuId(sku.getId());
        a.setTitle(req.title().trim());
        a.setSeckillPrice(req.seckillPrice());
        a.setTotalStock(req.totalStock());
        a.setStartAt(req.startAt());
        a.setEndAt(req.endAt());
        a.setStatus("ACTIVE");
        a.setCreatedAt(LocalDateTime.now());
        activityMapper.insert(a);

        warm(a);
        return a;
    }

    // ============ 内部 ============

    private long grabInRedis(SeckillActivity activity, Long userId) {
        Long code = redis.execute(GRAB_SCRIPT,
                List.of(STOCK_KEY + activity.getId(), USERS_KEY + activity.getId()),
                String.valueOf(userId));
        return code == null ? -2 : code;
    }

    private void rollbackRedis(Long activityId, Long userId) {
        try {
            redis.opsForValue().increment(STOCK_KEY + activityId);
            redis.opsForSet().remove(USERS_KEY + activityId, String.valueOf(userId));
        } catch (Exception e) {
            log.warn("秒杀名额回补失败 activity={} user={}: {}", activityId, userId, e.getMessage());
        }
    }

    private void pushQueue(SeckillRecord record) {
        try {
            String message = objectMapper.writeValueAsString(Map.of(
                    "recordId", record.getId(),
                    "activityId", record.getActivityId(),
                    "userId", record.getUserId()));
            redis.opsForList().leftPush(QUEUE_KEY, message);
        } catch (Exception e) {
            throw new IllegalStateException("秒杀队列不可用", e);
        }
    }

    private SeckillRecord findRecord(Long activityId, Long userId) {
        return recordMapper.selectOne(new LambdaQueryWrapper<SeckillRecord>()
                .eq(SeckillRecord::getActivityId, activityId)
                .eq(SeckillRecord::getUserId, userId));
    }

    private Map<String, Object> recordResult(SeckillRecord record, String message) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", record.getStatus());
        m.put("orderNo", record.getOrderNo());
        m.put("message", message);
        m.put("failReason", record.getFailReason());
        m.put("recordId", record.getId());
        return m;
    }

    private Map<String, Object> view(SeckillActivity a, LocalDateTime now) {
        Product product = productMapper.selectById(a.getProductId());
        Sku sku = skuMapper.selectById(a.getSkuId());
        int remaining = remaining(a);

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", a.getId());
        m.put("title", a.getTitle());
        m.put("productId", a.getProductId());
        m.put("skuId", a.getSkuId());
        m.put("productName", product == null ? "" : product.getName());
        m.put("coverUrl", product == null ? "" : product.getCoverUrl());
        m.put("spec", sku == null ? "" : sku.getSpec());
        m.put("originalPrice", sku == null ? BigDecimal.ZERO : sku.getPrice());
        m.put("seckillPrice", a.getSeckillPrice());
        m.put("totalStock", a.getTotalStock());
        m.put("remaining", remaining);
        m.put("sold", Math.max(0, a.getTotalStock() - remaining));
        m.put("startAt", a.getStartAt());
        m.put("endAt", a.getEndAt());
        m.put("state", state(a, now, remaining));
        m.put("serverNow", now);
        return m;
    }

    private String state(SeckillActivity a, LocalDateTime now, int remaining) {
        if (!"ACTIVE".equals(a.getStatus())) {
            return "OFFLINE";
        }
        if (now.isBefore(a.getStartAt())) {
            return "UPCOMING";
        }
        if (now.isAfter(a.getEndAt())) {
            return "ENDED";
        }
        return remaining <= 0 ? "SOLD_OUT" : "ACTIVE";
    }

    private int remaining(SeckillActivity a) {
        try {
            String value = redis.opsForValue().get(STOCK_KEY + a.getId());
            if (value != null) {
                return Math.max(0, Integer.parseInt(value));
            }
            warm(a);
            value = redis.opsForValue().get(STOCK_KEY + a.getId());
            if (value != null) {
                return Math.max(0, Integer.parseInt(value));
            }
        } catch (Exception e) {
            log.debug("读取 Redis 库存失败，改用数据库估算: {}", e.getMessage());
        }
        return dbRemaining(a);
    }

    /** Redis 不可用时的兜底：总库存 - 已占用记录数 */
    private int dbRemaining(SeckillActivity a) {
        Long used = recordMapper.selectCount(new LambdaQueryWrapper<SeckillRecord>()
                .eq(SeckillRecord::getActivityId, a.getId())
                .in(SeckillRecord::getStatus, List.of("QUEUED", "SUCCESS")));
        return Math.max(0, a.getTotalStock() - used.intValue());
    }

    private Shop requireShop(Long userId) {
        Shop shop = shopMapper.selectOne(new LambdaQueryWrapper<Shop>()
                .eq(Shop::getOwnerUserId, userId));
        if (shop == null) {
            throw new IllegalStateException("请先开通店铺");
        }
        return shop;
    }
}
