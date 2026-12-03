package com.ecom.ai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ecom.ai.entity.OrderItem;
import lombok.Data;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface OrderItemMapper extends BaseMapper<OrderItem> {

    @Data
    class SoldQty {
        private Long productId;
        private Long soldQty;
    }

    /**
     * 按商品汇总已付款订单的销量，避免把全部订单和明细加载到内存。
     */
    @Select("""
            <script>
            SELECT s.product_id AS productId, COALESCE(SUM(oi.qty), 0) AS soldQty
            FROM order_item oi
            JOIN orders o ON o.id = oi.order_id
            JOIN sku s ON s.id = oi.sku_id
            WHERE o.status IN ('PAID', 'SHIPPED', 'DELIVERED')
              AND s.product_id IN
              <foreach collection="productIds" item="id" open="(" separator="," close=")">
                #{id}
              </foreach>
            GROUP BY s.product_id
            </script>
            """)
    List<SoldQty> selectSoldQty(@Param("productIds") List<Long> productIds);
}
