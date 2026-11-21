package com.ecom.ai.controller;

import com.ecom.ai.entity.Review;
import com.ecom.ai.security.RequireLogin;
import com.ecom.ai.security.UserContext;
import com.ecom.ai.service.ReviewService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/reviews")
@RequiredArgsConstructor
public class ReviewController {

    private final ReviewService reviewService;

    /** 商品评价（公开） */
    @GetMapping("/product/{productId}")
    public List<Map<String, Object>> list(@PathVariable Long productId) {
        return reviewService.listByProduct(productId);
    }

    /** 评分汇总（公开） */
    @GetMapping("/product/{productId}/summary")
    public Map<String, Object> summary(@PathVariable Long productId) {
        return reviewService.summary(productId);
    }

    /** 发表评价 */
    @RequireLogin
    @PostMapping
    public ResponseEntity<?> create(@RequestBody ReviewService.CreateRequest req) {
        try {
            Review review = reviewService.create(UserContext.require(), req);
            return ResponseEntity.ok(Map.of("success", true, "id", review.getId()));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }
}
