package com.kinly.backend.circles;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
final class CircleMutationRateLimitFilter extends OncePerRequestFilter {
    private static final int LIMIT_PER_MINUTE = 30;
    private static final int INVITATION_LIMIT_PER_MINUTE = 20;
    private static final DefaultRedisScript<Long> SCRIPT = new DefaultRedisScript<>(
            "local n = redis.call('INCR', KEYS[1]); "
                    + "if n == 1 then redis.call('EXPIRE', KEYS[1], 60) end; return n",
            Long.class);
    private final StringRedisTemplate redis;

    CircleMutationRateLimitFilter(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String method = request.getMethod();
        return !(request.getRequestURI().startsWith("/api/v1/circles")
                || request.getRequestURI().startsWith("/api/v1/invitations"))
                || !("POST".equals(method) || "PATCH".equals(method) || "DELETE".equals(method));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        String credential = request.getHeader("Authorization");
        String keyMaterial = request.getRemoteAddr() + ":" + (credential == null ? "missing" : credential);
        String key = "circles:mutation:rate:" + digest(keyMaterial);
        try {
            Long count = redis.execute(SCRIPT, List.of(key));
            if (count == null) {
                unavailable(response);
                return;
            }
            int limit = request.getRequestURI().contains("invitation")
                    ? INVITATION_LIMIT_PER_MINUTE : LIMIT_PER_MINUTE;
            if (count > limit) {
                response.setStatus(429);
                response.setContentType("application/json");
                response.setHeader("Cache-Control", "no-store");
                response.setHeader("Retry-After", "60");
                response.getWriter().write(
                        "{\"code\":\"RATE_LIMITED\",\"message\":\"Please retry later\"}");
                return;
            }
        } catch (DataAccessException exception) {
            unavailable(response);
            return;
        }
        chain.doFilter(request, response);
    }

    private static void unavailable(HttpServletResponse response) throws IOException {
        response.setStatus(503);
        response.setContentType("application/json");
        response.setHeader("Cache-Control", "no-store");
        response.getWriter().write(
                "{\"code\":\"CIRCLES_UNAVAILABLE\",\"message\":\"Circles unavailable\"}");
    }

    private static String digest(String value) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }
}
