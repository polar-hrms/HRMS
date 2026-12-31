package com.polar.hrms.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

/**
 * Custom business counters. Registration is eager so dashboards see the four
 * primary counters before the first event.
 */
@Component
public class HrmsMetrics {

    public static final String CHECK_INS = "attendance_check_ins_total";
    public static final String CHECK_OUTS = "attendance_check_outs_total";
    public static final String LEAVE_APPROVED = "leave_requests_approved_total";
    public static final String LEAVE_REJECTED = "leave_requests_rejected_total";
    public static final String JOB_RUNS = "scheduled_job_runs_total";

    private final MeterRegistry registry;
    private final Counter checkIns;
    private final Counter checkOuts;
    private final Counter leaveApproved;
    private final Counter leaveRejected;

    public HrmsMetrics(MeterRegistry registry) {
        this.registry = registry;
        this.checkIns = registry.counter(CHECK_INS);
        this.checkOuts = registry.counter(CHECK_OUTS);
        this.leaveApproved = registry.counter(LEAVE_APPROVED);
        this.leaveRejected = registry.counter(LEAVE_REJECTED);
    }

    public void checkIn() {
        checkIns.increment();
    }

    public void checkOut() {
        checkOuts.increment();
    }

    public void leaveApproved() {
        leaveApproved.increment();
    }

    public void leaveRejected() {
        leaveRejected.increment();
    }

    public void jobRun(String job, String status) {
        registry.counter(JOB_RUNS, "job", job, "status", status).increment();
    }
}
