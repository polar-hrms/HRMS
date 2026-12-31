package com.polar.hrms.scheduler.dto;

import com.polar.hrms.scheduler.entity.JobRun;

import java.time.Instant;
import java.util.UUID;

/**
 * Read model for the HR operations panel (BE-007). One entry per known job,
 * with the tenant's most recent run (or {@code null} if it has never run).
 */
public record JobStatusResponse(
        String jobName,
        String description,
        String schedule,
        LastRun lastRun) {

    public record LastRun(
            UUID jobRunId,
            Instant startedAt,
            Instant finishedAt,
            String status,
            int processedCount,
            String errorMessage) {
    }

    public static LastRun from(JobRun run) {
        return new LastRun(
                run.getJobRunId(),
                run.getStartedAt(),
                run.getFinishedAt(),
                run.getStatus(),
                run.getProcessedCount(),
                run.getErrorMessage());
    }
}
