package com.ecom.ai.controller;

import com.ecom.ai.security.RequireLogin;
import com.ecom.ai.security.UserContext;
import com.ecom.ai.service.UserInteractionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RequireLogin
@RestController
@RequestMapping("/api/user")
@RequiredArgsConstructor
public class UserInteractionController {

    private final UserInteractionService service;
    private final com.ecom.ai.mapper.ShopFollowMapper followMapper;
    private final com.ecom.ai.mapper.ShopMapper shopMapper;

    /** 我关注的店铺 */
    @GetMapping("/follows")
    public List<Map<String, Object>> follows() {
        Long uid = UserContext.require();
        List<com.ecom.ai.entity.ShopFollow> list = followMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<com.ecom.ai.entity.ShopFollow>()
                        .eq(com.ecom.ai.entity.ShopFollow::getUserId, uid)
                        .orderByDesc(com.ecom.ai.entity.ShopFollow::getId));

        List<Map<String, Object>> result = new java.util.ArrayList<>();
        for (com.ecom.ai.entity.ShopFollow f : list) {
            com.ecom.ai.entity.Shop shop = shopMapper.selectById(f.getShopId());
            if (shop == null) continue;
            long followers = followMapper.selectCount(
                    new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<com.ecom.ai.entity.ShopFollow>()
                            .eq(com.ecom.ai.entity.ShopFollow::getShopId, shop.getId()));
            Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("shopId", shop.getId());
            m.put("name", shop.getName());
            m.put("description", shop.getDescription());
            m.put("followers", followers);
            result.add(m);
        }
        return result;
    }

    @PostMapping("/favorites/{productId}")
    public Map<String, Object> toggleFavorite(@PathVariable Long productId) {
        boolean fav = service.toggleFavorite(UserContext.require(), productId);
        return Map.of("favorited", fav);
    }

    @GetMapping("/favorites/{productId}")
    public Map<String, Object> isFavorite(@PathVariable Long productId) {
        return Map.of("favorited", service.isFavorite(UserContext.require(), productId));
    }

    @GetMapping("/favorites")
    public List<Map<String, Object>> favorites() {
        return service.listFavorites(UserContext.require());
    }

    @DeleteMapping("/favorites/{productId}")
    public Map<String, Object> removeFavorite(@PathVariable Long productId) {
        service.removeFavorite(UserContext.require(), productId);
        return Map.of("success", true);
    }

    @PostMapping("/history/{productId}")
    public Map<String, Object> recordView(@PathVariable Long productId) {
        service.recordView(UserContext.require(), productId);
        return Map.of("success", true);
    }

    @GetMapping("/history")
    public List<Map<String, Object>> history() {
        return service.listHistory(UserContext.require());
    }

    @DeleteMapping("/history")
    public Map<String, Object> clearHistory() {
        service.clearHistory(UserContext.require());
        return Map.of("success", true);
    }
}
