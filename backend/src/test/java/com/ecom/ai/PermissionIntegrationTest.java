package com.ecom.ai;

import com.ecom.ai.security.JwtUtil;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 权限边界：
 * - 普通用户不能支付别人的订单
 * - 普通用户不能访问平台端
 * - 没有店铺的账号不能使用商户端
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Sql(scripts = "/data-test.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD, config = @SqlConfig(encoding = "UTF-8"))
class PermissionIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtUtil jwtUtil;

    private String auth(long userId) {
        return "Bearer " + jwtUtil.generate(userId);
    }

    @Test
    void userCannotPayAnotherUsersOrder() throws Exception {
        mockMvc.perform(post("/api/orders/TEST-PENDING-B/pay")
                        .header("Authorization", auth(9001L)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void normalUserCannotAccessAdminApi() throws Exception {
        mockMvc.perform(get("/api/admin/stats")
                        .header("Authorization", auth(9001L)))
                .andExpect(status().isForbidden());
    }

    @Test
    void userWithoutShopCannotUseMerchantApi() throws Exception {
        mockMvc.perform(get("/api/merchant/products")
                        .header("Authorization", auth(9001L)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void merchantCanListOwnProducts() throws Exception {
        mockMvc.perform(get("/api/merchant/products")
                        .header("Authorization", auth(9003L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(9001));
    }

    @Test
    void adminCanReadDashboardStats() throws Exception {
        mockMvc.perform(get("/api/admin/stats")
                        .header("Authorization", auth(9004L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.GMV").exists());
    }
}
