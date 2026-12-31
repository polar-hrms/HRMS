package com.polar.hrms.scheduler.service;

import java.util.UUID;

/** A job body that runs inside one tenant's transaction. */
public interface TenantJob {

    String name();

    /** Returns the number of business rows processed. */
    int execute(UUID tenantId);
}
