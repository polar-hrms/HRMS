package com.polar.hrms.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Re-verification of GAP-M5-01: allow-list parsing and matching must accept
 * IPv4/IPv6 literals and CIDR ranges, normalise IPv4-mapped IPv6 peers, never
 * resolve hostnames, and reject invalid input.
 */
class IpAllowlistTest {

    @Test
    void matchesIpv4AndIpv6Ranges() {
        assertThat(IpAllowlist.matches("10.20.0.0/16, 192.168.50.10", "10.20.13.9"))
                .isTrue();
        assertThat(IpAllowlist.matches("10.20.0.0/16, 192.168.50.10", "192.168.50.10"))
                .isTrue();
        assertThat(IpAllowlist.matches("10.20.0.0/16, 192.168.50.10", "10.21.0.1"))
                .isFalse();
        assertThat(IpAllowlist.matches("2001:db8::/32", "2001:db8:1::5")).isTrue();
        assertThat(IpAllowlist.matches("2001:db8::/32", "2001:db9::5")).isFalse();
        assertThat(IpAllowlist.matches("10.0.0.0/8", "::ffff:10.1.2.3")).isTrue();
        assertThat(IpAllowlist.matches("10.0.0.0/8", "0:0:0:0:0:0:0:1")).isFalse();
    }

    @Test
    void neverResolvesHostnamesAndRejectsInvalidRanges() {
        assertThat(IpAllowlist.matches("127.0.0.0/8", "localhost")).isFalse();
        assertThat(IpAllowlist.matches("10.0.0.0/8", "example.com")).isFalse();
        assertThat(IpAllowlist.normalize("10.0.0.0/8, 192.168.1.10"))
                .isEqualTo("10.0.0.0/8,192.168.1.10");
        assertThat(IpAllowlist.normalize("  ")).isNull();
        assertThatThrownBy(() -> IpAllowlist.normalize("10.0.0.0/33"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> IpAllowlist.normalize("2001:db8::/129"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> IpAllowlist.normalize("10.0.0.0/-1"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> IpAllowlist.normalize("10.0.0.0/abc"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> IpAllowlist.normalize("not-an-ip"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> IpAllowlist.normalize("localhost"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
