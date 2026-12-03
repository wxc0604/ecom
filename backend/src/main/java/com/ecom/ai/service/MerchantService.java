package com.ecom.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.ecom.ai.entity.Order;
import com.ecom.ai.entity.OrderItem;
import com.ecom.ai.entity.OrderLogistics;
import com.ecom.ai.entity.Product;
import com.ecom.ai.entity.Shop;
import com.ecom.ai.entity.Sku;
import com.ecom.ai.mapper.OrderItemMapper;
import com.ecom.ai.mapper.OrderLogisticsMapper;
import com.ecom.ai.mapper.OrderMapper;
import com.ecom.ai.entity.Refund;
import com.ecom.ai.mapper.ProductMapper;
import com.ecom.ai.mapper.RefundMapper;
import com.ecom.ai.mapper.ShopMapper;
import com.ecom.ai.mapper.SkuMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 商户端：开店、管商品、发货、看数据。
 *
 * 所有操作都必须校验 shop.ownerUserId == 当前登录用户，
 * 商户只能碰自己的店铺和商品。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MerchantService {

    private final ShopMapper shopMapper;
    private final ProductMapper productMapper;
    private final SkuMapper skuMapper;
    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final OrderLogisticsMapper logisticsMapper;
    private final RefundMapper refundMapper;
    private final CouponService couponService;
    private final MessageService messageService;
    private final AiContentService aiContentService;
    private final ProductSearchService productSearchService;
    private final com.ecom.ai.mapper.ShopFollowMapper shopFollowMapper;
    private final com.ecom.ai.mapper.UserMapper userMapper;

    /** 粉丝列表 */
    public List<Map<String, Object>> followers(Long userId) {
        Shop shop = requireShop(userId);
        List<com.ecom.ai.entity.ShopFollow> list = shopFollowMapper.selectList(
                new LambdaQueryWrapper<com.ecom.ai.entity.ShopFollow>()
                        .eq(com.ecom.ai.entity.ShopFollow::getShopId, shop.getId())
                        .orderByDesc(com.ecom.ai.entity.ShopFollow::getId)
                        .last("limit 50"));

        List<Map<String, Object>> result = new ArrayList<>();
        for (com.ecom.ai.entity.ShopFollow f : list) {
            com.ecom.ai.entity.User u = userMapper.selectById(f.getUserId());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("nickname", u == null ? "匿名用户" : u.getNickname());
            m.put("phone", u == null || u.getPhone() == null ? ""
                    : u.getPhone().substring(0, 3) + "****" + u.getPhone().substring(7));
            m.put("createdAt", f.getCreatedAt());
            result.add(m);
        }
        return result;
    }

    public record CouponRequest(String name, String type, BigDecimal threshold,
                                BigDecimal amount, BigDecimal discount, Integer total) {
    }

    public record SkuRequest(String spec, BigDecimal price, Integer stock, String coverUrl) {
    }

    public record ProductRequest(String name, String category, String brand, String description,
                                 String sellingPoints, BigDecimal price, String coverUrl,
                                 List<SkuRequest> skus) {
    }

    // ============ 店铺 ============

    public Shop myShop(Long userId) {
        return shopMapper.selectOne(new LambdaQueryWrapper<Shop>()
                .eq(Shop::getOwnerUserId, userId));
    }

    /** 开店（一个用户只能开一个） */
    @Transactional
    public Shop openShop(Long userId, String name, String description) {
        if (myShop(userId) != null) {
            throw new IllegalStateException("你已经开过店铺了");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("店铺名称不能为空");
        }
        Shop shop = new Shop();
        shop.setOwnerUserId(userId);
        shop.setName(name.trim());
        shop.setDescription(description);
        shop.setStatus("OPEN");
        shopMapper.insert(shop);
        log.info("用户 {} 开店成功 shopId={}", userId, shop.getId());
        return shop;
    }

    /** 修改店铺信息 */
    @Transactional
    public Shop updateShop(Long userId, String name, String description) {
        Shop shop = requireShop(userId);
        if (name != null && !name.isBlank()) {
            shop.setName(name.trim());
        }
        if (description != null) {
            shop.setDescription(description);
        }
        shopMapper.updateById(shop);
        return shop;
    }

    private Shop requireShop(Long userId) {
        Shop shop = myShop(userId);
        if (shop == null) {
            throw new IllegalStateException("你还没有店铺，请先开店");
        }
        return shop;
    }

    // ============ 商品 ============

    public List<Product> products(Long userId) {
        Shop shop = requireShop(userId);
        return productMapper.selectList(new LambdaQueryWrapper<Product>()
                .eq(Product::getShopId, shop.getId())
                .orderByDesc(Product::getId));
    }

    @Transactional
    public Product createProduct(Long userId, ProductRequest req) {
        Shop shop = requireShop(userId);

        if (req.name() == null || req.name().isBlank()) {
            throw new IllegalArgumentException("商品名称不能为空");
        }
        if (req.price() == null || req.price().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("售价必须大于 0");
        }

        Product product = new Product();
        product.setShopId(shop.getId());
        product.setName(req.name().trim());
        product.setCategory(req.category() == null ? "其他" : req.category());
        product.setBrand(req.brand());
        product.setDescription(req.description());
        product.setSellingPoints(req.sellingPoints());
        product.setPrice(req.price());
        // 没传图片时，按类目给一张对应的占位图（避免所有新商品长得一模一样）
        product.setCoverUrl(req.coverUrl() == null || req.coverUrl().isBlank()
                ? defaultCover(req.category())
                : req.coverUrl());
        // 先落库为待审核，随后立即跑 AI 审核
        product.setStatus(0);
        product.setAuditStatus("PENDING");
        productMapper.insert(product);

        autoAudit(product);

        List<SkuRequest> skus = req.skus();
        if (skus == null || skus.isEmpty()) {
            skus = List.of(new SkuRequest("默认规格", req.price(), 0, null));
        }
        for (SkuRequest s : skus) {
            Sku sku = new Sku();
            sku.setProductId(product.getId());
            sku.setSpec(s.spec() == null ? "默认规格" : s.spec());
            sku.setCoverUrl(normalizeSkuCover(s.coverUrl()));
            sku.setPrice(s.price() == null ? req.price() : s.price());
            sku.setStock(s.stock() == null ? 0 : s.stock());
            sku.setStatus(1);
            skuMapper.insert(sku);
        }

        log.info("店铺 {} 新建商品 {} ({} 个规格)", shop.getId(), product.getName(), skus.size());
        productSearchService.refreshAsync(product);
        return product;
    }

    @Transactional
    public Product updateProduct(Long userId, Long productId, ProductRequest req) {
        Product product = requireOwnProduct(userId, productId);

        if (req.name() != null && !req.name().isBlank()) product.setName(req.name().trim());
        if (req.category() != null) product.setCategory(req.category());
        if (req.brand() != null) product.setBrand(req.brand());
        if (req.description() != null) product.setDescription(req.description());
        if (req.sellingPoints() != null) product.setSellingPoints(req.sellingPoints());
        if (req.price() != null && req.price().compareTo(BigDecimal.ZERO) > 0) product.setPrice(req.price());
        if (req.coverUrl() != null && !req.coverUrl().isBlank()) product.setCoverUrl(req.coverUrl());

        productMapper.updateById(product);
        productSearchService.refreshAsync(product);
        return product;
    }

    /** 上架/下架 */
    @Transactional
    public void setShelf(Long userId, Long productId, boolean onShelf) {
        Product product = requireOwnProduct(userId, productId);
        product.setStatus(onShelf ? 1 : 0);
        productMapper.updateById(product);
        productSearchService.refreshAsync(product);
    }

    public List<Sku> productSkus(Long userId, Long productId) {
        requireOwnProduct(userId, productId);
        return skuMapper.selectList(new LambdaQueryWrapper<Sku>()
                .eq(Sku::getProductId, productId)
                .orderByAsc(Sku::getId));
    }

    @Transactional
    public void updateStock(Long userId, Long skuId, int stock) {
        if (stock < 0) {
            throw new IllegalArgumentException("库存不能为负数");
        }
        requireOwnSku(userId, skuId);
        skuMapper.update(new LambdaUpdateWrapper<Sku>()
                .eq(Sku::getId, skuId)
                .set(Sku::getStock, stock));
    }

    /** 改规格价格 */
    @Transactional
    public void updateSkuPrice(Long userId, Long skuId, BigDecimal price) {
        if (price == null || price.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("价格必须大于 0");
        }
        requireOwnSku(userId, skuId);
        skuMapper.update(new LambdaUpdateWrapper<Sku>()
                .eq(Sku::getId, skuId)
                .set(Sku::getPrice, price));
    }

    @Transactional
    public void updateSkuCover(Long userId, Long skuId, String coverUrl) {
        requireOwnSku(userId, skuId);
        skuMapper.update(new LambdaUpdateWrapper<Sku>()
                .eq(Sku::getId, skuId)
                .set(Sku::getCoverUrl, normalizeSkuCover(coverUrl)));
    }

    private void requireOwnSku(Long userId, Long skuId) {
        Sku sku = skuMapper.selectById(skuId);
        if (sku == null) {
            throw new IllegalArgumentException("规格不存在");
        }
        requireOwnProduct(userId, sku.getProductId());
    }

    private String normalizeSkuCover(String coverUrl) {
        if (coverUrl == null || coverUrl.isBlank()) {
            return null;
        }
        String url = coverUrl.trim();
        if (url.length() > 500) {
            throw new IllegalArgumentException("规格图片地址不能超过 500 个字符");
        }
        try {
            URI uri = URI.create(url);
            if (url.startsWith("/") && !url.startsWith("//")) {
                return url;
            }
            if (uri.getHost() != null && ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))) {
                return url;
            }
        } catch (IllegalArgumentException ignored) {
            // Use the same error for malformed and unsupported URLs.
        }
        throw new IllegalArgumentException("规格图片请选择站内路径或填写 HTTP(S) 图片地址");
    }

    /**
     * 发布后自动 AI 审核：
     * - 通过 → 直接上架（商家无需等待人工）
     * - 不通过 → 保持待审核，转人工复核
     * - AI 服务异常 → 同样转人工，不阻塞发布
     */
    private void autoAudit(Product product) {
        try {
            Map<String, Object> result = aiContentService.auditProduct(
                    product.getName(), product.getCategory(), product.getBrand(),
                    product.getPrice(), product.getDescription());

            boolean pass = Boolean.TRUE.equals(result.get("pass"));
            String reason = String.valueOf(result.get("reason"));

            product.setAuditStatus(pass ? "APPROVED" : "PENDING");
            product.setStatus(pass ? 1 : 0);
            product.setAuditRemark(reason);
            productMapper.updateById(product);

            log.info("自动 AI 审核「{}」：{}（{}）", product.getName(),
                    pass ? "通过并上架" : "转人工复核", reason);
        } catch (Exception e) {
            log.warn("自动 AI 审核失败，转人工：{}", e.getMessage());
            product.setAuditRemark("AI 审核暂不可用，等待人工审核");
            productMapper.updateById(product);
        }
    }

    /** 类目 → 默认商品图（无 AI 图时的兜底，避免所有商品用同一张） */
    private static final java.util.Map<String, String> CATEGORY_COVERS = java.util.Map.ofEntries(
            java.util.Map.entry("数码", "https://images.unsplash.com/photo-1505740420928-5e560c06d30e?w=400&h=300&fit=crop"),
            java.util.Map.entry("家居", "https://images.unsplash.com/photo-1584100936595-c0654b55a2e2?w=400&h=300&fit=crop"),
            java.util.Map.entry("厨房", "https://images.unsplash.com/photo-1556911220-bff31c812dba?w=400&h=300&fit=crop"),
            java.util.Map.entry("鞋靴", "https://images.unsplash.com/photo-1542291026-7eec264c27ff?w=400&h=300&fit=crop"),
            java.util.Map.entry("箱包", "https://images.unsplash.com/photo-1553062407-98eeb64c6a62?w=400&h=300&fit=crop"),
            java.util.Map.entry("服饰", "https://images.unsplash.com/photo-1521572163474-6864f9cf17ab?w=400&h=300&fit=crop"),
            java.util.Map.entry("食品", "https://images.unsplash.com/photo-1447933601403-0c6688de566e?w=400&h=300&fit=crop"),
            java.util.Map.entry("美妆", "https://images.unsplash.com/photo-1556228720-195a672e8a03?w=400&h=300&fit=crop")
    );

    private String defaultCover(String category) {
        return CATEGORY_COVERS.getOrDefault(category,
                "https://images.unsplash.com/photo-1523275335684-37898b6baf30?w=400&h=300&fit=crop");
    }

    private Product requireOwnProduct(Long userId, Long productId) {
        Shop shop = requireShop(userId);
        Product product = productMapper.selectById(productId);
        if (product == null || !shop.getId().equals(product.getShopId())) {
            throw new IllegalArgumentException("商品不存在或不属于你的店铺");
        }
        return product;
    }

    // ============ 订单 ============

    public List<Map<String, Object>> orders(Long userId, String status) {
        Shop shop = requireShop(userId);

        LambdaQueryWrapper<Order> q = new LambdaQueryWrapper<Order>()
                .eq(Order::getShopId, shop.getId())
                .ne(Order::getStatus, "DRAFT")
                .orderByDesc(Order::getId)
                .last("limit 50");
        if (status != null && !status.isBlank()) {
            q.eq(Order::getStatus, status);
        }

        List<Map<String, Object>> result = new ArrayList<>();
        for (Order o : orderMapper.selectList(q)) {
            List<OrderItem> items = orderItemMapper.selectList(
                    new LambdaQueryWrapper<OrderItem>().eq(OrderItem::getOrderId, o.getId()));

            Map<String, Object> m = new LinkedHashMap<>();
            m.put("orderNo", o.getOrderNo());
            m.put("status", o.getStatus());
            m.put("totalAmount", o.getTotalAmount());
            m.put("createdAt", o.getCreatedAt());
            m.put("receiver", o.getReceiver());
            m.put("address", o.getAddress());
            m.put("items", items.stream().map(i -> Map.of(
                    "productName", i.getProductName(),
                    "spec", i.getSpec() == null ? "" : i.getSpec(),
                    "qty", i.getQty(),
                    "price", i.getPrice())).toList());
            result.add(m);
        }
        return result;
    }

    /** 商家发货 */
    @Transactional
    public void ship(Long userId, String orderNo) {
        Shop shop = requireShop(userId);

        Order order = orderMapper.selectOne(
                new LambdaQueryWrapper<Order>().eq(Order::getOrderNo, orderNo));
        if (order == null || !shop.getId().equals(order.getShopId())) {
            throw new IllegalArgumentException("订单不存在或不属于你的店铺");
        }
        if (!"PAID".equals(order.getStatus())) {
            throw new IllegalStateException("只有已付款的订单才能发货");
        }

        order.setStatus("SHIPPED");
        order.setShipAt(LocalDateTime.now());
        orderMapper.updateById(order);

        OrderLogistics l = new OrderLogistics();
        l.setOrderId(order.getId());
        l.setNode("已揽收");
        l.setDescription("商家已发货，顺丰速运已揽收");
        l.setHappenedAt(LocalDateTime.now());
        logisticsMapper.insert(l);

        messageService.send(order.getUserId(), "ORDER", "你的包裹已发出",
                "订单 " + orderNo + " 已由「" + shop.getName() + "」发出，可在「我的订单」查看物流",
                "order:" + orderNo);

        log.info("商家 {} 发货订单 {}", shop.getId(), orderNo);
    }

    // ============ 优惠券 ============

    public List<com.ecom.ai.entity.CouponTemplate> coupons(Long userId) {
        Shop shop = requireShop(userId);
        return couponService.shopCoupons(shop.getId());
    }

    @Transactional
    public com.ecom.ai.entity.CouponTemplate createCoupon(Long userId, CouponRequest req) {
        Shop shop = requireShop(userId);
        if (req.name() == null || req.name().isBlank()) {
            throw new IllegalArgumentException("券名称不能为空");
        }
        if (!"AMOUNT".equals(req.type()) && !"DISCOUNT".equals(req.type())) {
            throw new IllegalArgumentException("券类型只能是 AMOUNT 或 DISCOUNT");
        }
        return couponService.createForShop(shop.getId(), req.name(), req.type(),
                req.threshold(), req.amount(), req.discount(), req.total());
    }

    // ============ 售后 ============

    /** 本店的退款申请 */
    public List<Map<String, Object>> refunds(Long userId, String status) {
        Shop shop = requireShop(userId);

        List<Order> myOrders = orderMapper.selectList(
                new LambdaQueryWrapper<Order>().eq(Order::getShopId, shop.getId()));
        if (myOrders.isEmpty()) {
            return List.of();
        }
        List<String> orderNos = myOrders.stream().map(Order::getOrderNo).toList();

        LambdaQueryWrapper<Refund> q = new LambdaQueryWrapper<Refund>()
                .in(Refund::getOrderNo, orderNos)
                .orderByDesc(Refund::getId);
        if (status != null && !status.isBlank()) {
            q.eq(Refund::getStatus, status);
        }

        Map<String, Order> orderMap = new LinkedHashMap<>();
        myOrders.forEach(o -> orderMap.put(o.getOrderNo(), o));

        return refundMapper.selectList(q).stream().map(r -> {
            Order o = orderMap.get(r.getOrderNo());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.getId());
            m.put("orderNo", r.getOrderNo());
            m.put("reason", r.getReason());
            m.put("amount", r.getAmount());
            m.put("status", r.getStatus());
            m.put("createdAt", r.getCreatedAt());
            m.put("receiver", o == null ? "" : o.getReceiver());
            return m;
        }).toList();
    }

    /** 同意退款：退款单通过，订单关闭 */
    @Transactional
    public void approveRefund(Long userId, Long refundId) {
        Shop shop = requireShop(userId);
        Refund refund = requireOwnRefund(shop, refundId);

        if (!"PENDING".equals(refund.getStatus())) {
            throw new IllegalStateException("该退款申请已处理");
        }
        refund.setStatus("APPROVED");
        refundMapper.updateById(refund);

        Order order = orderMapper.selectOne(
                new LambdaQueryWrapper<Order>().eq(Order::getOrderNo, refund.getOrderNo()));
        if (order != null) {
            order.setStatus("CLOSED");
            orderMapper.updateById(order);
        }
        log.info("商家 {} 同意退款 {}", shop.getId(), refund.getOrderNo());
    }

    /** 驳回退款：订单恢复到申请前的状态 */
    @Transactional
    public void rejectRefund(Long userId, Long refundId, String reason) {
        Shop shop = requireShop(userId);
        Refund refund = requireOwnRefund(shop, refundId);

        if (!"PENDING".equals(refund.getStatus())) {
            throw new IllegalStateException("该退款申请已处理");
        }
        refund.setStatus("REJECTED");
        refund.setReason((refund.getReason() == null ? "" : refund.getReason())
                + "｜商家驳回：" + (reason == null ? "不符合退款条件" : reason));
        refundMapper.updateById(refund);

        Order order = orderMapper.selectOne(
                new LambdaQueryWrapper<Order>().eq(Order::getOrderNo, refund.getOrderNo()));
        if (order != null) {
            order.setStatus(order.getShipAt() != null ? "DELIVERED" : "PAID");
            orderMapper.updateById(order);
        }
    }

    private Refund requireOwnRefund(Shop shop, Long refundId) {
        Refund refund = refundMapper.selectById(refundId);
        if (refund == null) {
            throw new IllegalArgumentException("退款申请不存在");
        }
        Order order = orderMapper.selectOne(
                new LambdaQueryWrapper<Order>().eq(Order::getOrderNo, refund.getOrderNo()));
        if (order == null || !shop.getId().equals(order.getShopId())) {
            throw new IllegalArgumentException("退款申请不属于你的店铺");
        }
        return refund;
    }

    // ============ 库存预警 ============

    /** 库存低于阈值的 SKU */
    public List<Map<String, Object>> lowStock(Long userId, int threshold) {
        Shop shop = requireShop(userId);
        List<Product> products = productMapper.selectList(
                new LambdaQueryWrapper<Product>().eq(Product::getShopId, shop.getId()));
        if (products.isEmpty()) {
            return List.of();
        }
        Map<Long, Product> map = new LinkedHashMap<>();
        products.forEach(p -> map.put(p.getId(), p));

        List<Map<String, Object>> result = new ArrayList<>();
        for (Sku sku : skuMapper.selectList(new LambdaQueryWrapper<Sku>()
                .in(Sku::getProductId, products.stream().map(Product::getId).toList())
                .lt(Sku::getStock, threshold)
                .orderByAsc(Sku::getStock))) {
            Product p = map.get(sku.getProductId());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("skuId", sku.getId());
            m.put("productId", sku.getProductId());
            m.put("productName", p == null ? "" : p.getName());
            m.put("spec", sku.getSpec());
            m.put("stock", sku.getStock());
            m.put("price", sku.getPrice());
            result.add(m);
        }
        return result;
    }

    /** 热销商品 Top N（按成交金额） */
    public List<Map<String, Object>> topProducts(Long userId, int limit) {
        Shop shop = requireShop(userId);
        List<Order> orders = orderMapper.selectList(new LambdaQueryWrapper<Order>()
                .eq(Order::getShopId, shop.getId())
                .in(Order::getStatus, List.of("PAID", "SHIPPED", "DELIVERED")));
        if (orders.isEmpty()) {
            return List.of();
        }
        List<Long> orderIds = orders.stream().map(Order::getId).toList();
        List<OrderItem> items = orderItemMapper.selectList(new LambdaQueryWrapper<OrderItem>()
                .in(OrderItem::getOrderId, orderIds));

        Map<String, int[]> qtyMap = new LinkedHashMap<>();
        Map<String, BigDecimal> amountMap = new LinkedHashMap<>();
        for (OrderItem it : items) {
            String name = it.getProductName() == null ? "未知商品" : it.getProductName();
            qtyMap.computeIfAbsent(name, k -> new int[1])[0] += it.getQty();
            amountMap.merge(name, it.getPrice().multiply(BigDecimal.valueOf(it.getQty())), BigDecimal::add);
        }

        return amountMap.entrySet().stream()
                .sorted((a, b) -> b.getValue().compareTo(a.getValue()))
                .limit(limit)
                .map(e -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("name", e.getKey());
                    m.put("qty", qtyMap.get(e.getKey())[0]);
                    m.put("amount", e.getValue());
                    return m;
                })
                .toList();
    }

    // ============ 销售趋势 ============

    /** 近 N 天每日销售额与订单数 */
    public List<Map<String, Object>> salesTrend(Long userId, int days) {
        Shop shop = requireShop(userId);
        LocalDateTime from = LocalDateTime.now().minusDays(days - 1).withHour(0).withMinute(0).withSecond(0);

        List<Order> orders = orderMapper.selectList(new LambdaQueryWrapper<Order>()
                .eq(Order::getShopId, shop.getId())
                .in(Order::getStatus, List.of("PAID", "SHIPPED", "DELIVERED"))
                .ge(Order::getCreatedAt, from));

        Map<String, BigDecimal> amountByDay = new LinkedHashMap<>();
        Map<String, Integer> countByDay = new LinkedHashMap<>();
        for (int i = days - 1; i >= 0; i--) {
            String d = LocalDateTime.now().minusDays(i).toLocalDate().toString();
            amountByDay.put(d, BigDecimal.ZERO);
            countByDay.put(d, 0);
        }
        for (Order o : orders) {
            String d = o.getCreatedAt().toLocalDate().toString();
            if (amountByDay.containsKey(d)) {
                amountByDay.put(d, amountByDay.get(d).add(o.getTotalAmount()));
                countByDay.put(d, countByDay.get(d) + 1);
            }
        }

        List<Map<String, Object>> result = new ArrayList<>();
        amountByDay.forEach((d, amt) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("date", d.substring(5)); // MM-dd
            m.put("amount", amt);
            m.put("orders", countByDay.get(d));
            result.add(m);
        });
        return result;
    }

    // ============ 数据看板 ============

    public Map<String, Object> stats(Long userId) {
        Shop shop = requireShop(userId);

        List<Product> products = productMapper.selectList(
                new LambdaQueryWrapper<Product>().eq(Product::getShopId, shop.getId()));

        List<Order> orders = orderMapper.selectList(new LambdaQueryWrapper<Order>()
                .eq(Order::getShopId, shop.getId())
                .ne(Order::getStatus, "DRAFT"));

        BigDecimal sales = orders.stream()
                .filter(o -> List.of("PAID", "SHIPPED", "DELIVERED").contains(o.getStatus()))
                .map(Order::getTotalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        long pendingShip = orders.stream().filter(o -> "PAID".equals(o.getStatus())).count();

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("shopName", shop.getName());
        m.put("在售商品", products.stream().filter(p -> p.getStatus() != null && p.getStatus() == 1).count());
        m.put("全部商品", products.size());
        m.put("待审核商品", products.stream()
                .filter(p -> "PENDING".equals(p.getAuditStatus())).count());
        m.put("粉丝数", shopFollowMapper.selectCount(
                new LambdaQueryWrapper<com.ecom.ai.entity.ShopFollow>()
                        .eq(com.ecom.ai.entity.ShopFollow::getShopId, shop.getId())));
        m.put("订单总数", orders.size());
        m.put("待发货", pendingShip);
        m.put("待处理退款", refunds(userId, "PENDING").size());
        m.put("销售额", sales);
        return m;
    }
}
