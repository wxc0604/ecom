package com.ecom.ai.security;

/**
 * 当前登录用户上下文（线程级）。
 *
 * 由 AuthInterceptor 在请求进入时写入、结束时清除。
 * 业务代码（尤其是 AI 工具）通过它拿到"现在是谁在操作"，
 * 这样模型就没机会伪造 userId 去查别人的订单。
 */
public final class UserContext {

    private static final ThreadLocal<Long> HOLDER = new ThreadLocal<>();

    private UserContext() {
    }

    public static void set(Long userId) {
        HOLDER.set(userId);
    }

    public static Long get() {
        return HOLDER.get();
    }

    public static void clear() {
        HOLDER.remove();
    }

    /** 需要登录的场景调用；未登录直接抛异常 */
    public static Long require() {
        Long id = HOLDER.get();
        if (id == null) {
            throw new IllegalStateException("请先登录");
        }
        return id;
    }

    /** AI 工具用：未登录时给演示用户兜底，避免对话直接报错 */
    public static long currentOrDefault() {
        Long id = HOLDER.get();
        return id != null ? id : 1001L;
    }
}
