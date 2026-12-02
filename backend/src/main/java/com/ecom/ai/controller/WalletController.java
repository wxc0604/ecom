package com.ecom.ai.controller;

import com.ecom.ai.security.RequireLogin;
import com.ecom.ai.security.UserContext;
import com.ecom.ai.service.WalletService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.Map;

@RequireLogin
@RestController
@RequestMapping("/api/wallet")
@RequiredArgsConstructor
public class WalletController {

    private final WalletService walletService;

    public record RechargeRequest(BigDecimal amount) {
    }

    @GetMapping
    public Map<String, Object> summary() {
        return walletService.summary(UserContext.require());
    }

    @PostMapping("/recharge")
    public ResponseEntity<?> recharge(@RequestBody RechargeRequest req) {
        try {
            BigDecimal balance = walletService.recharge(UserContext.require(), req.amount());
            return ResponseEntity.ok(Map.of("success", true, "balance", balance));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }
}
