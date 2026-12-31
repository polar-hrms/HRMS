package com.polar.hrms.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

class SecurityHeadersIT {

    @Test
    void prodProfileSendsStrictHeaders() throws Exception {
        SecurityHeadersFilter filter = new SecurityHeadersFilter(true);
        MockHttpServletResponse response = invoke(filter);

        assertThat(response.getHeader("Strict-Transport-Security"))
                .isEqualTo("max-age=31536000; includeSubDomains");
        assertThat(response.getHeader("Content-Security-Policy"))
                .contains("default-src 'self'")
                .contains("script-src 'self' https://checkout.razorpay.com")
                .contains("frame-src https://api.razorpay.com https://checkout.razorpay.com")
                .contains("connect-src 'self' https://api.razorpay.com https://lumberjack.razorpay.com")
                .contains("img-src 'self' data: blob: https://*.razorpay.com")
                .contains("frame-ancestors 'none'")
                .contains("object-src 'none'");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader("X-Frame-Options")).isEqualTo("DENY");
        assertThat(response.getHeader("Referrer-Policy"))
                .isEqualTo("strict-origin-when-cross-origin");
        assertThat(response.getHeader("Permissions-Policy"))
                .isEqualTo("geolocation=(), microphone=(), camera=()");
    }

    @Test
    void prodProfileEnvironmentActivatesHstsAndCsp() throws Exception {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");

        MockHttpServletResponse response = invoke(new SecurityHeadersFilter(environment));

        assertThat(response.getHeader("Strict-Transport-Security")).isNotNull();
        assertThat(response.getHeader("Content-Security-Policy"))
                .contains("frame-ancestors 'none'");
    }

    @Test
    void devProfileEnvironmentLeavesHstsOff() throws Exception {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("dev");

        MockHttpServletResponse response = invoke(new SecurityHeadersFilter(environment));

        assertThat(response.getHeader("Strict-Transport-Security")).isNull();
        assertThat(response.getHeader("Content-Security-Policy")).isNull();
        assertThat(response.getHeader("X-Frame-Options")).isEqualTo("DENY");
    }

    @Test
    void devProfileRelaxesTransportAndCspOnly() throws Exception {
        SecurityHeadersFilter filter = new SecurityHeadersFilter(false);
        MockHttpServletResponse response = invoke(filter);

        assertThat(response.getHeader("Strict-Transport-Security")).isNull();
        assertThat(response.getHeader("Content-Security-Policy")).isNull();
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader("X-Frame-Options")).isEqualTo("DENY");
    }

    private MockHttpServletResponse invoke(SecurityHeadersFilter filter) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/health");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }
}
