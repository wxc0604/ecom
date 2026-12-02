package com.ecom.ai.controller;

import com.ecom.ai.entity.Product;
import com.ecom.ai.security.UserContext;
import com.ecom.ai.service.RecommendationService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 推荐接口。都允许游客访问：
 * 未登录时「猜你喜欢」退化为热销榜，登录后基于浏览/收藏做个性化。
 */
@RestController
@RequestMapping("/api/recommendations")
@RequiredArgsConstructor
public class RecommendationController {

    private final RecommendationService recommendationService;

    @GetMapping("/home")
    public List<Product> home(@RequestParam(value = "limit", defaultValue = "8") int limit) {
        return recommendationService.home(UserContext.get(), limit);
    }

    /** 商品详情页「看了又看」 */
    @GetMapping("/similar/{productId}")
    public List<Product> similar(@PathVariable Long productId,
                                 @RequestParam(value = "limit", defaultValue = "6") int limit) {
        return recommendationService.similar(productId, limit);
    }
}
