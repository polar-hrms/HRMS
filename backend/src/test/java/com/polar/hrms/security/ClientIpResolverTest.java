package com.polar.hrms.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Re-verification of GAP-M5-01: X-Forwarded-For is honoured only when the
 * socket peer is a configured trusted proxy, and the right-most untrusted hop
 * is used. IPv6 forms of the same trusted proxy must match.
 */
class ClientIpResolverTest {

    @Test
    void ignoresForwardedHeaderFromUntrustedPeer() {
        ClientIpResolver resolver = new ClientIpResolver("10.0.0.1,::1");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("203.0.113.7");
        request.addHeader("X-Forwarded-For", "10.20.1.5");
        assertThat(resolver.resolve(request)).isEqualTo("203.0.113.7");
    }

    @Test
    void usesRightmostUntrustedHopFromTrustedProxy() {
        ClientIpResolver resolver = new ClientIpResolver("10.0.0.1,::1");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.1");
        request.addHeader("X-Forwarded-For", "198.51.100.99, 10.0.0.1, 198.51.100.10");
        assertThat(resolver.resolve(request)).isEqualTo("198.51.100.10");
        request.removeHeader("X-Forwarded-For");
        request.addHeader("X-Forwarded-For", "198.51.100.99, 10.0.0.1");
        assertThat(resolver.resolve(request)).isEqualTo("198.51.100.99");
    }

    @Test
    void normalisesIpv6TrustedProxyAndMalformedHops() {
        ClientIpResolver resolver = new ClientIpResolver("::1");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("0:0:0:0:0:0:0:1");
        request.addHeader("X-Forwarded-For", "203.0.113.5");
        assertThat(resolver.resolve(request)).isEqualTo("203.0.113.5");

        ClientIpResolver plain = new ClientIpResolver("");
        MockHttpServletRequest direct = new MockHttpServletRequest();
        direct.setRemoteAddr("127.0.0.1");
        direct.addHeader("X-Forwarded-For", "10.20.1.5");
        assertThat(plain.resolve(direct)).isEqualTo("127.0.0.1");

        MockHttpServletRequest malformed = new MockHttpServletRequest();
        malformed.setRemoteAddr("::1");
        malformed.addHeader("X-Forwarded-For", "not-an-ip");
        assertThat(resolver.resolve(malformed)).isEqualTo("not-an-ip");
    }
}
