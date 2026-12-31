package com.polar.hrms.notif.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * GAP-M8-03: per-user notification channel preferences.
 */
public final class NotificationPreferencesDtos {

    private NotificationPreferencesDtos() {
    }

    public record PreferenceItem(
            @NotBlank String category,
            @NotNull Boolean inApp,
            @NotNull Boolean email) {
    }

    public record PreferencesResponse(List<PreferenceItem> preferences) {
    }

    public record UpdatePreferencesRequest(
            @NotNull @Valid List<PreferenceItem> preferences) {
    }
}
