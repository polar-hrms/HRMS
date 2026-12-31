package com.polar.hrms.security;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

/**
 * Authenticated identity derived exclusively from a validated JWT. Tenant and
 * user ids are never read from request input.
 */
public record AuthenticatedUser(
        UUID userId,
        UUID tenantId,
        String email,
        List<String> roles,
        List<String> permissions
) implements Principal {

    @Override
    public String getName() {
        return email;
    }
}
