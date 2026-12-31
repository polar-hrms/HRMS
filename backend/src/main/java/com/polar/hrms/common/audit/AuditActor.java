package com.polar.hrms.common.audit;

import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.security.AuthenticatedUser;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Lightweight Phase 4 helper that resolves the actor and tenant from the
 * validated JWT principal. It exists only to populate the common-column actor
 * fields correctly; the full audit-log subsystem is Phase 9.
 */
@Component
public class AuditActor {

    public UUID requireActorId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof AuthenticatedUser user) {
            return user.userId();
        }
        throw new BusinessException(
                HttpStatus.UNAUTHORIZED,
                "UNAUTHORIZED",
                "An authenticated user is required");
    }

    /**
     * Tenant-scoped endpoints must never accept a tenant id from client input.
     * The only source is the JWT claim. Platform administrators have no
     * tenant_id and are therefore rejected here if they reach a tenant-scoped
     * service method.
     */
    public UUID requireTenantId(AuthenticatedUser principal) {
        if (principal == null || principal.tenantId() == null) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "A tenant context is required for this operation");
        }
        return principal.tenantId();
    }
}
