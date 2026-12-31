package com.polar.hrms.emp.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.auth.service.AuthService;
import com.polar.hrms.auth.service.EmailService;
import com.polar.hrms.auth.repository.RefreshTokenRepository;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.dto.EmployeeProvisionResponse;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.notif.service.WorkflowNotifier;
import org.springframework.beans.factory.annotation.Autowired;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import com.polar.hrms.tenant.entity.TenantUser;
import com.polar.hrms.tenant.repository.TenantUserRepository;
import jakarta.persistence.EntityManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Employee account provisioning (delivers D-25).
 *
 * <p>Creating the user, assigning the EMPLOYEE role, linking the employee and
 * writing the audit event all happen in one tenant transaction. Email delivery
 * happens after commit because an SMTP outage must not roll back a valid
 * account; the response reports whether the onboarding email was sent.</p>
 */
@Service
public class EmployeeUserProvisioningService {

    private static final Logger log =
            LoggerFactory.getLogger(EmployeeUserProvisioningService.class);
    private static final String EMPLOYEE_ROLE_CODE = "EMPLOYEE";

    private final EmployeeRepository employeeRepository;
    private final TenantUserRepository tenantUserRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final TenantAwareTransactionCallback transactionCallback;
    private final PasswordEncoder passwordEncoder;
    private final AuthService authService;
    private final EmailService emailService;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final EntityManager entityManager;

    @Autowired
    private WorkflowNotifier workflowNotifier;

    public EmployeeUserProvisioningService(
            EmployeeRepository employeeRepository,
            TenantUserRepository tenantUserRepository,
            RefreshTokenRepository refreshTokenRepository,
            TenantAwareTransactionCallback transactionCallback,
            PasswordEncoder passwordEncoder,
            AuthService authService,
            EmailService emailService,
            AuditActor auditActor,
            AuditService auditService,
            EntityManager entityManager) {
        this.employeeRepository = employeeRepository;
        this.tenantUserRepository = tenantUserRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.transactionCallback = transactionCallback;
        this.passwordEncoder = passwordEncoder;
        this.authService = authService;
        this.emailService = emailService;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.entityManager = entityManager;
    }

    public EmployeeProvisionResponse provision(
            UUID employeeId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();

        ProvisionOutcome outcome = transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = employeeRepository.findActiveById(employeeId)
                    .orElseThrow(() -> new BusinessException(
                            HttpStatus.NOT_FOUND, "NOT_FOUND", "Employee was not found"));
            if (employee.getTenantUserId() != null) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "EMPLOYEE_ALREADY_PROVISIONED",
                        "This employee already has a user account");
            }
            String email = employee.getOfficialEmail();
            if (tenantUserRepository
                    .existsByTenantIdAndEmailIgnoreCaseAndIsDeletedFalse(tenantId, email)) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "USER_EMAIL_TAKEN",
                        "A tenant user with this official email already exists");
            }
            if (tenantUserRepository
                    .findByTenantIdAndEmailIgnoreCaseAndIsDeletedFalse(tenantId, email)
                    .isPresent()) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "USER_EMAIL_TAKEN",
                        "A tenant user with this official email already exists");
            }

            TenantUser user = new TenantUser(
                    UUID.randomUUID(),
                    tenantId,
                    email,
                    passwordEncoder.encode(UUID.randomUUID().toString()),
                    fullName(employee),
                    false,
                    actorId);
            tenantUserRepository.saveAndFlush(user);

            insertRoleAssignment(tenantId, user.getTenantUserId(), findRoleId(EMPLOYEE_ROLE_CODE), actorId);

            employee.linkTenantUser(user.getTenantUserId(), actorId);
            employeeRepository.saveAndFlush(employee);

            auditService.record("EMPLOYEE_USER_PROVISIONED", "EMPLOYEE", employeeId,
                    Map.of("tenantUserId", user.getTenantUserId()));
            workflowNotifier.notifyEmployee(tenantId, employeeId,
                    "EMPLOYEE_USER_PROVISIONED", "EMPLOYEE", employeeId, "/profile",
                    Map.of("employeeName", fullName(employee)));

            String onboardingToken = authService.createVerificationToken(user);
            return new ProvisionOutcome(user, onboardingToken);
        });

        boolean sent = true;
        try {
            emailService.sendOnboardingEmail(outcome.user(), outcome.onboardingToken());
        } catch (RuntimeException ex) {
            sent = false;
            log.warn("Failed to send onboarding email for tenant user {}",
                    outcome.user().getTenantUserId());
        }
        return new EmployeeProvisionResponse(
                outcome.user().getTenantUserId(), outcome.user().getEmail(), sent);
    }

    public void deprovision(UUID employeeId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();

        transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = employeeRepository.findActiveById(employeeId)
                    .orElseThrow(() -> new BusinessException(
                            HttpStatus.NOT_FOUND, "NOT_FOUND", "Employee was not found"));
            if (employee.getTenantUserId() == null) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "EMPLOYEE_NOT_PROVISIONED",
                        "This employee does not have a user account");
            }
            UUID tenantUserId = employee.getTenantUserId();
            TenantUser user = tenantUserRepository
                    .findByTenantIdAndTenantUserId(tenantId, tenantUserId)
                    .orElseThrow(() -> new BusinessException(
                            HttpStatus.NOT_FOUND, "NOT_FOUND",
                            "The linked tenant user was not found"));
            user.softDelete(actorId);
            tenantUserRepository.saveAndFlush(user);

            employee.clearTenantUser(actorId);
            employeeRepository.saveAndFlush(employee);

            refreshTokenRepository.revokeAllForUser(tenantId, tenantUserId, Instant.now());

            auditService.record("EMPLOYEE_USER_DEPROVISIONED", "EMPLOYEE", employeeId,
                    Map.of("tenantUserId", tenantUserId));
            workflowNotifier.notifyHrAndAdmins(tenantId,
                    "EMPLOYEE_USER_DEPROVISIONED", "EMPLOYEE", employeeId, "/employees",
                    Map.of("employeeName", fullName(employee)));
            return null;
        });
    }

    private UUID findRoleId(String code) {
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

    private void insertRoleAssignment(
            UUID tenantId, UUID tenantUserId, UUID roleId, UUID actorId) {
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

    private String fullName(Employee employee) {
        StringBuilder name = new StringBuilder(employee.getFirstName());
        if (employee.getMiddleName() != null && !employee.getMiddleName().isBlank()) {
            name.append(' ').append(employee.getMiddleName());
        }
        if (employee.getLastName() != null && !employee.getLastName().isBlank()) {
            name.append(' ').append(employee.getLastName());
        }
        return name.toString();
    }

    private record ProvisionOutcome(TenantUser user, String onboardingToken) {
    }
}
