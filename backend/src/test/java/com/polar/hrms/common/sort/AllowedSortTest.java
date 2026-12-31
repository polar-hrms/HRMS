package com.polar.hrms.common.sort;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AllowedSortTest {

    private static final Map<String, String> ALLOWED = Map.of(
            "name", "departmentName",
            "code", "departmentCode");

    @Test
    void fallsBackWhenNoSortIsRequested() {
        Sort fallback = Sort.by(Sort.Direction.ASC, "departmentName");

        assertThat(AllowedSort.resolve(null, null, ALLOWED, fallback)).isSameAs(fallback);
        assertThat(AllowedSort.resolve("  ", null, ALLOWED, fallback)).isSameAs(fallback);
    }

    @Test
    void mapsAnAllowedFieldAndDirection() {
        Sort sort = AllowedSort.resolve("code", "desc", ALLOWED, Sort.unsorted());

        assertThat(sort).isEqualTo(Sort.by(Sort.Direction.DESC, "departmentCode"));
    }

    @Test
    void defaultsToAscending() {
        Sort sort = AllowedSort.resolve("name", null, ALLOWED, Sort.unsorted());

        assertThat(sort).isEqualTo(Sort.by(Sort.Direction.ASC, "departmentName"));
    }

    @Test
    void rejectsUnknownFieldsAndDirections() {
        assertThatThrownBy(() -> AllowedSort.resolve("dropTable", "asc", ALLOWED, Sort.unsorted()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported sort field");
        assertThatThrownBy(() -> AllowedSort.resolve("name", "sideways", ALLOWED, Sort.unsorted()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported sort direction");
        assertThatThrownBy(() -> AllowedSort.resolve(null, "desc", ALLOWED, Sort.unsorted()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("sort is required");
    }
}
