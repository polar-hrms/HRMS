package com.polar.hrms.dashboard.service;

/**
 * A dashboard request needs an employee profile, but the authenticated account
 * is not linked to one. The API answers 404 with {@code {"canLink": false}} so
 * the client can offer an account-linking flow instead of a generic error.
 */
public class EmployeeLinkRequiredException extends RuntimeException {

    public EmployeeLinkRequiredException() {
        super("No employee profile is linked to this account");
    }
}
