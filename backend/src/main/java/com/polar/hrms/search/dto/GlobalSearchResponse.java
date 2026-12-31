package com.polar.hrms.search.dto;

import java.util.List;

/**
 * GAP-M8-05: permission-scoped global search result.
 */
public record GlobalSearchResponse(List<Item> results) {

    public record Item(
            String type,
            String id,
            String title,
            String subtitle,
            String deepLink) {
    }
}
