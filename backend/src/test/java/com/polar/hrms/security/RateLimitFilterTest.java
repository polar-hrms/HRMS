package com.polar.hrms.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitFilterTest {

    @Test
    void loginAllowsTenRequestsThenReturns429WithRetryAfter() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(true);
        for (int i = 0; i < 10; i++) {
            MockHttpServletResponse response = attempt(filter, "/api/v1/auth/login");
            assertThat(response.getStatus()).isEqualTo(200);
        }
        MockHttpServletResponse blocked = attempt(filter, "/api/v1/auth/login");
        assertThat(blocked.getStatus()).isEqualTo(429);
        assertThat(blocked.getHeader("Retry-After")).isNotNull();
        assertThat(blocked.getContentAsString()).contains("RATE_LIMITED");
    }

    @Test
    void forgotPasswordLimitIsFivePerWindow() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(true);
        for (int i = 0; i < 5; i++) {
            assertThat(attempt(filter, "/api/v1/auth/forgot-password").getStatus())
                    .isEqualTo(200);
        }
        assertThat(attempt(filter, "/api/v1/auth/forgot-password").getStatus())
                .isEqualTo(429);
    }

    @Test
    void registerLimitIsThreePerWindow() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(true);
        for (int i = 0; i < 3; i++) {
            assertThat(attempt(filter, "/api/v1/auth/register").getStatus())
                    .isEqualTo(200);
        }
        assertThat(attempt(filter, "/api/v1/auth/register").getStatus())
                .isEqualTo(429);
    }

    @Test
    void everyAuthPostPathHasALimitAndReturns429AfterThreshold() throws Exception {
        Map<String, Integer> limits = Map.ofEntries(
                Map.entry("/api/v1/auth/login", 10),
                Map.entry("/api/v1/auth/forgot-password", 5),
                Map.entry("/api/v1/auth/register", 3),
                Map.entry("/api/v1/auth/reset-password", 5),
                Map.entry("/api/v1/auth/verify-email", 10),
                Map.entry("/api/v1/auth/resend-verification", 2),
                Map.entry("/api/v1/auth/unlock", 10),
                Map.entry("/api/v1/auth/refresh", 60),
                Map.entry("/api/v1/auth/onboarding", 10),
                Map.entry("/api/v1/auth/change-password", 5),
                Map.entry("/api/v1/auth/logout", 30));

        for (Map.Entry<String, Integer> entry : limits.entrySet()) {
            RateLimitFilter filter = new RateLimitFilter(true);
            for (int attempt = 0; attempt < entry.getValue(); attempt++) {
                assertThat(attempt(filter, entry.getKey()).getStatus())
                        .as("allowed request %s on %s", attempt + 1, entry.getKey())
                        .isEqualTo(200);
            }
            MockHttpServletResponse blocked = attempt(filter, entry.getKey());
            assertThat(blocked.getStatus()).as("blocked request on %s", entry.getKey())
                    .isEqualTo(429);
            assertThat(blocked.getHeader("Retry-After")).isNotNull();
            assertThat(blocked.getContentAsString()).contains("RATE_LIMITED");
        }
    }

    @Test
    void disabledFilterNeverBlocks() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(false);
        for (int i = 0; i < 25; i++) {
            assertThat(attempt(filter, "/api/v1/auth/login").getStatus())
                    .isEqualTo(200);
        }
    }

    @Test
    void varyingForwardedForFromUntrustedSourceDoesNotBypassLimit() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(true, "10.0.0.1");
        for (int i = 0; i < 10; i++) {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/auth/login");
            request.setRemoteAddr("203.0.113.10");
            request.addHeader("X-Forwarded-For", "198.51.100." + i);
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(request, response, new MockFilterChain());
            assertThat(response.getStatus()).isEqualTo(200);
        }
        MockHttpServletRequest blockedRequest =
                new MockHttpServletRequest("POST", "/api/v1/auth/login");
        blockedRequest.setRemoteAddr("203.0.113.10");
        blockedRequest.addHeader("X-Forwarded-For", "198.51.100.99");
        MockHttpServletResponse blocked = new MockHttpServletResponse();
        filter.doFilter(blockedRequest, blocked, new MockFilterChain());
        assertThat(blocked.getStatus()).isEqualTo(429);
    }

    @Test
    void trustedProxyUsesRightmostUntrustedForwardedAddress() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(true, "10.0.0.1");
        for (int i = 0; i < 10; i++) {
            MockHttpServletRequest request =
                    new MockHttpServletRequest("POST", "/api/v1/auth/login");
            request.setRemoteAddr("10.0.0.1");
            // Caller prepends spoofed values; the proxy appends the real client.
            request.addHeader("X-Forwarded-For", "198.51.100." + i + ", 203.0.113.50");
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(request, response, new MockFilterChain());
            assertThat(response.getStatus()).isEqualTo(200);
        }
        MockHttpServletRequest blockedRequest =
                new MockHttpServletRequest("POST", "/api/v1/auth/login");
        blockedRequest.setRemoteAddr("10.0.0.1");
        blockedRequest.addHeader("X-Forwarded-For", "198.51.100.99, 203.0.113.50");
        MockHttpServletResponse blocked = new MockHttpServletResponse();
        filter.doFilter(blockedRequest, blocked, new MockFilterChain());
        assertThat(blocked.getStatus()).isEqualTo(429);

        // A different real client behind the same proxy has its own bucket.
        MockHttpServletRequest otherClient =
                new MockHttpServletRequest("POST", "/api/v1/auth/login");
        otherClient.setRemoteAddr("10.0.0.1");
        otherClient.addHeader("X-Forwarded-For", "203.0.113.51");
        MockHttpServletResponse allowed = new MockHttpServletResponse();
        filter.doFilter(otherClient, allowed, new MockFilterChain());
        assertThat(allowed.getStatus()).isEqualTo(200);
    }

    private MockHttpServletResponse attempt(RateLimitFilter filter, String path)
            throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
        request.setRemoteAddr("203.0.113.10");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }
}
