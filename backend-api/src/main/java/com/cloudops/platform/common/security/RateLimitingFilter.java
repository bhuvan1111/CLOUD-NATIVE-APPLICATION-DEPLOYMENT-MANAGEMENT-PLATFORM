package com.cloudops.platform.common.security;

import com.cloudops.platform.common.api.ApiResponse;
import com.cloudops.platform.config.CloudOpsProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class RateLimitingFilter extends OncePerRequestFilter {

    private final CloudOpsProperties properties;
    private final ObjectMapper objectMapper;
    private final Map<String, Deque<Long>> requestWindows = new ConcurrentHashMap<>();

    public RateLimitingFilter(CloudOpsProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String path = request.getRequestURI();
        int limit = resolveLimit(path);
        if (limit <= 0) {
            filterChain.doFilter(request, response);
            return;
        }

        String clientKey = resolveClientIp(request) + ":" + bucketName(path);
        long nowMs = Instant.now().toEpochMilli();
        long cutoffMs = nowMs - 60_000L;

        Deque<Long> timestamps = requestWindows.computeIfAbsent(clientKey, k -> new ArrayDeque<>());
        boolean allowed;
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && timestamps.peekFirst() < cutoffMs) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= limit) {
                allowed = false;
            } else {
                timestamps.addLast(nowMs);
                allowed = true;
            }
        }

        if (!allowed) {
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write(objectMapper.writeValueAsString(
                    ApiResponse.error("RATE_LIMIT_EXCEEDED", "Too many requests. Please wait before retrying.", null, null)
            ));
            return;
        }

        filterChain.doFilter(request, response);
    }

    private int resolveLimit(String path) {
        if (path.startsWith("/api/v1/auth/")) {
            return properties.security().rateLimitAuthPerMinute();
        }
        if (path.startsWith("/api/v1/webhooks/")) {
            return properties.security().rateLimitWebhookPerMinute();
        }
        return -1;
    }

    private String bucketName(String path) {
        return path.startsWith("/api/v1/auth/") ? "auth" : "webhook";
    }

    private String resolveClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
