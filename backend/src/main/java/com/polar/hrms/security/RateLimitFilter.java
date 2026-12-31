package com.polar.hrms.security;

import com.polar.hrms.observability.CorrelationIdFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Small per-IP, in-memory fixed-window limiter for all authentication POST
 * endpoints (D-61, GAP-M1-06). Single-node only; a distributed limiter is a
 * post-1.0 item.
 *
 * <p>The client address is always the socket peer address
 * ({@link HttpServletRequest#getRemoteAddr()}). {@code X-Forwarded-For} is
 * read only when the socket peer is in the configured trusted-proxy list
 * (PA-03), and then the right-most untrusted entry is used so a caller cannot
 * choose its rate-limit bucket by prepending a header value.</p>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RateLimitFilter extends OncePerRequestFilter {

    private static final Map<String, Limit> LIMITS = Map.ofEntries(
            Map.entry("/api/v1/auth/login", new Limit(10, Duration.ofSeconds(60))),
            Map.entry("/api/v1/auth/mfa/challenge", new Limit(10, Duration.ofSeconds(60))),
            Map.entry("/api/v1/auth/forgot-password", new Limit(5, Duration.ofSeconds(300))),
            Map.entry("/api/v1/auth/register", new Limit(3, Duration.ofSeconds(3600))),
            Map.entry("/api/v1/auth/reset-password", new Limit(5, Duration.ofSeconds(900))),
            Map.entry("/api/v1/auth/verify-email", new Limit(10, Duration.ofSeconds(60))),
            Map.entry("/api/v1/auth/resend-verification", new Limit(2, Duration.ofSeconds(300))),
            Map.entry("/api/v1/auth/unlock", new Limit(10, Duration.ofSeconds(60))),
            Map.entry("/api/v1/auth/refresh", new Limit(60, Duration.ofSeconds(60))),
            Map.entry("/api/v1/auth/onboarding", new Limit(10, Duration.ofSeconds(60))),
            Map.entry("/api/v1/auth/change-password", new Limit(5, Duration.ofSeconds(900))),
            Map.entry("/api/v1/auth/logout", new Limit(30, Duration.ofSeconds(60))));

    private final boolean enabled;
    private final Set<String> trustedProxies;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    public RateLimitFilter(boolean enabled) {
        this(enabled, "");
    }

    @Autowired
    public RateLimitFilter(
            @Value("${app.security.rate-limit.enabled:true}") boolean enabled,
            @Value("${app.security.rate-limit.trusted-proxies:}") String trustedProxies) {
        this.enabled = enabled;
        this.trustedProxies = Arrays.stream(trustedProxies == null ? new String[0] : trustedProxies.split(","))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        if (!enabled || !"POST".equalsIgnoreCase(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }
        String path = request.getRequestURI();
        Limit limit = LIMITS.get(path);
        if (limit == null) {
            filterChain.doFilter(request, response);
            return;
        }

        String key = clientIp(request) + "|" + path;
        Window window = windows.computeIfAbsent(
                key, ignored -> new Window(Instant.now(), 0));
        long retryAfter = window.tryAcquire(limit);
        if (retryAfter > 0) {
            response.setStatus(429);
            response.setHeader("Retry-After", Long.toString(retryAfter));
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write(
                    "{\"code\":\"RATE_LIMITED\",\"message\":\"Too many requests. Retry later.\","
                            + "\"correlationId\":\"" + CorrelationIdFilter.currentRequestId() + "\"}");
            return;
        }
        filterChain.doFilter(request, response);
    }

    private String clientIp(HttpServletRequest request) {
        String remoteAddr = request.getRemoteAddr();
        if (!trustedProxies.contains(remoteAddr)) {
            return remoteAddr;
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded == null || forwarded.isBlank()) {
            return remoteAddr;
        }
        List<String> hops = Arrays.stream(forwarded.split(","))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .toList();
        for (int i = hops.size() - 1; i >= 0; i--) {
            String hop = hops.get(i);
            if (!trustedProxies.contains(hop)) {
                return hop;
            }
        }
        return hops.isEmpty() ? remoteAddr : hops.get(0);
    }

    public void reset() {
        windows.clear();
    }

    private record Limit(int limit, Duration window) {
    }

    /**
     * Synchronized fixed window. tryAcquire returns 0 when the request is
     * allowed, otherwise the number of seconds until the window resets.
     */
    private static final class Window {
        private Instant startedAt;
        private int count;

        private Window(Instant startedAt, int count) {
            this.startedAt = startedAt;
            this.count = count;
        }

        private synchronized long tryAcquire(Limit limit) {
            Instant now = Instant.now();
            if (now.isAfter(startedAt.plus(limit.window()))) {
                startedAt = now;
                count = 0;
            }
            if (count >= limit.limit()) {
                return Math.max(1, Duration.between(now, startedAt.plus(limit.window()))
                        .getSeconds());
            }
            count++;
            return 0;
        }
    }
}
