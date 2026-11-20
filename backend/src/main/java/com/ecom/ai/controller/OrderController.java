package com.ecom.ai.controller;

import com.ecom.ai.service.OrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 下单接口。
 *
 * 注意：confirm 只能由「用户点击确认」触发，绝不能让 Agent 工具直接调用。
 */
@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;

    /** 查当前会话下最新的待确认订单，前端用来渲染确认卡片 */
    @GetMapping("/draft")
    public ResponseEntity<?> draft(@RequestParam("sessionId") String sessionId) {
        OrderService.OrderDraft d = orderService.findLatestDraft(sessionId);
        return d == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(d);
    }

    /** 用户点「确认下单」→ 真正扣库存、生成已付款订单 */
    @PostMapping("/confirm")
    public ResponseEntity<?> confirm(@RequestParam("orderNo") String orderNo) {
        try {
            return ResponseEntity.ok(orderService.confirm(orderNo));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /** 用户点「取消」 */
    @PostMapping("/cancel")
    public ResponseEntity<?> cancel(@RequestParam("orderNo") String orderNo) {
        try {
            orderService.cancel(orderNo);
            return ResponseEntity.ok(Map.of("status", "CANCELLED", "orderNo", orderNo));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }
}
