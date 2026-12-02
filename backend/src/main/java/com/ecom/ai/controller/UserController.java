package com.ecom.ai.controller;

import com.ecom.ai.entity.User;
import com.ecom.ai.entity.UserAddress;
import com.ecom.ai.security.RequireLogin;
import com.ecom.ai.security.UserContext;
import com.ecom.ai.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/user")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    public record SendCodeRequest(String phone) {
    }

    public record RegisterRequest(String phone, String code, String password, String nickname) {
    }

    public record LoginRequest(String phone, String password) {
    }

    // ============ 无需登录 ============

    @PostMapping("/send-code")
    public ResponseEntity<?> sendCode(@RequestBody SendCodeRequest req) {
        try {
            return ResponseEntity.ok(userService.sendCode(req.phone()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/register")
    public ResponseEntity<?> register(@RequestBody RegisterRequest req) {
        try {
            return ResponseEntity.ok(userService.register(
                    req.phone(), req.code(), req.password(), req.nickname()));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest req) {
        try {
            return ResponseEntity.ok(userService.login(req.phone(), req.password()));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    // ============ 需要登录 ============

    @RequireLogin
    @GetMapping("/profile")
    public User profile() {
        return userService.profile(UserContext.require());
    }

    public record UpdateProfileRequest(String nickname) {
    }

    @RequireLogin
    @PutMapping("/profile")
    public ResponseEntity<?> updateProfile(@RequestBody UpdateProfileRequest req) {
        try {
            return ResponseEntity.ok(userService.updateNickname(UserContext.require(), req.nickname()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @RequireLogin
    @GetMapping("/addresses")
    public List<UserAddress> addresses() {
        return userService.listAddresses(UserContext.require());
    }

    @RequireLogin
    @PostMapping("/addresses")
    public ResponseEntity<?> addAddress(@RequestBody UserAddress address) {
        try {
            return ResponseEntity.ok(userService.addAddress(UserContext.require(), address));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @RequireLogin
    @PutMapping("/addresses/{id}")
    public ResponseEntity<?> updateAddress(@PathVariable Long id, @RequestBody UserAddress address) {
        try {
            return ResponseEntity.ok(userService.updateAddress(UserContext.require(), id, address));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @RequireLogin
    @DeleteMapping("/addresses/{id}")
    public ResponseEntity<?> deleteAddress(@PathVariable Long id) {
        try {
            userService.deleteAddress(UserContext.require(), id);
            return ResponseEntity.ok(Map.of("success", true));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /** 校验 token 是否还有效，前端启动时调用 */
    @RequireLogin
    @GetMapping("/check")
    public Map<String, Object> check(@RequestParam(value = "t", required = false) String ignored) {
        return Map.of("userId", UserContext.require(), "valid", true);
    }
}
