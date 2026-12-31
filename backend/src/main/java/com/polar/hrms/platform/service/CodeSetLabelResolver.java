package com.polar.hrms.platform.service;

import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Resolves engine enum codes to the human-readable labels maintained in
 * {@code polar_sys.sys_codes}.
 *
 * <p>Reference data is small and indexed, so reads are uncached (the Phase 14
 * decision). Callers keep their existing frontend maps as a render-time
 * fallback when a code set is unavailable.</p>
 */
@Component
public class CodeSetLabelResolver {

    private final EntityManager entityManager;

    public CodeSetLabelResolver(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    public Map<String, String> labels(String codeSetCode) {
        if (codeSetCode == null || codeSetCode.isBlank()) {
            return Map.of();
        }
        List<?> rows = entityManager.createNativeQuery("""
                        SELECT c.code, c.label
                        FROM polar_sys.sys_codes c
                        JOIN polar_sys.sys_code_sets cs ON cs.code_set_id = c.code_set_id
                        WHERE upper(cs.code) = ?1
                          AND cs.is_deleted = FALSE
                          AND c.is_deleted = FALSE
                          AND c.is_active = TRUE
                        ORDER BY c.sort_order, c.label
                        """)
                .setParameter(1, codeSetCode.trim().toUpperCase(Locale.ROOT))
                .getResultList();
        Map<String, String> labels = new LinkedHashMap<>();
        for (Object row : rows) {
            Object[] values = (Object[]) row;
            labels.put(values[0].toString(), values[1].toString());
        }
        return labels;
    }

    public Optional<String> label(String codeSetCode, String code) {
        if (code == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(labels(codeSetCode).get(code));
    }
}
