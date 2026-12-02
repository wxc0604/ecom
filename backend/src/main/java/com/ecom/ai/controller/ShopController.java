package com.ecom.ai.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ecom.ai.entity.Product;
import com.ecom.ai.entity.Shop;
import com.ecom.ai.entity.ShopFollow;
import com.ecom.ai.mapper.ProductMapper;
import com.ecom.ai.mapper.ShopFollowMapper;
import com.ecom.ai.mapper.ShopMapper;
import com.ecom.ai.security.RequireLogin;
import com.ecom.ai.security.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 店铺公开信息与关注 */
@RestController
@RequestMapping("/api/shops")
@RequiredArgsConstructor
public class ShopController {

    private final ShopMapper shopMapper;
    private final ShopFollowMapper followMapper;
    private final ProductMapper productMapper;

    /** 店铺列表（店铺页用） */
    @GetMapping
    public List<Map<String, Object>> list() {
        List<Shop> shops = shopMapper.selectList(new LambdaQueryWrapper<Shop>()
                .eq(Shop::getStatus, "OPEN")
                .orderByAsc(Shop::getId));

        return shops.stream().map(s -> {
            long followers = followMapper.selectCount(new LambdaQueryWrapper<ShopFollow>()
                    .eq(ShopFollow::getShopId, s.getId()));
            long products = productMapper.selectCount(new LambdaQueryWrapper<Product>()
                    .eq(Product::getShopId, s.getId())
                    .eq(Product::getStatus, 1));

            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", s.getId());
            m.put("name", s.getName());
            m.put("description", s.getDescription());
            m.put("followers", followers);
            m.put("productCount", products);
            return m;
        }).toList();
    }

    /** 店铺信息（含粉丝数、是否已关注） */
    @GetMapping("/{id}")
    public Map<String, Object> detail(@PathVariable Long id) {
        Shop shop = shopMapper.selectById(id);
        if (shop == null) {
            throw new IllegalArgumentException("店铺不存在");
        }

        long followers = followMapper.selectCount(new LambdaQueryWrapper<ShopFollow>()
                .eq(ShopFollow::getShopId, id));
        long products = productMapper.selectCount(new LambdaQueryWrapper<Product>()
                .eq(Product::getShopId, id)
                .eq(Product::getStatus, 1));

        Long uid = UserContext.get();
        boolean followed = uid != null && followMapper.selectCount(
                new LambdaQueryWrapper<ShopFollow>()
                        .eq(ShopFollow::getUserId, uid)
                        .eq(ShopFollow::getShopId, id)) > 0;

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", shop.getId());
        m.put("name", shop.getName());
        m.put("description", shop.getDescription());
        m.put("status", shop.getStatus());
        m.put("followers", followers);
        m.put("productCount", products);
        m.put("followed", followed);
        return m;
    }

    /** 关注 / 取消关注（切换） */
    @RequireLogin
    @PostMapping("/{id}/follow")
    @Transactional
    public Map<String, Object> toggleFollow(@PathVariable Long id) {
        Long uid = UserContext.require();
        if (shopMapper.selectById(id) == null) {
            throw new IllegalArgumentException("店铺不存在");
        }

        ShopFollow exist = followMapper.selectOne(new LambdaQueryWrapper<ShopFollow>()
                .eq(ShopFollow::getUserId, uid)
                .eq(ShopFollow::getShopId, id));

        if (exist != null) {
            followMapper.deleteById(exist.getId());
        } else {
            ShopFollow f = new ShopFollow();
            f.setUserId(uid);
            f.setShopId(id);
            f.setCreatedAt(LocalDateTime.now());
            followMapper.insert(f);
        }

        long followers = followMapper.selectCount(new LambdaQueryWrapper<ShopFollow>()
                .eq(ShopFollow::getShopId, id));
        return Map.of("followed", exist == null, "followers", followers);
    }

    /** 店铺在售商品 */
    @GetMapping("/{id}/products")
    public List<Product> products(@PathVariable Long id) {
        return productMapper.selectList(new LambdaQueryWrapper<Product>()
                .eq(Product::getShopId, id)
                .eq(Product::getStatus, 1)
                .orderByDesc(Product::getId)
                .last("limit 50"));
    }
}
