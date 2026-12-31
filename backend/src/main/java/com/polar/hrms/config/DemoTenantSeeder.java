package com.polar.hrms.config;

import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.platform.service.TenantSubscriptionService;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import com.polar.hrms.tenant.dto.RegisteredTenantResponse;
import com.polar.hrms.tenant.dto.RegistrationRequest;
import com.polar.hrms.tenant.entity.Tenant;
import com.polar.hrms.tenant.entity.TenantUser;
import com.polar.hrms.tenant.repository.TenantRepository;
import com.polar.hrms.tenant.repository.TenantUserRepository;
import com.polar.hrms.tenant.service.TenantService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/**
 * Provisions the {@code polar-demo} tenant on every non-production startup so
 * the full Tenant Admin onboarding journey can be exercised without manual
 * registration.
 *
 * <p>The seeder is idempotent: an existing tenant with the demo slug is reused
 * and only verified. Registration runs through the real
 * {@link TenantService#registerTenant(RegistrationRequest)} transaction, so the
 * demo tenant receives exactly the production provisioning baseline
 * (organization profile, attendance policy, HR masters, trial subscription,
 * administrator user/role and the linked administrator employee).</p>
 *
 * <p>After the tenant exists, {@link DemoTenantBaselineProvisioner} completes
 * the organization data used by the demo journey. Tests disable the runner
 * with {@code app.demo.seed-enabled=false}; production is excluded both by the
 * profile guard and by {@code app.demo.seed-enabled=false} in
 * {@code application-prod.yml}.</p>
 */
@Component
@Profile("!prod")
@ConditionalOnProperty(
        name = "app.demo.seed-enabled",
        havingValue = "true",
        matchIfMissing = false)
@Order(100)
public class DemoTenantSeeder implements ApplicationRunner {

    public static final String DEMO_SLUG = "polar-demo";
    public static final String DEMO_COMPANY_NAME = "Polar Demo";
    public static final String DEMO_ADMIN_EMAIL = "asha.rao@polar.org";
    public static final String DEMO_ADMIN_NAME = "Asha Rao";
    public static final String DEMO_CONTACT_NUMBER = "+91 99999 99999";
    public static final String DEMO_TIMEZONE = "Asia/Kolkata";

    private static final Logger log = LoggerFactory.getLogger(DemoTenantSeeder.class);

    private final TenantRepository tenantRepository;
    private final TenantUserRepository tenantUserRepository;
    private final TenantService tenantService;
    private final TenantAwareTransactionCallback transactionCallback;
    private final EmployeeRepository employeeRepository;
    private final DemoTenantBaselineProvisioner baselineProvisioner;
    private final TenantSubscriptionService tenantSubscriptionService;
    private final String demoAdminPassword;

    public DemoTenantSeeder(
            TenantRepository tenantRepository,
            TenantUserRepository tenantUserRepository,
            TenantService tenantService,
            TenantAwareTransactionCallback transactionCallback,
            EmployeeRepository employeeRepository,
            DemoTenantBaselineProvisioner baselineProvisioner,
            TenantSubscriptionService tenantSubscriptionService,
            @Value("${app.demo.admin-password:}") String demoAdminPassword) {
        this.tenantRepository = tenantRepository;
        this.tenantUserRepository = tenantUserRepository;
        this.tenantService = tenantService;
        this.transactionCallback = transactionCallback;
        this.employeeRepository = employeeRepository;
        this.baselineProvisioner = baselineProvisioner;
        this.tenantSubscriptionService = tenantSubscriptionService;
        this.demoAdminPassword = demoAdminPassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (demoAdminPassword == null || demoAdminPassword.isBlank()) {
            log.error("[DEMO-SEED] Demo seeding is enabled but DEMO_ADMIN_PASSWORD is not set; "
                    + "skipping demo tenant provisioning.");
            return;
        }
        Optional<Tenant> existing = tenantRepository.findBySlugIgnoreCase(DEMO_SLUG);
        if (existing.isPresent()) {
            Tenant tenant = existing.get();
            log.info("Demo tenant '{}' already exists (tenantId={}); verifying baseline",
                    DEMO_SLUG, tenant.getTenantId());
            seedBaseline(tenant);
            return;
        }

        log.info("Demo tenant '{}' is missing; provisioning through TenantService.registerTenant",
                DEMO_SLUG);
        try {
            RegisteredTenantResponse response = tenantService.registerTenant(
                    new RegistrationRequest(
                            DEMO_COMPANY_NAME,
                            DEMO_SLUG,
                            DEMO_ADMIN_EMAIL,
                            DEMO_ADMIN_NAME,
                            DEMO_CONTACT_NUMBER,
                            DEMO_ADMIN_NAME,
                            DEMO_ADMIN_EMAIL,
                            demoAdminPassword));
            log.info("Demo tenant provisioned: tenantId={}, adminUserId={}, slug={}",
                    response.tenantId(), response.tenantUserId(), response.slug());
            tenantRepository.findById(response.tenantId()).ifPresentOrElse(
                    this::seedBaseline,
                    () -> log.error("[DEMO-SEED][CRITICAL] Demo tenant {} disappeared immediately "
                                    + "after registration", response.tenantId()));
        } catch (BusinessException ex) {
            // A concurrent instance may have won the registration race. The
            // slug is unique, so an existing tenant is the only acceptable
            // conflict; anything else is a genuine provisioning failure.
            if ("TENANT_SLUG_TAKEN".equals(ex.getCode())
                    && tenantRepository.existsBySlugIgnoreCase(DEMO_SLUG)) {
                log.info("Demo tenant '{}' was provisioned concurrently; reusing it", DEMO_SLUG);
                tenantRepository.findBySlugIgnoreCase(DEMO_SLUG)
                        .ifPresent(this::seedBaseline);
                return;
            }
            throw ex;
        }
    }

