package com.ecom.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ecom.ai.entity.CartItem;
import com.ecom.ai.entity.Product;
import com.ecom.ai.entity.Sku;
import com.ecom.ai.mapper.CartItemMapper;
import com.ecom.ai.mapper.ProductMapper;
import com.ecom.ai.mapper.SkuMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class CartService {

    /** 给前端展示的购物车行 */
    public record CartItemView(Long id, Long skuId, Long productId, String productName,
                               String spec, BigDecimal price, Integer qty, Integer stock,
                               String coverUrl, Integer selected, BigDecimal subtotal) {
    }

    private final CartItemMapper cartMapper;
    private final SkuMapper skuMapper;
    private final ProductMapper productMapper;

    public List<CartItemView> list(Long userId) {
        List<CartItem> items = cartMapper.selectList(new LambdaQueryWrapper<CartItem>()
                .eq(CartItem::getUserId, userId)
                .orderByDesc(CartItem::getId));

        List<CartItemView> views = new ArrayList<>();
        for (CartItem item : items) {
            Sku sku = skuMapper.selectById(item.getSkuId());
            if (sku == null) {
                continue;
            }
            Product product = productMapper.selectById(sku.getProductId());
            BigDecimal subtotal = sku.getPrice().multiply(BigDecimal.valueOf(item.getQty()));
            views.add(new CartItemView(
                    item.getId(), sku.getId(), sku.getProductId(),
                    product == null ? "未知商品" : product.getName(),
                    sku.getSpec(), sku.getPrice(), item.getQty(), sku.getStock(),
                    product == null ? null : product.getCoverUrl(),
                    item.getSelected(), subtotal));
        }
        return views;
    }

    /** 加购：同规格累加数量 */
    @Transactional
    public void add(Long userId, Long skuId, int qty) {
        if (qty <= 0) {
            throw new IllegalArgumentException("数量必须大于 0");
        }
        Sku sku = skuMapper.selectById(skuId);
        if (sku == null || sku.getStatus() == null || sku.getStatus() != 1) {
            throw new IllegalArgumentException("商品规格不存在或已下架");
        }

        CartItem exist = cartMapper.selectOne(new LambdaQueryWrapper<CartItem>()
                .eq(CartItem::getUserId, userId)
                .eq(CartItem::getSkuId, skuId));

        int targetQty = (exist == null ? 0 : exist.getQty()) + qty;
        if (targetQty > sku.getStock()) {
            throw new IllegalArgumentException("库存不足，当前仅剩 " + sku.getStock() + " 件");
        }

        if (exist == null) {
            CartItem item = new CartItem();
            item.setUserId(userId);
            item.setSkuId(skuId);
            item.setQty(qty);
            item.setSelected(1);
            cartMapper.insert(item);
        } else {
            exist.setQty(targetQty);
            exist.setSelected(1);
            cartMapper.updateById(exist);
        }
    }

    @Transactional
    public void update(Long userId, Long id, Integer qty, Integer selected) {
        CartItem item = requireOwn(userId, id);
        if (qty != null) {
            if (qty <= 0) {
                throw new IllegalArgumentException("数量必须大于 0");
            }
            Sku sku = skuMapper.selectById(item.getSkuId());
            if (sku != null && qty > sku.getStock()) {
                throw new IllegalArgumentException("库存不足，当前仅剩 " + sku.getStock() + " 件");
            }
            item.setQty(qty);
        }
        if (selected != null) {
            item.setSelected(selected == 1 ? 1 : 0);
        }
        cartMapper.updateById(item);
    }

    @Transactional
    public void remove(Long userId, Long id) {
        requireOwn(userId, id);
        cartMapper.deleteById(id);
    }

    /** 下单成功后清掉已结算的行 */
    @Transactional
    public void removeBySkuIds(Long userId, List<Long> skuIds) {
        if (skuIds == null || skuIds.isEmpty()) {
            return;
        }
        cartMapper.delete(new LambdaQueryWrapper<CartItem>()
                .eq(CartItem::getUserId, userId)
                .in(CartItem::getSkuId, skuIds));
    }

    private CartItem requireOwn(Long userId, Long id) {
        CartItem item = cartMapper.selectById(id);
        if (item == null || !item.getUserId().equals(userId)) {
            throw new IllegalArgumentException("购物车条目不存在");
        }
        return item;
    }
}
