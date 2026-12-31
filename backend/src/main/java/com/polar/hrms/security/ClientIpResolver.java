package com.polar.hrms.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Resolves the client IP for network restrictions using the same trusted-proxy
 * rule as the rate limiter (PA-03): the socket peer address unless it is a
 * configured trusted proxy, in which case the right-most untrusted
 * X-Forwarded-For hop is used. Configured proxies and hops are compared by
 * their canonical IP literal so equivalent IPv6 spellings match.
 */
@Component
public class ClientIpResolver {

    private static final String NUMERIC_LITERAL = "[0-9a-fA-F:.]+";

    private final Set<String> trustedProxies;

    public ClientIpResolver(
            @Value("${app.security.rate-limit.trusted-proxies:}") String trustedProxies) {
        this.trustedProxies = Arrays.stream(
                        trustedProxies == null ? new String[0] : trustedProxies.split(","))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .map(ClientIpResolver::canonical)
                .collect(Collectors.toUnmodifiableSet());
    }

    public String resolve(HttpServletRequest request) {
        String remoteAddr = request.getRemoteAddr();
        if (!trustedProxies.contains(canonical(remoteAddr))) {
            return remoteAddr;
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded == null || forwarded.isBlank()) {
            return remoteAddr;
        }
        List<String> hops = Arrays.stream(forwarded.split(","))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .toList();
        for (int i = hops.size() - 1; i >= 0; i--) {
            String hop = hops.get(i);
            if (!trustedProxies.contains(canonical(hop))) {
                return hop;
            }
        }
        return hops.isEmpty() ? remoteAddr : hops.get(0);
    }

    private static String canonical(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
            trimmed = trimmed.substring(1, trimmed.length() - 1);
        }
        if (!trimmed.matches(NUMERIC_LITERAL)) {
            return trimmed;
        }
        try {
            return InetAddress.getByName(trimmed).getHostAddress();
        } catch (UnknownHostException exception) {
            return trimmed;
        }
    }
}
