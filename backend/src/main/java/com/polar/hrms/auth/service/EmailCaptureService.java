package com.polar.hrms.auth.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Development/test-only in-memory capture of outgoing email links. Disabled by
 * default and never enabled in prod. The Playwright login smoke test uses the
 * companion dev endpoint to retrieve the verification token.
 */
@Component
public class EmailCaptureService {

    private static final int MAX_EMAILS = 1_000;

    private final boolean enabled;
    private final Map<String, List<CapturedEmail>> captured = new ConcurrentHashMap<>();

    public EmailCaptureService(@Value("${app.email.capture-enabled:false}") boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void record(String email, String type, String token, String link) {
        if (!enabled) {
            return;
        }
        String key = email.toLowerCase(Locale.ROOT);
        if (captured.size() >= MAX_EMAILS && !captured.containsKey(key)) {
            return;
        }
        captured.compute(key, (ignored, existing) -> {
            List<CapturedEmail> updated = existing == null
                    ? new java.util.ArrayList<>()
                    : new java.util.ArrayList<>(existing);
            updated.add(0, new CapturedEmail(type, token, link, Instant.now()));
            List<CapturedEmail> trimmed = updated.size() > 20 ? updated.subList(0, 20) : updated;
            return List.copyOf(trimmed);
        });
    }

    public List<CapturedEmail> find(String email) {
        if (!enabled || email == null) {
            return List.of();
        }
        return captured.getOrDefault(email.toLowerCase(Locale.ROOT), List.of());
    }

    public record CapturedEmail(String type, String token, String link, Instant capturedAt) {
    }
}
