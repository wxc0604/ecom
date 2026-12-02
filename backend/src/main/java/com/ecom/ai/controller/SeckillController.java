package com.ecom.ai.controller;

import com.ecom.ai.security.RequireLogin;
import com.ecom.ai.security.UserContext;
import com.ecom.ai.service.SeckillService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 秒杀用户端接口。
 * 活动列表/详情公开；抢购和结果查询需要登录。
 */
@RestController
@RequestMapping("/api/seckill")
@RequiredArgsConstructor
public class SeckillController {

    private final SeckillService seckillService;

    @GetMapping("/activities")
    public List<Map<String, Object>> activities() {
        return seckillService.list();
    }

    @GetMapping("/activities/{id}")
    public Map<String, Object> detail(@PathVariable Long id) {
        return seckillService.detail(id);
    }

    /** 抢购：Redis 扣库存成功后立刻返回，订单异步生成 */
    @RequireLogin
    @PostMapping("/{id}/grab")
    public ResponseEntity<?> grab(@PathVariable Long id) {
        try {
            return ResponseEntity.ok(seckillService.grab(UserContext.require(), id));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /** 前端轮询：QUEUED → SUCCESS / FAILED */
    @RequireLogin
    @GetMapping("/result/{id}")
    public Map<String, Object> result(@PathVariable Long id) {
        return seckillService.result(UserContext.require(), id);
    }
}
