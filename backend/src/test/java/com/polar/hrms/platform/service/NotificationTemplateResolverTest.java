package com.polar.hrms.platform.service;

import com.polar.hrms.platform.entity.SysNotificationTemplate;
import com.polar.hrms.platform.entity.TenantNotificationTemplate;
import com.polar.hrms.platform.repository.SysNotificationTemplateRepository;
import com.polar.hrms.platform.repository.TenantNotificationTemplateRepository;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class NotificationTemplateResolverTest {

    private final SysNotificationTemplateRepository platformRepository =
            mock(SysNotificationTemplateRepository.class);
    private final TenantNotificationTemplateRepository overrideRepository =
            mock(TenantNotificationTemplateRepository.class);
    private final TenantAwareTransactionCallback callback =
            mock(TenantAwareTransactionCallback.class);
    private final NotificationTemplateResolver resolver =
            new NotificationTemplateResolver(platformRepository, overrideRepository, callback);

    @Test
    void prefersTheActiveTenantOverride() {
        UUID tenantId = UUID.randomUUID();
        SysNotificationTemplate platform = platformTemplate();
        TenantNotificationTemplate override = new TenantNotificationTemplate(
                tenantId,
                platform.getTemplateId(),
                "Tenant subject for {{name}}",
                "Tenant body for {{name}}",
                UUID.randomUUID());

        when(platformRepository
                .findFirstByTemplateCodeAndChannelAndLocaleAndIsDeletedFalseAndIsActiveTrue(
                        "LEAVE_APPROVED", "EMAIL", "en"))
                .thenReturn(Optional.of(platform));
        doAnswer(invocation -> ((Supplier<?>) invocation.getArgument(1)).get())
                .when(callback).executeInTenant(eq(tenantId), any());
        when(overrideRepository
                .findFirstByTenantIdAndSysTemplateIdAndIsDeletedFalseAndIsActiveTrue(
                        tenantId, platform.getTemplateId()))
                .thenReturn(Optional.of(override));

        var rendered = resolver.resolve(
                tenantId, "LEAVE_APPROVED", "EMAIL", "en", Map.of("name", "Asha"));

        assertThat(rendered).isPresent();
        assertThat(rendered.get().subject()).isEqualTo("Tenant subject for Asha");
        assertThat(rendered.get().body()).isEqualTo("Tenant body for Asha");
    }

    @Test
    void fallsBackToThePlatformCopyWhenNoOverrideExists() {
        UUID tenantId = UUID.randomUUID();
        SysNotificationTemplate platform = platformTemplate();

        when(platformRepository
                .findFirstByTemplateCodeAndChannelAndLocaleAndIsDeletedFalseAndIsActiveTrue(
                        "LEAVE_APPROVED", "EMAIL", "en"))
                .thenReturn(Optional.of(platform));
        doAnswer(invocation -> ((Supplier<?>) invocation.getArgument(1)).get())
                .when(callback).executeInTenant(eq(tenantId), any());
        when(overrideRepository
                .findFirstByTenantIdAndSysTemplateIdAndIsDeletedFalseAndIsActiveTrue(
                        tenantId, platform.getTemplateId()))
                .thenReturn(Optional.empty());

        var rendered = resolver.resolve(
                tenantId, "LEAVE_APPROVED", "EMAIL", "en", Map.of("name", "Asha"));

        assertThat(rendered).isPresent();
        assertThat(rendered.get().subject()).isEqualTo("Platform subject");
        assertThat(rendered.get().body()).isEqualTo("Hello Asha");
    }

    private SysNotificationTemplate platformTemplate() {
        return new SysNotificationTemplate(
                "LEAVE_APPROVED",
                "EMAIL",
                "en",
                "Platform subject",
                "Hello {{name}}",
                "Test template",
                UUID.randomUUID());
    }
}
