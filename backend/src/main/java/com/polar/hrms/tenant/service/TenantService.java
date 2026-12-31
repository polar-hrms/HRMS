package com.polar.hrms.tenant.service;

import com.polar.hrms.att.service.AttendancePolicyService;
import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.auth.service.AuthService;
import com.polar.hrms.auth.service.EmailService;
import com.polar.hrms.emp.service.EmployeeService;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.org.entity.OrganizationProfile;
import com.polar.hrms.org.repository.OrganizationProfileRepository;
import com.polar.hrms.platform.service.PlatformDefaultsService;
import com.polar.hrms.platform.service.PlatformSettingsService;
import com.polar.hrms.platform.service.TenantSubscriptionService;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import com.polar.hrms.tenant.dto.RegisteredTenantResponse;
import com.polar.hrms.tenant.dto.RegistrationRequest;
import com.polar.hrms.tenant.entity.Tenant;
import com.polar.hrms.tenant.entity.TenantStatusHistory;
import com.polar.hrms.tenant.entity.TenantUser;
import com.polar.hrms.tenant.repository.TenantRepository;
import com.polar.hrms.tenant.repository.TenantStatusHistoryRepository;
import com.polar.hrms.tenant.repository.TenantUserRepository;
import jakarta.persistence.EntityManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class TenantService {

    private static final Logger log = LoggerFactory.getLogger(TenantService.class);
    private static final String TENANT_ADMIN_ROLE_CODE = "TENANT_ADMIN";

    private final TenantRepository tenantRepository;
    private final TenantUserRepository tenantUserRepository;
    private final TenantStatusHistoryRepository tenantStatusHistoryRepository;
    private final OrganizationProfileRepository organizationProfileRepository;
    private final TenantAwareTransactionCallback transactionCallback;
    private final PasswordEncoder passwordEncoder;
    private final EntityManager entityManager;
    private final AuthService authService;
    private final EmailService emailService;
    private final AttendancePolicyService attendancePolicyService;
    private final AuditService auditService;
    private final PlatformDefaultsService platformDefaultsService;
    private final PlatformSettingsService platformSettingsService;
    private final TenantSubscriptionService tenantSubscriptionService;
    private final TenantMasterSeedService tenantMasterSeedService;
    private final EmployeeService employeeService;
    private final boolean emailVerificationRequired;

    public TenantService(
            TenantRepository tenantRepository,
            TenantUserRepository tenantUserRepository,
            TenantStatusHistoryRepository tenantStatusHistoryRepository,
            OrganizationProfileRepository organizationProfileRepository,
            TenantAwareTransactionCallback transactionCallback,
            PasswordEncoder passwordEncoder,
            EntityManager entityManager,
            AuthService authService,
            EmailService emailService,
            AttendancePolicyService attendancePolicyService,
            AuditService auditService,
            PlatformDefaultsService platformDefaultsService,
            PlatformSettingsService platformSettingsService,
            TenantSubscriptionService tenantSubscriptionService,
            TenantMasterSeedService tenantMasterSeedService,
            EmployeeService employeeService,
            @Value("${app.email.verification-required:true}") boolean emailVerificationRequired) {
        this.tenantRepository = tenantRepository;
        this.tenantUserRepository = tenantUserRepository;
        this.tenantStatusHistoryRepository = tenantStatusHistoryRepository;
        this.organizationProfileRepository = organizationProfileRepository;
        this.transactionCallback = transactionCallback;
        this.passwordEncoder = passwordEncoder;
        this.entityManager = entityManager;
        this.authService = authService;
        this.emailService = emailService;
        this.attendancePolicyService = attendancePolicyService;
        this.auditService = auditService;
        this.platformDefaultsService = platformDefaultsService;
        this.platformSettingsService = platformSettingsService;
        this.tenantSubscriptionService = tenantSubscriptionService;
        this.tenantMasterSeedService = tenantMasterSeedService;
        this.employeeService = employeeService;
        this.emailVerificationRequired = emailVerificationRequired;
    }

    /**
     * Provisions a tenant, its initial tenant administrator, the initial status
     * history row, and the TENANT_ADMIN role assignment in one transaction.
     */
    public RegisteredTenantResponse registerTenant(RegistrationRequest request) {
        if (!platformSettingsService.isRegistrationOpen()) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "REGISTRATION_CLOSED",
                    "New tenant registration is currently closed");
        }
        String slug = request.slug().trim().toLowerCase(Locale.ROOT);
        String adminEmail = request.adminEmail().trim().toLowerCase(Locale.ROOT);

        if (tenantRepository.existsBySlugIgnoreCase(slug)) {
            throw tenantSlugTaken();
        }

        UUID tenantId = UUID.randomUUID();
        UUID tenantUserId = UUID.randomUUID();

        // A tenant user signs in with only an email, so the account address must
        // be unique across every tenant, not just inside the new one.
        if (tenantUserRepository.existsByEmailIgnoreCaseAndIsDeletedFalse(adminEmail)) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "TENANT_EMAIL_TAKEN",
                    "This email already belongs to an active user account");
        }

        try {
            RegistrationOutcome outcome = transactionCallback.executeInTenant(tenantId, () -> {
                UUID actorId = tenantUserId;

                Tenant tenant = new Tenant(
                        tenantId,
                        slug,
                        request.organizationName().trim(),
                        request.organizationName().trim(),
                        request.businessEmail().trim().toLowerCase(Locale.ROOT),
                        request.contactPerson().trim(),
                        request.contactNumber().trim(),
                        actorId);
                tenantRepository.saveAndFlush(tenant);

                PlatformDefaultsService.TenantDefaults defaults = platformDefaultsService.load();
                OrganizationProfile organizationProfile = new OrganizationProfile(
                        tenantId,
                        request.organizationName().trim(),
                        actorId,
                        new OrganizationProfile.Defaults(
                                defaults.country(),
                                defaults.timezone(),
                                defaults.dateFormat(),
                                defaults.currency(),
                                (short) defaults.weekStart(),
                                (short) defaults.financialYearStartMonth(),
                                (short) defaults.defaultWorkingDays()));
                organizationProfile.applyRegistrationContact(
                        request.businessEmail().trim().toLowerCase(Locale.ROOT),
                        request.contactNumber().trim(),
                        actorId);
                organizationProfileRepository.saveAndFlush(organizationProfile);

                attendancePolicyService.createDefaultForTenant(tenantId, actorId);

                // Phase 14: copy the platform HR baseline so the tenant can
                // create employees and leave requests immediately.
                tenantMasterSeedService.seedDefaults(tenantId, actorId);

                // Phase 11: every new tenant starts on a TRIAL subscription linked
                // to the platform default plan, with usage meters initialised.
                tenantSubscriptionService.provisionTrial(tenantId, actorId);

                tenantStatusHistoryRepository.save(new TenantStatusHistory(
                        tenantId,
                        null,
                        Tenant.STATUS_ACTIVE,
                        "Tenant registered",
                        actorId));

                TenantUser tenantUser = new TenantUser(
                        tenantUserId,
                        tenantId,
                        adminEmail,
                        passwordEncoder.encode(request.adminPassword()),
                        request.adminFullName().trim(),
                        true,
                        actorId);
                if (!emailVerificationRequired) {
                    // Dev-only toggle: the admin can sign in immediately and no
                    // verification token or email is produced.
                    tenantUser.markEmailVerified();
                }
                tenantUserRepository.saveAndFlush(tenantUser);

                UUID tenantAdminRoleId = findGlobalRoleId(TENANT_ADMIN_ROLE_CODE);
                insertRoleAssignment(tenantId, tenantUserId, tenantAdminRoleId, actorId);

                // Phase 16: the tenant administrator is also an employee, so the
                // self-service pages (profile, attendance, leave, shift) work from
                // the first sign-in. This runs in the registration transaction.
                employeeService.provisionAdminEmployee(
                        tenantId, request.adminFullName(), adminEmail,
                        request.contactNumber().trim(), tenantUserId, actorId);

                auditService.recordSystem(tenantId, "TENANT_CREATED", "TENANT", tenantId,
                        Map.of("slug", slug));

                String verificationToken = emailVerificationRequired
                        ? authService.createVerificationToken(tenantUser)
                        : null;
                return new RegistrationOutcome(
                        tenantId, tenantUserId, slug, adminEmail,
                        tenantUser, verificationToken);
            });

            String verificationEmailStatus = "NOT_REQUIRED";
            if (outcome.verificationToken() != null) {
                try {
                    emailService.sendVerificationEmail(
                            outcome.tenantUser(), outcome.verificationToken());
                    verificationEmailStatus = "SENT";
                } catch (RuntimeException ex) {
                    // Registration must not fail when email delivery fails. The raw
                    // token is never logged here. WF-TENANT-006: the response
                    // reports the failure so the caller can use resend-verification.
                    verificationEmailStatus = "FAILED";
                    log.warn("Failed to send verification email for tenant {}", tenantId);
                }
            }
            return new RegisteredTenantResponse(
                    outcome.tenantId(), outcome.tenantUserId(), outcome.slug(),
                    outcome.adminEmail(), verificationEmailStatus);
        } catch (DataIntegrityViolationException ex) {
            String cause = ex.getMostSpecificCause().getMessage();
            if (cause != null && cause.contains("uq_tenant_tenants_slug")) {
                throw tenantSlugTaken();
            }
            throw ex;
        }
    }

    private UUID findGlobalRoleId(String code) {
        Object result = entityManager
                .createNativeQuery("""
                        SELECT role_id
                        FROM polar_iam.iam_roles
                        WHERE code = ?1 AND tenant_id IS NULL AND is_deleted = FALSE
                        """)
                .setParameter(1, code)
                .getSingleResult();
        return UUID.fromString(result.toString());
    }

    private void insertRoleAssignment(UUID tenantId, UUID tenantUserId, UUID roleId, UUID actorId) {
        entityManager
                .createNativeQuery("""
                        INSERT INTO polar_iam.iam_user_role_assignments
                            (user_role_assignment_id, tenant_id, tenant_user_id, role_id, created_by, updated_by)
                        VALUES (?1, ?2, ?3, ?4, ?5, ?5)
                        """)
                .setParameter(1, UUID.randomUUID())
                .setParameter(2, tenantId)
                .setParameter(3, tenantUserId)
                .setParameter(4, roleId)
                .setParameter(5, actorId)
                .executeUpdate();
    }

    private BusinessException tenantSlugTaken() {
        return new BusinessException(
                HttpStatus.CONFLICT,
                "TENANT_SLUG_TAKEN",
                "Tenant slug is already taken");
    }

    private record RegistrationOutcome(
            UUID tenantId,
            UUID tenantUserId,
            String slug,
            String adminEmail,
            TenantUser tenantUser,
            String verificationToken) {
    }
}
