package com.polar.hrms.emp.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.dto.EmpProfileDtos.BankAccountRequest;
import com.polar.hrms.emp.dto.EmpProfileDtos.BankAccountResponse;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.entity.EmployeeBankAccount;
import com.polar.hrms.emp.repository.EmployeeBankAccountRepository;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.org.validation.OrgValidation;
import com.polar.hrms.privacy.service.PrivacyService;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.security.AuthorityChecker;
import com.polar.hrms.security.encryption.EncryptionService;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class EmployeeBankAccountService {

    private static final Set<String> ACCOUNT_TYPES = Set.of("SAVINGS", "CURRENT");

    private final EmployeeBankAccountRepository bankAccountRepository;
    private final EmployeeRepository employeeRepository;
    private final EmployeeAccessGuard accessGuard;
    private final EncryptionService encryptionService;
    private final AuthorityChecker authorityChecker;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final PrivacyService privacyService;

    public EmployeeBankAccountService(EmployeeBankAccountRepository bankAccountRepository,
                                      EmployeeRepository employeeRepository,
                                      EmployeeAccessGuard accessGuard,
                                      EncryptionService encryptionService,
                                      AuthorityChecker authorityChecker,
                                      TenantAwareTransactionCallback transactionCallback,
                                      AuditActor auditActor,
                                      AuditService auditService,
                                      PrivacyService privacyService) {
        this.bankAccountRepository = bankAccountRepository;
        this.employeeRepository = employeeRepository;
        this.accessGuard = accessGuard;
        this.encryptionService = encryptionService;
        this.authorityChecker = authorityChecker;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.privacyService = privacyService;
    }

    public List<BankAccountResponse> list(UUID employeeId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        boolean canReveal = authorityChecker.has("EMPLOYEE_BANK_READ");
        return transactionCallback.executeInTenant(tenantId, () -> {
            requireOptionalConsent(tenantId, loadReadable(employeeId, principal));
            List<EmployeeBankAccount> accounts =
                    bankAccountRepository.findActiveByEmployee(employeeId);
            if (canReveal) {
                for (EmployeeBankAccount account : accounts) {
                    auditService.record("BANK_ACCOUNT_VIEWED", "EMPLOYEE_BANK_ACCOUNT",
                            account.getBankAccountId(),
                            Map.of("employeeId", employeeId.toString(),
                                    "maskedAccountNumber", account.getAccountNumberMasked()));
                }
            }
            return accounts.stream().map(this::toResponse).toList();
        });
    }

    public BankAccountResponse create(UUID employeeId, BankAccountRequest request,
                                      AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String accountType = normalizeType(request.accountType());
        String ifsc = normalizeIfsc(request.ifsc());
        String accountNumber = requireText(request.accountNumber(), "Account number");
        return transactionCallback.executeInTenant(tenantId, () -> {
            requireOptionalConsent(tenantId, loadReadable(employeeId, principal));
            if (request.primary()) {
                bankAccountRepository.clearPrimary(employeeId, UUID.randomUUID());
            }
            EmployeeBankAccount account = new EmployeeBankAccount(tenantId, employeeId,
                    requireText(request.accountHolderName(), "Account holder name"),
                    encryptionService.encrypt(tenantId, accountNumber),
                    maskAccountNumber(accountNumber), ifsc,
                    requireText(request.bankName(), "Bank name"),
                    optional(request.branch()), accountType, request.primary(), actorId);
            bankAccountRepository.saveAndFlush(account);
            auditService.record("BANK_ACCOUNT_CREATED", "EMPLOYEE_BANK_ACCOUNT",
                    account.getBankAccountId(),
                    Map.of("employeeId", employeeId.toString(),
                            "maskedAccountNumber", account.getAccountNumberMasked()));
            return toResponse(account);
        });
    }

    public BankAccountResponse update(UUID employeeId, UUID bankAccountId,
                                      BankAccountRequest request,
                                      AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String accountType = normalizeType(request.accountType());
        String ifsc = normalizeIfsc(request.ifsc());
        // The API never returns the plaintext number, so an edit that leaves the
        // field blank keeps the existing ciphertext and mask untouched.
        String newAccountNumber = optional(request.accountNumber());
        return transactionCallback.executeInTenant(tenantId, () -> {
            requireOptionalConsent(tenantId, loadReadable(employeeId, principal));
            EmployeeBankAccount account = bankAccountRepository
                    .findActiveById(bankAccountId, employeeId)
                    .orElseThrow(() -> OrgValidation.notFound("Bank account"));
            if (request.primary()) {
                bankAccountRepository.clearPrimary(employeeId, bankAccountId);
            }
            account.update(requireText(request.accountHolderName(), "Account holder name"),
                    newAccountNumber == null
                            ? account.getAccountNumberEncrypted()
                            : encryptionService.encrypt(tenantId, newAccountNumber),
                    newAccountNumber == null
                            ? account.getAccountNumberMasked()
                            : maskAccountNumber(newAccountNumber), ifsc,
                    requireText(request.bankName(), "Bank name"),
                    optional(request.branch()), accountType, request.primary(), actorId);
            bankAccountRepository.saveAndFlush(account);
            auditService.record("BANK_ACCOUNT_UPDATED", "EMPLOYEE_BANK_ACCOUNT",
                    account.getBankAccountId(),
                    Map.of("employeeId", employeeId.toString(),
                            "maskedAccountNumber", account.getAccountNumberMasked()));
            return toResponse(account);
        });
    }

    public BankAccountResponse verify(UUID employeeId, UUID bankAccountId,
                                      AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        return transactionCallback.executeInTenant(tenantId, () -> {
            requireOptionalConsent(tenantId, loadReadable(employeeId, principal));
            EmployeeBankAccount account = bankAccountRepository
                    .findActiveById(bankAccountId, employeeId)
                    .orElseThrow(() -> OrgValidation.notFound("Bank account"));
            account.verify(actorId);
            bankAccountRepository.saveAndFlush(account);
            auditService.record("BANK_ACCOUNT_VERIFIED", "EMPLOYEE_BANK_ACCOUNT",
                    account.getBankAccountId(),
                    Map.of("employeeId", employeeId.toString()));
            return toResponse(account);
        });
    }

    public void delete(UUID employeeId, UUID bankAccountId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        transactionCallback.executeInTenant(tenantId, () -> {
            requireOptionalConsent(tenantId, loadReadable(employeeId, principal));
            EmployeeBankAccount account = bankAccountRepository
                    .findActiveById(bankAccountId, employeeId)
                    .orElseThrow(() -> OrgValidation.notFound("Bank account"));
            account.softDelete(actorId);
            bankAccountRepository.saveAndFlush(account);
            auditService.record("BANK_ACCOUNT_DELETED", "EMPLOYEE_BANK_ACCOUNT",
                    account.getBankAccountId(),
                    Map.of("employeeId", employeeId.toString()));
            return null;
        });
    }

    private Employee loadReadable(UUID employeeId, AuthenticatedUser principal) {
        Employee employee = employeeRepository.findActiveById(employeeId)
                .orElseThrow(() -> OrgValidation.notFound("Employee"));
        accessGuard.requireReadable(employee, principal);
        return employee;
    }

    private void requireOptionalConsent(UUID tenantId, Employee employee) {
        privacyService.requireOptionalProcessingAllowed(tenantId, employee.getTenantUserId());
    }

    private BankAccountResponse toResponse(EmployeeBankAccount account) {
        return new BankAccountResponse(
                account.getBankAccountId(),
                account.getEmployeeId(),
                account.getAccountHolderName(),
                account.getAccountNumberMasked(),
                null,
                account.getIfsc(),
                account.getBankName(),
                account.getBranch(),
                account.getAccountType(),
                account.isPrimary(),
                account.isVerified(),
                account.getVerifiedAt(),
                account.getCreatedAt(),
                account.getUpdatedAt());
    }

    private String normalizeType(String value) {
        String type = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        if (!ACCOUNT_TYPES.contains(type)) {
            throw OrgValidation.validationError(
                    "Account type must be SAVINGS or CURRENT");
        }
        return type;
    }

    private String normalizeIfsc(String value) {
        String ifsc = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        if (!ifsc.matches("^[A-Z]{4}0[A-Z0-9]{6}$")) {
            throw OrgValidation.validationError("IFSC must look like ABCD0123456");
        }
        return ifsc;
    }

    private String maskAccountNumber(String accountNumber) {
        String digits = accountNumber.replaceAll("[^0-9]", "");
        return "****" + digits.substring(Math.max(0, digits.length() - 4));
    }

    private String requireText(String value, String label) {
        String normalized = optional(value);
        if (normalized == null) {
            throw OrgValidation.validationError(label + " is required");
        }
        return normalized;
    }

    private String optional(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
