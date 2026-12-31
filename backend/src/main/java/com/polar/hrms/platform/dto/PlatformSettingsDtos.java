package com.polar.hrms.platform.dto;

import java.util.List;
import java.util.Map;

public final class PlatformSettingsDtos {

    private PlatformSettingsDtos() {
    }

    public record PlatformSettingsResponse(
            Map<String, Object> values,
            Map<String, String> secretStatus,
            List<String> allowlistedKeys,
            String legalNotice) {
    }

    public record UpdatePlatformSettingsRequest(Map<String, Object> values) {
    }
}