    private void seedBaseline(Tenant tenant) {
        transactionCallback.executeInTenant(tenant.getTenantId(), () -> {
            tenantSubscriptionService.activateDemoSubscription(tenant.getTenantId());
            return null;
        });
        Optional<TenantUser> adminUser = findAdminUser(tenant.getTenantId());
        if (adminUser.isEmpty()) {
            log.error("[DEMO-SEED][CRITICAL] Demo tenant {} exists but the administrator user {} "
                            + "is missing. The demo login will fail.",
                    tenant.getTenantId(), DEMO_ADMIN_EMAIL);
            return;
        }
        UUID tenantUserId = adminUser.get().getTenantUserId();
        Optional<Employee> adminEmployee = findAdminEmployee(tenant.getTenantId(), tenantUserId);
        if (adminEmployee.isEmpty()) {
            log.error("[DEMO-SEED][CRITICAL] emp_employees has no record linked to tenant_user_id "
                            + "{} for demo administrator {} in tenant {}. My Profile, attendance and "
                            + "leave self-service will show the 'Contact HR' state. This is the "
                            + "Phase 16 auto-provisioning defect.",
                    tenantUserId, DEMO_ADMIN_EMAIL, tenant.getTenantId());
            return;
        }
        Employee admin = adminEmployee.get();
        if (!DEMO_ADMIN_EMAIL.equalsIgnoreCase(admin.getOfficialEmail())) {
            log.warn("[DEMO-SEED] Linked demo employee {} uses email {} instead of {}",
                    admin.getEmployeeCode(), admin.getOfficialEmail(), DEMO_ADMIN_EMAIL);
            return;
        }
        log.info("Demo administrator employee verified: code={}, tenantUserId={}, email={}",
                admin.getEmployeeCode(), tenantUserId, admin.getOfficialEmail());

        try {
            baselineProvisioner.provision(tenant, adminUser.get(), admin);
        } catch (RuntimeException ex) {
            log.error("[DEMO-SEED][ERROR] Demo baseline provisioning failed for tenant {}. "
                            + "The tenant exists and the next startup will retry the missing data.",
                    tenant.getTenantId(), ex);
        }
    }

    private Optional<Employee> findAdminEmployee(UUID tenantId, UUID tenantUserId) {
        return transactionCallback.executeInTenant(
                tenantId,
                () -> employeeRepository.findActiveByTenantUserId(tenantUserId));
    }

    private Optional<TenantUser> findAdminUser(UUID tenantId) {
        return transactionCallback.executeInTenant(
                tenantId,
                () -> tenantUserRepository.findByTenantIdAndEmailIgnoreCaseAndIsDeletedFalse(
                        tenantId, DEMO_ADMIN_EMAIL));
    }
}
