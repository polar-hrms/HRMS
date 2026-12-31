package com.polar.hrms.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Reads the caller's granted authorities for field-level security decisions.
 * Method security already proved the endpoint permission; this check decides
 * whether a sensitive value may be decrypted inside an otherwise permitted
 * response.
 */
@Component
public class AuthorityChecker {

    public boolean has(String authority) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null) {
            return false;
        }
        for (GrantedAuthority granted : authentication.getAuthorities()) {
            if (authority.equals(granted.getAuthority())) {
                return true;
            }
        }
        return false;
    }
}
