package com.ecom.ai.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ecom.ai.entity.Order;
import com.ecom.ai.entity.Product;
import com.ecom.ai.entity.Shop;
import com.ecom.ai.entity.Ticket;
import com.ecom.ai.entity.User;
import com.ecom.ai.mapper.OrderMapper;
import com.ecom.ai.mapper.ProductMapper;
import com.ecom.ai.mapper.ShopMapper;
import com.ecom.ai.mapper.TicketMapper;
import com.ecom.ai.mapper.UserMapper;
import com.ecom.ai.security.RequireLogin;
import com.ecom.ai.security.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.ecom.ai.mapper.OrderItemMapper;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 平台管理端：只对 role=ADMIN 开放。
 * 负责全局视角：商户/商品监管、工单处理、平台数据。
 */
@RequireLogin
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {

    private final UserMapper userMapper;
    private final ShopMapper shopMapper;
    private final ProductMapper productMapper;
    private final OrderMapper orderMapper;
    private final TicketMapper ticketMapper;
    private final com.ecom.ai.service.AiContentService aiContentService;
    private final com.ecom.ai.service.ProductSearchService productSearchService;
    private final com.ecom.ai.service.ReviewAnalysisService reviewAnalysisService;
    private final com.ecom.ai.service.ChatQualityService chatQualityService;

    private User requireAdmin() {
        User u = userMapper.selectById(UserContext.require());
        if (u == null || !"ADMIN".equals(u.getRole())) {
            throw new IllegalStateException("无权限：仅平台管理员可访问");
        }
        return u;
    }

    private ResponseEntity<?> denied(IllegalStateException e) {
        return ResponseEntity.status(403).body(Map.of("error", e.getMessage()));
    }

    // ============ 数据看板 ============

    @GetMapping("/stats")
    public ResponseEntity<?> stats() {
        try {
            requireAdmin();
        } catch (IllegalStateException e) {
            return denied(e);
        }

        long users = userMapper.selectCount(new LambdaQueryWrapper<>());
        long shops = shopMapper.selectCount(new LambdaQueryWrapper<>());
        long products = productMapper.selectCount(new LambdaQueryWrapper<>());
        long orders = orderMapper.selectCount(new LambdaQueryWrapper<Order>()
                .ne(Order::getStatus, "DRAFT"));
        long openTickets = ticketMapper.selectCount(new LambdaQueryWrapper<Ticket>()
                .eq(Ticket::getStatus, "OPEN"));

        // GMV 用 SQL SUM，不再把所有订单加载进 JVM
        List<Map<String, Object>> gmvRows = orderMapper.selectMaps(new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<Order>()
                .select("COALESCE(SUM(total_amount), 0) AS gmv")
                .in("status", List.of("PAID", "SHIPPED", "DELIVERED")));
        BigDecimal gmv = gmvRows.isEmpty() || gmvRows.get(0).get("gmv") == null
                ? BigDecimal.ZERO
                : new BigDecimal(gmvRows.get(0).get("gmv").toString());

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("用户数", users);
        m.put("商户数", shops);
        m.put("商品数", products);
        m.put("订单数", orders);
        m.put("GMV", gmv);
        m.put("待处理工单", openTickets);
        m.put("待审核商品", productMapper.selectCount(new LambdaQueryWrapper<Product>()
                .eq(Product::getAuditStatus, "PENDING")));
        m.put("高风险差评", reviewAnalysisService.countHighRisk());
        Map<String, Object> quality = chatQualityService.stats();
        m.put("质检会话数", quality.get("count"));
        m.put("质检平均分", quality.get("avg"));
        return ResponseEntity.ok(m);
    }

    // ============ 平台总览（看板用） ============

    @GetMapping("/overview")
    public ResponseEntity<?> overview() {
        try {
            requireAdmin();
        } catch (IllegalStateException e) {
            return denied(e);
        }

        List<Order> allOrders = orderMapper.selectList(new LambdaQueryWrapper<Order>()
                .ne(Order::getStatus, "DRAFT"));
        List<Order> validOrders = allOrders.stream()
                .filter(o -> List.of("PAID", "SHIPPED", "DELIVERED", "REFUNDING").contains(o.getStatus()))
                .toList();

        // 近 7 天 GMV
        java.time.LocalDate today = java.time.LocalDate.now();
        List<Map<String, Object>> trend = new ArrayList<>();
        for (int i = 6; i >= 0; i--) {
            java.time.LocalDate d = today.minusDays(i);
            BigDecimal amount = validOrders.stream()
                    .filter(o -> o.getCreatedAt() != null
                            && o.getCreatedAt().toLocalDate().equals(d))
                    .map(Order::getTotalAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            long count = validOrders.stream()
                    .filter(o -> o.getCreatedAt() != null
                            && o.getCreatedAt().toLocalDate().equals(d))
                    .count();
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("date", d.toString().substring(5));
            m.put("amount", amount);
            m.put("orders", count);
            trend.add(m);
        }

        // 订单状态分布
        Map<String, Long> dist = new LinkedHashMap<>();
        for (String st : List.of("PENDING", "PAID", "SHIPPED", "DELIVERED", "REFUNDING", "CLOSED")) {
            dist.put(st, allOrders.stream().filter(o -> st.equals(o.getStatus())).count());
        }

        // 商户销售排行 Top5
        Map<Long, BigDecimal> amountByShop = new LinkedHashMap<>();
        for (Order o : validOrders) {
            if (o.getShopId() != null) {
                amountByShop.merge(o.getShopId(), o.getTotalAmount(), BigDecimal::add);
            }
        }
        List<Map<String, Object>> topShops = new ArrayList<>();
        amountByShop.entrySet().stream()
                .sorted((a, b) -> b.getValue().compareTo(a.getValue()))
                .limit(5)
                .forEach(e -> {
                    Shop s = shopMapper.selectById(e.getKey());
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("shopId", e.getKey());
                    m.put("name", s == null ? "未知店铺" : s.getName());
                    m.put("amount", e.getValue());
                    topShops.add(m);
                });

        // 最近注册用户
        List<Map<String, Object>> recentUsers = new ArrayList<>();
        userMapper.selectList(new LambdaQueryWrapper<User>()
                        .orderByDesc(User::getId)
                        .last("limit 5"))
                .forEach(u -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", u.getId());
                    m.put("nickname", u.getNickname());
                    m.put("phone", maskPhone(u.getPhone()));
                    m.put("role", u.getRole());
                    m.put("createdAt", u.getCreatedAt());
                    recentUsers.add(m);
                });

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("trend", trend);
        result.put("statusDistribution", dist);
        result.put("topShops", topShops);
        result.put("recentUsers", recentUsers);
        return ResponseEntity.ok(result);
    }

    private String maskPhone(String phone) {
        if (phone == null || phone.length() < 11) {
            return phone;
        }
        return phone.substring(0, 3) + "****" + phone.substring(7);
    }

    // ============ 商户管理 ============

    @GetMapping("/shops")
    public ResponseEntity<?> shops() {
        try {
            requireAdmin();
        } catch (IllegalStateException e) {
            return denied(e);
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Shop s : shopMapper.selectList(new LambdaQueryWrapper<Shop>().orderByAsc(Shop::getId))) {
            User owner = userMapper.selectById(s.getOwnerUserId());
            long productCount = productMapper.selectCount(new LambdaQueryWrapper<Product>()
                    .eq(Product::getShopId, s.getId()));
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", s.getId());
            m.put("name", s.getName());
            m.put("status", s.getStatus());
            m.put("ownerNickname", owner == null ? "" : owner.getNickname());
            m.put("ownerPhone", owner == null ? "" : owner.getPhone());
            m.put("productCount", productCount);
            result.add(m);
        }
        return ResponseEntity.ok(result);
    }

    @PostMapping("/shops/{id}/status")
    public ResponseEntity<?> setShopStatus(@PathVariable Long id, @RequestParam("status") String status) {
        try {
            requireAdmin();
        } catch (IllegalStateException e) {
            return denied(e);
        }
        if (!List.of("OPEN", "FROZEN").contains(status)) {
            return ResponseEntity.badRequest().body(Map.of("error", "状态只能是 OPEN 或 FROZEN"));
        }
        Shop shop = shopMapper.selectById(id);
        if (shop == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "店铺不存在"));
        }
        shop.setStatus(status);
        shopMapper.updateById(shop);
        return ResponseEntity.ok(Map.of("success", true));
    }

    // ============ 差评预警 ============

    @GetMapping("/review-risks")
    public ResponseEntity<?> reviewRisks(
            @RequestParam(value = "limit", defaultValue = "20") int limit) {
        try {
            requireAdmin();
        } catch (IllegalStateException e) {
            return denied(e);
        }
        return ResponseEntity.ok(reviewAnalysisService.riskReviews(limit));
    }

    /** AI 批量分析全站未处理评价（每次最多 10 条） */
    @PostMapping("/reviews/analyze-pending")
    public ResponseEntity<?> analyzePendingReviews(
            @RequestParam(value = "limit", defaultValue = "5") int limit) {
        try {
            requireAdmin();
        } catch (IllegalStateException e) {
            return denied(e);
        }
        return ResponseEntity.ok(reviewAnalysisService.analyzePending(limit));
    }

    // ============ AI 客服质检 ============

    @GetMapping("/chat-quality")
    public ResponseEntity<?> chatQuality(
            @RequestParam(value = "limit", defaultValue = "20") int limit) {
        try {
            requireAdmin();
        } catch (IllegalStateException e) {
            return denied(e);
        }
        return ResponseEntity.ok(chatQualityService.list(limit));
    }

    /** 批量质检最近的会话（每次最多 10 条） */
    @PostMapping("/chat-quality/analyze")
    public ResponseEntity<?> analyzeChatQuality(
            @RequestParam(value = "limit", defaultValue = "5") int limit) {
        try {
            requireAdmin();
        } catch (IllegalStateException e) {
            return denied(e);
        }
        return ResponseEntity.ok(chatQualityService.analyzePending(limit));
    }

    // ============ 商品监管 ============

    @GetMapping("/products")
    public ResponseEntity<?> products(@RequestParam(value = "keyword", required = false) String keyword) {
        try {
            requireAdmin();
        } catch (IllegalStateException e) {
            return denied(e);
        }
        LambdaQueryWrapper<Product> q = new LambdaQueryWrapper<Product>()
                .orderByDesc(Product::getId)
                .last("limit 100");
        if (keyword != null && !keyword.isBlank()) {
            q.like(Product::getName, keyword.trim());
        }
        return ResponseEntity.ok(productMapper.selectList(q));
    }

    @PostMapping("/products/{id}/shelf")
    public ResponseEntity<?> shelf(@PathVariable Long id, @RequestParam("on") boolean on) {
        try {
            requireAdmin();
        } catch (IllegalStateException e) {
            return denied(e);
        }
        Product p = productMapper.selectById(id);
        if (p == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "商品不存在"));
        }
        p.setStatus(on ? 1 : 0);
        productMapper.updateById(p);
        productSearchService.refreshAsync(p);
        return ResponseEntity.ok(Map.of("success", true));
    }

    /** 重建商品向量索引（商品文案批量改动、或换了 embedding 模型后执行） */
    @PostMapping("/products/embeddings/rebuild")
    public ResponseEntity<?> rebuildProductEmbeddings() {
        try {
            requireAdmin();
        } catch (IllegalStateException e) {
            return denied(e);
        }
        return ResponseEntity.ok(productSearchService.ensureIndex());
    }

    // ============ 商品审核 ============

    /** 按审核状态查商品：PENDING / APPROVED / REJECTED */
    @GetMapping("/products/audit")
    public ResponseEntity<?> auditList(@RequestParam(value = "status", defaultValue = "PENDING") String status) {
        try {
            requireAdmin();
        } catch (IllegalStateException e) {
            return denied(e);
        }
        if (!List.of("PENDING", "APPROVED", "REJECTED").contains(status)) {
            return ResponseEntity.badRequest().body(Map.of("error", "状态不合法"));
        }
        return ResponseEntity.ok(queryByAuditStatus(status));
    }

    @GetMapping("/products/pending")
    public ResponseEntity<?> pendingProducts() {
        try {
            requireAdmin();
        } catch (IllegalStateException e) {
            return denied(e);
        }
        return ResponseEntity.ok(queryByAuditStatus("PENDING"));
    }

    private List<Map<String, Object>> queryByAuditStatus(String status) {
        List<Product> list = productMapper.selectList(new LambdaQueryWrapper<Product>()
                .eq(Product::getAuditStatus, status)
                .orderByDesc(Product::getId)
                .last("limit 100"));

        List<Map<String, Object>> result = new ArrayList<>();
        for (Product p : list) {
            Shop shop = shopMapper.selectById(p.getShopId());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", p.getId());
            m.put("name", p.getName());
            m.put("category", p.getCategory());
            m.put("brand", p.getBrand());
            m.put("price", p.getPrice());
            m.put("coverUrl", p.getCoverUrl());
            m.put("description", p.getDescription());
            m.put("shopName", shop == null ? "" : shop.getName());
            m.put("auditStatus", p.getAuditStatus());
            m.put("auditRemark", p.getAuditRemark());
            m.put("status", p.getStatus());
            result.add(m);
        }
        return result;
    }

    @PostMapping("/products/{id}/audit")
    public ResponseEntity<?> audit(@PathVariable Long id,
                                   @RequestParam("pass") boolean pass,
                                   @RequestParam(value = "remark", required = false) String remark) {
        try {
            requireAdmin();
        } catch (IllegalStateException e) {
            return denied(e);
        }
        Product p = productMapper.selectById(id);
        if (p == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "商品不存在"));
        }
        p.setAuditStatus(pass ? "APPROVED" : "REJECTED");
        p.setAuditRemark(remark);
        p.setStatus(pass ? 1 : 0);
        productMapper.updateById(p);
        return ResponseEntity.ok(Map.of("success", true));
    }

    /**
     * AI 审核：给建议；auto=true 时直接按 AI 结论处理。
     */
    @PostMapping("/products/{id}/ai-audit")
    public ResponseEntity<?> aiAudit(@PathVariable Long id,
                                     @RequestParam(value = "auto", defaultValue = "false") boolean auto) {
        try {
            requireAdmin();
        } catch (IllegalStateException e) {
            return denied(e);
        }
        Product p = productMapper.selectById(id);
        if (p == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "商品不存在"));
        }

        try {
            Map<String, Object> result = aiContentService.auditProduct(
                    p.getName(), p.getCategory(), p.getBrand(), p.getPrice(),
                    p.getDescription());

            if (auto) {
                boolean pass = Boolean.TRUE.equals(result.get("pass"));
                p.setAuditStatus(pass ? "APPROVED" : "REJECTED");
                p.setStatus(pass ? 1 : 0);
                p.setAuditRemark(String.valueOf(result.get("reason")));
                productMapper.updateById(p);
                result.put("applied", true);
            }
            return ResponseEntity.ok(result);
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    // ============ 工单 ============

    @GetMapping("/tickets")
    public ResponseEntity<?> tickets(@RequestParam(value = "status", required = false) String status) {
        try {
            requireAdmin();
        } catch (IllegalStateException e) {
            return denied(e);
        }
        LambdaQueryWrapper<Ticket> q = new LambdaQueryWrapper<Ticket>()
                .orderByDesc(Ticket::getId)
                .last("limit 100");
        if (status != null && !status.isBlank()) {
            q.eq(Ticket::getStatus, status);
        }
        return ResponseEntity.ok(ticketMapper.selectList(q));
    }

    @PostMapping("/tickets/{id}/close")
    public ResponseEntity<?> closeTicket(@PathVariable Long id) {
        try {
            requireAdmin();
        } catch (IllegalStateException e) {
            return denied(e);
        }
        Ticket t = ticketMapper.selectById(id);
        if (t == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "工单不存在"));
        }
        t.setStatus("CLOSED");
        ticketMapper.updateById(t);
        return ResponseEntity.ok(Map.of("success", true));
    }
}
