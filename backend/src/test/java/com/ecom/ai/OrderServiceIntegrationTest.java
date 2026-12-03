package com.ecom.ai;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ecom.ai.entity.Order;
import com.ecom.ai.entity.Sku;
import com.ecom.ai.mapper.OrderMapper;
import com.ecom.ai.mapper.SkuMapper;
import com.ecom.ai.service.OrderService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 下单核心不变量：
 * 1. AI/草稿只能生成 DRAFT，不扣库存
 * 2. 人工确认才扣库存，且只能扣一次
 * 3. 库存不足时整单失败，库存和状态都不能变
 */
@SpringBootTest
@ActiveProfiles("test")
@Sql(scripts = "/data-test.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD, config = @SqlConfig(encoding = "UTF-8"))
class OrderServiceIntegrationTest {

    @Autowired
    private OrderService orderService;

    @Autowired
    private SkuMapper skuMapper;

    @Autowired
    private OrderMapper orderMapper;

    private Sku sku() {
        return skuMapper.selectById(9001L);
    }

    private Order order(String orderNo) {
        return orderMapper.selectOne(new LambdaQueryWrapper<Order>()
                .eq(Order::getOrderNo, orderNo));
    }

    @Test
    void prepareCreatesDraftWithoutDeductingStock() {
        OrderService.OrderDraft draft = orderService.prepare(
                9001L, "test-session", 9001L, 1);

        assertEquals(10, sku().getStock(), "生成草稿订单不能扣库存");
        assertEquals("DRAFT", order(draft.orderNo()).getStatus());
    }

    @Test
    void confirmDeductsStockOnceAndRejectsRepeat() {
        orderService.confirm("TEST-DRAFT-A", 9001L);

        assertEquals(8, sku().getStock());
        assertEquals("PAID", order("TEST-DRAFT-A").getStatus());

        assertThrows(IllegalStateException.class,
                () -> orderService.confirm("TEST-DRAFT-A", 9001L));
        assertEquals(8, sku().getStock(), "重复确认不能再次扣库存");
    }

    @Test
    void insufficientStockRollsBackOrderAndStock() {
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> orderService.confirm("TEST-DRAFT-LOW", 9001L));

        assertTrue(ex.getMessage().contains("库存不足"));
        assertEquals(10, sku().getStock());
        assertEquals("DRAFT", order("TEST-DRAFT-LOW").getStatus());
    }
}
