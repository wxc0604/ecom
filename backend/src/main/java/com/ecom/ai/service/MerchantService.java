package com.ecom.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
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

    public record CouponRequest(String name, String type, BigDecimal threshold,
                                BigDecimal amount, BigDecimal discount, Integer total) {
    }

    public record SkuRequest(String spec, BigDecimal price, Integer stock) {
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
        product.setCoverUrl(req.coverUrl() == null || req.coverUrl().isBlank()
                ? "https://images.unsplash.com/photo-1523275335684-37898b6baf30?w=400&h=300&fit=crop"
                : req.coverUrl());
        product.setStatus(1);
        productMapper.insert(product);

        List<SkuRequest> skus = req.skus();
        if (skus == null || skus.isEmpty()) {
            skus = List.of(new SkuRequest("默认规格", req.price(), 0));
        }
        for (SkuRequest s : skus) {
            Sku sku = new Sku();
            sku.setProductId(product.getId());
            sku.setSpec(s.spec() == null ? "默认规格" : s.spec());
            sku.setPrice(s.price() == null ? req.price() : s.price());
            sku.setStock(s.stock() == null ? 0 : s.stock());
            sku.setStatus(1);
            skuMapper.insert(sku);
        }

        log.info("店铺 {} 新建商品 {} ({} 个规格)", shop.getId(), product.getName(), skus.size());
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
        return product;
    }

    /** 上架/下架 */
    @Transactional
    public void setShelf(Long userId, Long productId, boolean onShelf) {
        Product product = requireOwnProduct(userId, productId);
        product.setStatus(onShelf ? 1 : 0);
        productMapper.updateById(product);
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
        Sku sku = skuMapper.selectById(skuId);
        if (sku == null) {
            throw new IllegalArgumentException("规格不存在");
        }
        requireOwnProduct(userId, sku.getProductId());
        sku.setStock(stock);
        skuMapper.updateById(sku);
    }

    /** 改规格价格 */
    @Transactional
    public void updateSkuPrice(Long userId, Long skuId, BigDecimal price) {
        if (price == null || price.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("价格必须大于 0");
        }
        Sku sku = skuMapper.selectById(skuId);
        if (sku == null) {
            throw new IllegalArgumentException("规格不存在");
        }
        requireOwnProduct(userId, sku.getProductId());
        sku.setPrice(price);
        skuMapper.updateById(sku);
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
        m.put("订单总数", orders.size());
        m.put("待发货", pendingShip);
        m.put("待处理退款", refunds(userId, "PENDING").size());
        m.put("销售额", sales);
        return m;
    }
}
