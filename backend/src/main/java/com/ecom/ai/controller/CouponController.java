package com.ecom.ai.controller;

import com.ecom.ai.security.RequireLogin;
import com.ecom.ai.security.UserContext;
import com.ecom.ai.service.CouponService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RequireLogin
@RestController
@RequestMapping("/api/coupons")
@RequiredArgsConstructor
public class CouponController {

    private final CouponService couponService;

    /** 领券中心 */
    @GetMapping
    public List<Map<String, Object>> available() {
        return couponService.available(UserContext.require());
    }

    @PostMapping("/{templateId}/receive")
    public ResponseEntity<?> receive(@PathVariable Long templateId) {
        try {
            couponService.receive(UserContext.require(), templateId);
            return ResponseEntity.ok(Map.of("success", true));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /** 我的优惠券 */
    @GetMapping("/mine")
    public List<CouponService.CouponView> mine(
            @RequestParam(value = "status", required = false) String status) {
        return couponService.myCoupons(UserContext.require(), status);
    }

    /** 指定金额下可用的券（收银台用） */
    @GetMapping("/usable")
    public List<CouponService.CouponView> usable(@RequestParam("amount") BigDecimal amount) {
        return couponService.usable(UserContext.require(), amount);
    }
}
