package com.polar.hrms.privacy.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * GAP-M10-05: configurable notification deadlines for breach incidents.
 * Defaults follow the DPDP operational schedule documented in
 * docs/OPERATIONS.md; legal/owner review can adjust them without a code
 * change (env vars BREACH_BOARD_NOTIFICATION_HOURS and
 * BREACH_DETAILED_REPORT_DAYS).
 */
@Component
@ConfigurationProperties(prefix = "app.privacy.breach")
public class BreachNotificationProperties {

    /**
     * PADM-018: DPDP Rule 7 initial intimation is "without delay" (0 hours).
     * The detailed report is due within 72 hours (3 days). The previous 72-hour
     * board and 30-day detailed values had no official source.
     */
    private int boardNotificationHours = 0;
    private int detailedReportDays = 3;
    private int certInHours = 6;
    private int dpdpDetailedHours = 72;

    public int getBoardNotificationHours() {
        return boardNotificationHours;
    }

    public void setBoardNotificationHours(int boardNotificationHours) {
        this.boardNotificationHours = boardNotificationHours;
    }

    public int getDetailedReportDays() {
        return detailedReportDays;
    }

    public void setDetailedReportDays(int detailedReportDays) {
        this.detailedReportDays = detailedReportDays;
    }

    public int getCertInHours() {
        return certInHours;
    }

    public void setCertInHours(int certInHours) {
        this.certInHours = certInHours;
    }

    public int getDpdpDetailedHours() {
        return dpdpDetailedHours;
    }

    public void setDpdpDetailedHours(int dpdpDetailedHours) {
        this.dpdpDetailedHours = dpdpDetailedHours;
    }
}
