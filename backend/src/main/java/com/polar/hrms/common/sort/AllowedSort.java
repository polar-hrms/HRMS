package com.polar.hrms.common.sort;

import org.springframework.data.domain.Sort;

import java.util.Locale;
import java.util.Map;

/**
 * Resolves a client-supplied sort field against a per-endpoint allow-list.
 *
 * <p>Raw request strings are never passed to {@link Sort#by}; only mapped
 * entity property names reach the query. An unknown field or direction is a
 * client error (400 VALIDATION_ERROR), not a 500.</p>
 */
public final class AllowedSort {

    private AllowedSort() {
    }

    public static Sort resolve(
            String requestedField,
            String requestedDirection,
            Map<String, String> allowedFields,
            Sort fallback) {
        if (requestedField == null || requestedField.isBlank()) {
            if (requestedDirection != null && !requestedDirection.isBlank()) {
                throw new IllegalArgumentException("sort is required when direction is supplied");
            }
            return fallback;
        }
        String property = allowedFields.get(requestedField.trim());
        if (property == null) {
            throw new IllegalArgumentException("Unsupported sort field: " + requestedField);
        }
        Sort.Direction direction = direction(requestedDirection);
        return Sort.by(direction, property);
    }

    private static Sort.Direction direction(String requestedDirection) {
        if (requestedDirection == null || requestedDirection.isBlank()) {
            return Sort.Direction.ASC;
        }
        return switch (requestedDirection.trim().toLowerCase(Locale.ROOT)) {
            case "asc" -> Sort.Direction.ASC;
            case "desc" -> Sort.Direction.DESC;
            default -> throw new IllegalArgumentException(
                    "Unsupported sort direction: " + requestedDirection);
        };
    }
}
