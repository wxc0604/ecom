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

        List<User> users = userMapper.selectList(new LambdaQueryWrapper<>());
        List<Shop> shops = shopMapper.selectList(new LambdaQueryWrapper<>());
        List<Product> products = productMapper.selectList(new LambdaQueryWrapper<>());
        List<Order> orders = orderMapper.selectList(new LambdaQueryWrapper<Order>()
                .ne(Order::getStatus, "DRAFT"));
        long openTickets = ticketMapper.selectCount(new LambdaQueryWrapper<Ticket>()
                .eq(Ticket::getStatus, "OPEN"));

        BigDecimal gmv = orders.stream()
                .filter(o -> List.of("PAID", "SHIPPED", "DELIVERED").contains(o.getStatus()))
                .map(Order::getTotalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("用户数", users.size());
        m.put("商户数", shops.size());
        m.put("商品数", products.size());
        m.put("订单数", orders.size());
        m.put("GMV", gmv);
        m.put("待处理工单", openTickets);
        return ResponseEntity.ok(m);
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
        return ResponseEntity.ok(Map.of("success", true));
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
