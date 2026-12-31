package com.polar.hrms.scheduler.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * PADM-018: the default audit retention is 365 days, 180 days is the lowest
 * configurable window (CERT-In rolling log floor), 0 disables the purge and
 * values between 1 and 179 are rejected.
 */
class AuditRetentionPropertiesTest {

    @Test
    void defaultIs365Days() {
        assertThat(new AuditRetentionProperties().getRetentionDays()).isEqualTo(365);
    }

    @Test
    void acceptsFloorAndDisabledValues() {
        AuditRetentionProperties properties = new AuditRetentionProperties();
        properties.setRetentionDays(180);
        assertThat(properties.getRetentionDays()).isEqualTo(180);
        properties.setRetentionDays(0);
        assertThat(properties.getRetentionDays()).isZero();
    }

    @Test
    void rejectsWindowsBelow180Days() {
        AuditRetentionProperties properties = new AuditRetentionProperties();
        assertThatThrownBy(() -> properties.setRetentionDays(179))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at least 180 days");
        assertThatThrownBy(() -> properties.setRetentionDays(30))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(properties.getRetentionDays()).isEqualTo(365);
    }
}
