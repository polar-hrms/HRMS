package com.polar.hrms.dashboard.dto;

/**
 * Setup counts for the new-tenant checklist (DASH-005). Each count is one
 * scalar query; the UI marks a step complete when its count is non-zero and
 * hides the checklist once all four are complete.
 */
public record SetupProgress(
        long employees,
        long departments,
        long designations,
        long workLocations,
        long leaveTypes,
        long shifts) {

    public boolean complete() {
        return employees > 0
                && departments > 0
                && designations > 0
                && workLocations > 0
                && leaveTypes > 0
                && shifts > 0;
    }
}
