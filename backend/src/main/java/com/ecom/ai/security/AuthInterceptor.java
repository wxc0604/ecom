package com.ecom.ai.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Map;

/**
 * 解析 Authorization: Bearer <token>，把 userId 放进 UserContext。
 * 只对标注了 @RequireLogin 的接口强制校验。
 */
@Component
@RequiredArgsConstructor
public class AuthInterceptor implements HandlerInterceptor {

    private final JwtUtil jwtUtil;
    private final ObjectMapper objectMapper;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {

        // 普通请求用 Authorization 头
        String header = request.getHeader("Authorization");
        String token = header != null && header.startsWith("Bearer ") ? header.substring(7) : null;

        // SSE（EventSource）无法设置请求头，退化为查询参数
        if (token == null) {
            token = request.getParameter("token");
        }

        if (token != null && !token.isBlank()) {
            Long userId = jwtUtil.parse(token);
            if (userId != null) {
                UserContext.set(userId);
            }
        }

        // 只对有 @RequireLogin 的接口做强制校验
        if (handler instanceof HandlerMethod method) {
            boolean needLogin = method.hasMethodAnnotation(RequireLogin.class)
                    || method.getBeanType().isAnnotationPresent(RequireLogin.class);
            if (needLogin && UserContext.get() == null) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write(objectMapper.writeValueAsString(
                        Map.of("error", "请先登录", "code", 401)));
                return false;
            }
        }
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        // 线程复用，必须清理，否则会串用户
        UserContext.clear();
    }
}
