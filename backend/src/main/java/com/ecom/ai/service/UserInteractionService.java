package com.ecom.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ecom.ai.entity.BrowseHistory;
import com.ecom.ai.entity.Product;
import com.ecom.ai.entity.UserFavorite;
import com.ecom.ai.mapper.BrowseHistoryMapper;
import com.ecom.ai.mapper.ProductMapper;
import com.ecom.ai.mapper.UserFavoriteMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 收藏与浏览足迹 */
@Service
@RequiredArgsConstructor
public class UserInteractionService {

    private final UserFavoriteMapper favoriteMapper;
    private final BrowseHistoryMapper historyMapper;
    private final ProductMapper productMapper;

    // ============ 收藏 ============

    /** 切换收藏，返回切换后的状态 */
    @Transactional
    public boolean toggleFavorite(Long userId, Long productId) {
        UserFavorite exist = favoriteMapper.selectOne(new LambdaQueryWrapper<UserFavorite>()
                .eq(UserFavorite::getUserId, userId)
                .eq(UserFavorite::getProductId, productId));
        if (exist != null) {
            favoriteMapper.deleteById(exist.getId());
            return false;
        }
        UserFavorite f = new UserFavorite();
        f.setUserId(userId);
        f.setProductId(productId);
        f.setCreatedAt(LocalDateTime.now());
        favoriteMapper.insert(f);
        return true;
    }

    public boolean isFavorite(Long userId, Long productId) {
        return favoriteMapper.selectCount(new LambdaQueryWrapper<UserFavorite>()
                .eq(UserFavorite::getUserId, userId)
                .eq(UserFavorite::getProductId, productId)) > 0;
    }

    public List<Map<String, Object>> listFavorites(Long userId) {
        List<UserFavorite> list = favoriteMapper.selectList(new LambdaQueryWrapper<UserFavorite>()
                .eq(UserFavorite::getUserId, userId)
                .orderByDesc(UserFavorite::getId)
                .last("limit 50"));
        List<Map<String, Object>> result = new ArrayList<>();
        for (UserFavorite f : list) {
            Product p = productMapper.selectById(f.getProductId());
            if (p == null) continue;
            result.add(card(p, f.getCreatedAt()));
        }
        return result;
    }

    @Transactional
    public void removeFavorite(Long userId, Long productId) {
        favoriteMapper.delete(new LambdaQueryWrapper<UserFavorite>()
                .eq(UserFavorite::getUserId, userId)
                .eq(UserFavorite::getProductId, productId));
    }

    // ============ 足迹 ============

    /** 记录浏览：同一商品只保留一条，更新浏览时间 */
    @Transactional
    public void recordView(Long userId, Long productId) {
        BrowseHistory exist = historyMapper.selectOne(new LambdaQueryWrapper<BrowseHistory>()
                .eq(BrowseHistory::getUserId, userId)
                .eq(BrowseHistory::getProductId, productId));
        if (exist != null) {
            exist.setViewedAt(LocalDateTime.now());
            historyMapper.updateById(exist);
            return;
        }
        BrowseHistory h = new BrowseHistory();
        h.setUserId(userId);
        h.setProductId(productId);
        h.setViewedAt(LocalDateTime.now());
        historyMapper.insert(h);
    }

    public List<Map<String, Object>> listHistory(Long userId) {
        List<BrowseHistory> list = historyMapper.selectList(new LambdaQueryWrapper<BrowseHistory>()
                .eq(BrowseHistory::getUserId, userId)
                .orderByDesc(BrowseHistory::getViewedAt)
                .last("limit 30"));
        List<Map<String, Object>> result = new ArrayList<>();
        for (BrowseHistory h : list) {
            Product p = productMapper.selectById(h.getProductId());
            if (p == null) continue;
            result.add(card(p, h.getViewedAt()));
        }
        return result;
    }

    @Transactional
    public void clearHistory(Long userId) {
        historyMapper.delete(new LambdaQueryWrapper<BrowseHistory>()
                .eq(BrowseHistory::getUserId, userId));
    }

    private Map<String, Object> card(Product p, LocalDateTime time) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("productId", p.getId());
        m.put("shopId", p.getShopId());
        m.put("name", p.getName());
        m.put("price", p.getPrice());
        m.put("coverUrl", p.getCoverUrl());
        m.put("sellingPoints", p.getSellingPoints());
        m.put("category", p.getCategory());
        m.put("time", time);
        return m;
    }
}
