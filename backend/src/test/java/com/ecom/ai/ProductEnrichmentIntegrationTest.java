package com.ecom.ai;

import com.ecom.ai.entity.Product;
import com.ecom.ai.mapper.ProductMapper;
import com.ecom.ai.service.ProductEnrichmentService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 销量统计改成 SQL 聚合后，验证已付款订单件数仍然算得对。
 */
@SpringBootTest
@ActiveProfiles("test")
@Sql(scripts = "/data-test.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
        config = @SqlConfig(encoding = "UTF-8"))
class ProductEnrichmentIntegrationTest {

    @Autowired
    private ProductEnrichmentService enrichmentService;

    @Autowired
    private ProductMapper productMapper;

    @Test
    void soldCountComesFromPaidOrdersOnly() {
        Product product = productMapper.selectById(9001L);
        enrichmentService.enrich(List.of(product));

        assertEquals(3, product.getSoldCount());
        assertEquals(0, product.getReviewCount());
    }
}
