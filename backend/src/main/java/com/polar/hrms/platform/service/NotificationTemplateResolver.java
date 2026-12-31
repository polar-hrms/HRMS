package com.polar.hrms.platform.service;

import com.polar.hrms.platform.entity.SysNotificationTemplate;
import com.polar.hrms.platform.entity.TenantNotificationTemplate;
import com.polar.hrms.platform.repository.SysNotificationTemplateRepository;
import com.polar.hrms.platform.repository.TenantNotificationTemplateRepository;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import com.polar.hrms.tenant.TenantContext;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Resolves notification templates by code, channel and locale.
 *
 * <p>The tenant override is tried first when a tenant id is available, then the
 * platform row. The requested locale is tried before {@code en}. The caller
 * keeps its previous hardcoded copy as the final fallback, so a missing or
 * deactivated template never blocks an email. Tokens use the simple
 * {@code {{name}}} form; no template-engine dependency is added.</p>
 */
@Service
public class NotificationTemplateResolver {

    private static final String DEFAULT_LOCALE = "en";

    public record Rendered(String subject, String body) {
    }

    private final SysNotificationTemplateRepository templateRepository;
    private final TenantNotificationTemplateRepository overrideRepository;
    private final TenantAwareTransactionCallback transactionCallback;

    public NotificationTemplateResolver(
            SysNotificationTemplateRepository templateRepository,
            TenantNotificationTemplateRepository overrideRepository,
            TenantAwareTransactionCallback transactionCallback) {
        this.templateRepository = templateRepository;
        this.overrideRepository = overrideRepository;
        this.transactionCallback = transactionCallback;
    }

    public Optional<Rendered> resolve(
            String templateCode,
            String channel,
            String locale,
            Map<String, String> placeholders) {
        return resolve(
                TenantContext.getTenantId().orElse(null),
                templateCode,
                channel,
                locale,
                placeholders);
    }

    public Optional<Rendered> resolve(
            UUID tenantId,
            String templateCode,
            String channel,
            String locale,
            Map<String, String> placeholders) {
        String requestedLocale = locale == null || locale.isBlank()
                ? DEFAULT_LOCALE
                : locale.trim().toLowerCase(Locale.ROOT);
        String normalizedChannel = channel == null ? "EMAIL" : channel.trim().toUpperCase(Locale.ROOT);
        String normalizedCode = templateCode == null ? "" : templateCode.trim().toUpperCase(Locale.ROOT);

        Optional<SysNotificationTemplate> template = findPlatformTemplate(
                normalizedCode, normalizedChannel, requestedLocale);
        if (template.isEmpty()) {
            return Optional.empty();
        }

        SysNotificationTemplate platform = template.get();
        TenantNotificationTemplate override = findOverride(tenantId, platform.getTemplateId());
        String subject = override != null && override.getSubjectTemplate() != null
                ? override.getSubjectTemplate()
                : platform.getSubjectTemplate();
        String body = override != null && override.getBodyTemplate() != null
                ? override.getBodyTemplate()
                : platform.getBodyTemplate();
        return Optional.of(new Rendered(
                render(subject, placeholders),
                render(body, placeholders)));
    }

    private Optional<SysNotificationTemplate> findPlatformTemplate(
            String code, String channel, String locale) {
        Optional<SysNotificationTemplate> template = templateRepository
                .findFirstByTemplateCodeAndChannelAndLocaleAndIsDeletedFalseAndIsActiveTrue(
                        code, channel, locale);
        if (template.isEmpty() && !DEFAULT_LOCALE.equals(locale)) {
            template = templateRepository
                    .findFirstByTemplateCodeAndChannelAndLocaleAndIsDeletedFalseAndIsActiveTrue(
                            code, channel, DEFAULT_LOCALE);
        }
        return template;
    }

    private TenantNotificationTemplate findOverride(UUID tenantId, UUID sysTemplateId) {
        if (tenantId == null) {
            return null;
        }
        if (TenantContext.getTenantId().filter(tenantId::equals).isPresent()) {
            return overrideRepository
                    .findFirstByTenantIdAndSysTemplateIdAndIsDeletedFalseAndIsActiveTrue(
                            tenantId, sysTemplateId)
                    .orElse(null);
        }
        return transactionCallback.executeInTenant(
                tenantId,
                () -> overrideRepository
                        .findFirstByTenantIdAndSysTemplateIdAndIsDeletedFalseAndIsActiveTrue(
                                tenantId, sysTemplateId)
                        .orElse(null));
    }

    private String render(String template, Map<String, String> placeholders) {
        if (template == null) {
            return null;
        }
        String rendered = template;
        if (placeholders != null) {
            for (Map.Entry<String, String> entry : placeholders.entrySet()) {
                if (entry.getKey() != null) {
                    rendered = rendered.replace(
                            "{{" + entry.getKey() + "}}",
                            entry.getValue() == null ? "" : entry.getValue());
                }
            }
        }
        return rendered;
    }
}
