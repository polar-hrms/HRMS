# HRMS
Polar HRMS is a modern, secure, multi-tenant SaaS HR platform for Indian businesses. Built on React, Java Spring Boot and PostgreSQL, it centralizes employee records, org structures, attendance, leave and shifts—with isolated tenants, role-based access and configurable policies for simple, scalable HR operations.


# POLAR HRMS
## Product Requirements, Technical Architecture & Development Guide

**Project:** Polar HRMS  
**Organization:** Polar  
**Product Type:** Multi-Tenant SaaS HR Management Platform  
**Target Market:** India  
**Development Approach:** Modular Monolith  
**Document Version:** 1.0  
**Status:** Initial Development Specification

---

# 1. PROJECT OVERVIEW

## 1.1 Introduction

Polar HRMS is a multi-tenant SaaS Human Resource Management System designed for Indian businesses.

The platform will provide essential HR management capabilities through a centralized web application.

The initial product will focus on:

1. Basic SaaS Platform Foundation
2. Core HR / Employee Management
3. Attendance Management
4. Leave Management
5. Shift Management

The objective is to build a stable, secure, maintainable and easy-to-use HRMS without introducing unnecessary enterprise features.

## 1.2 Product Principles

- Simplicity over unnecessary complexity.
- Security from the beginning.
- Strict tenant-level data isolation.
- Indian business requirements as the primary focus.
- Configurable HR policies instead of hardcoded rules.
- Reliable attendance and leave calculations.
- Clean and maintainable architecture.
- Responsive user interface.
- API-first backend development.
- No premature microservices architecture.

## 1.3 Initial Product Boundaries

The first release will NOT include:

- Payroll processing.
- Salary calculations.
- Recruitment and applicant tracking.
- Performance management.
- Employee appraisal.
- Expense management.
- Asset management.
- Project management.
- Biometric hardware integrations.
- AI-based HR features.
- Advanced business intelligence.

These features must not be introduced into the initial development scope.

---

# 2. TECHNOLOGY STACK

## 2.1 Frontend

- React 18+
- TypeScript
- Vite
- Tailwind CSS
- React Router
- TanStack Query
- React Hook Form
- Zod
- Axios

Responsibilities:

- SaaS onboarding interface.
- Tenant administration dashboard.
- Employee self-service dashboard.
- HR management screens.
- Attendance interface.
- Leave application and approval interface.
- Shift management interface.
- API communication.
- Form validation and error handling.

## 2.2 Backend

- Java 21 LTS
- Spring Boot 3.x
- Spring Web
- Spring Security
- Spring Data JPA
- Hibernate
- Jakarta Validation
- Spring Boot Actuator
- Springdoc OpenAPI

Responsibilities:

- Authentication and authorization.
- Tenant management.
- Employee management.
- Attendance processing.
- Leave policy and balance calculations.
- Shift assignments.
- Data validation.
- Business rules.
- Audit logging.
- Database transactions.

## 2.3 Database

PostgreSQL.

Use Docker Compose exclusively for running PostgreSQL during the initial development environment.

The frontend and Spring Boot backend will run directly in their respective development environments.

Database requirements:

- Persistent storage.
- Database constraints.
- Foreign keys.
- Indexed tenant identifiers.
- Transactional operations.
- Proper date and time handling.
- Database migrations.
- Backup and restore capability.

## 2.4 Development Tools

- Git
- GitHub
- IntelliJ IDEA or VS Code
- Node.js 22
- Java 21
- Maven
- Docker Engine / Docker Desktop
- PostgreSQL client
- Postman or Bruno

---

# 3. SYSTEM ARCHITECTURE

## 3.1 Architecture Decision

Use a Modular Monolith.

The entire backend will run as one Spring Boot application.

Each business domain must have its own package, service layer, controller and repository.

Do not create separate microservices.

## 3.2 Application Architecture

Frontend:
React + TypeScript + Vite

Backend:
Spring Boot REST API

Database:
PostgreSQL

Infrastructure:
Docker Compose for PostgreSQL only.

Communication:
HTTPS REST APIs using JSON.

## 3.3 Backend Modules

1. Platform Module
2. Authentication Module
3. Tenant Module
4. Organization Module
5. Core HR Module
6. Attendance Module
7. Leave Module
8. Shift Module
9. Audit Module
10. Shared/Common Module

Each module must maintain clear ownership of its business logic.

Avoid circular dependencies between modules.

---

# 4. MULTI-TENANT SAAS FOUNDATION

This is the most important part of the platform.

Polar HRMS must support multiple independent organizations using the same application.

Each organization is called a Tenant.

Example:

- Organization A: ABC Technologies
- Organization B: XYZ Enterprises
- Organization C: Demo Solutions

All three organizations use the same application but must never access each other's business data.

## 4.1 Tenant Architecture

For the initial release, use:

**Shared PostgreSQL Database + Shared Schema + Tenant ID Isolation.**

Every tenant-owned business table must contain a tenant_id column.

Example:

employees:
- id
- tenant_id
- employee_code
- first_name
- last_name
- email
- department_id
- designation_id
- employment_status
- created_at
- updated_at

The tenant_id must be mandatory for tenant-owned records.

## 4.2 Tenant Isolation Rules

1. Every authenticated tenant user must have a valid tenant context.
2. Tenant identity must be established from the authenticated server-side identity, not trusted from request input.
3. Every tenant-owned query must be scoped to the authenticated tenant.
4. Every create operation must assign the authenticated tenant ID.
5. Update and delete operations must validate tenant ownership.
6. Cross-tenant record access must return an appropriate not-found or authorization response.
7. Background jobs must explicitly establish tenant context.
8. Cache keys must include tenant identity.
9. File storage, if introduced later, must be tenant-scoped.
10. Tests must verify cross-tenant isolation.

Use composite database constraints and indexes involving tenant_id wherever appropriate.

Consider PostgreSQL Row-Level Security as an additional defence-in-depth mechanism. Do not rely exclusively on application-level filtering.

## 4.3 Tenant Registration

Public SaaS onboarding should support:

1. Organization registration.
2. Organization name.
3. Organization email.
4. Contact person.
5. Contact number.
6. Organization-specific identifier/slug.
7. Password creation.
8. Email verification.
9. Tenant provisioning.
10. Initial Tenant Administrator creation.

The initial administrator must belong to the newly created tenant.

Tenant provisioning and administrator creation must happen transactionally.

Do not allow an organization to register another organization using an existing tenant slug.

Email verification is required in production. In non-production profiles it is controlled by `app.email.verification-required` (`EMAIL_VERIFICATION_REQUIRED`), which defaults to `false` in `dev` so registration marks the initial administrator verified and skips the verification email; set it to `true` to exercise the verification flow.

## 4.4 Platform Administration

The Polar Platform Administrator must be separate from tenant administrators.

Platform Administrator capabilities:

- View registered tenants.
- View tenant status.
- Activate tenants.
- Suspend tenants.
- View basic platform statistics.
- Manage basic platform configuration.

Platform administrators must not automatically receive access to tenant employee records.

Sensitive tenant access must never be provided through unrestricted platform administrator permissions.

---

# 5. AUTHENTICATION AND ROLE MANAGEMENT

## 5.1 Authentication

Implement:

- Email and password login.
- Secure password hashing using BCrypt or Argon2.
- JWT access tokens.
- Refresh token rotation.
- Logout and refresh-token revocation.
- Email verification.
- Password reset.
- Login failure handling.
- Account activation and suspension.

Use secure, HttpOnly, Secure and appropriate SameSite cookie settings for refresh tokens where the deployment architecture permits.

Never store plaintext passwords or refresh tokens.

## 5.2 Initial User Roles

### Platform Level

- PLATFORM_ADMIN

### Tenant Level

- TENANT_ADMIN
- HR_ADMIN
- MANAGER
- EMPLOYEE

## 5.3 Role Permissions

PLATFORM_ADMIN:
- Platform-level administration.
- Tenant lifecycle management.

TENANT_ADMIN:
- Manage organization settings.
- Manage users and HR administrators.
- Access all permitted tenant HR modules.

HR_ADMIN:
- Manage employees.
- Manage departments and designations.
- Manage attendance.
- Manage leave policies.
- Manage shifts.

MANAGER:
- View authorized team members.
- Approve or reject assigned leave requests.
- Review team attendance.

EMPLOYEE:
- View own profile.
- View own attendance.
- Apply for leave.
- View leave balances.
- View assigned shift.

Implement permission checks on the backend. Hiding buttons in React is not authorization.

---

# 6. ORGANIZATION MANAGEMENT

Each tenant must be able to configure its organization.

## 6.1 Organization Profile

Fields:

- Organization name.
- Legal name.
- Organization logo.
- Business email.
- Contact number.
- Website.
- Address.
- State.
- City.
- PIN code.
- Country.
- Time zone.
- Date format.
- Financial year start.
- Default working days.

India must be the default country.

Default time zone:
Asia/Kolkata.

## 6.2 Organizational Structure

Support:

- Departments.
- Designations.
- Reporting managers.
- Employment types.
- Employment statuses.
- Branches / Work Locations.

These should be simple master-data modules.

Avoid building complicated organizational hierarchy engines in the first release.

---

# 7. CORE HR MODULE

## 7.1 Employee Management

This is the primary HR module.

HR administrators must be able to:

- Create employees.
- Edit employee information.
- View employee profiles.
- Search employees.
- Filter employees.
- Activate employees.
- Deactivate employees.
- Manage employee departments.
- Assign designations.
- Assign managers.
- Assign work locations.
- Assign joining dates.
- Manage employee documents metadata.

## 7.2 Employee Information

### Personal Information

- First name.
- Middle name.
- Last name.
- Date of birth.
- Gender (optional where appropriate).
- Personal email.
- Contact number.
- Address.
- Emergency contact.

### Employment Information

- Employee code.
- Official email.
- Date of joining.
- Department.
- Designation.
- Reporting manager.
- Employment type.
- Work location.
- Employment status.

### Additional Information

- Qualification (optional).
- Work experience (optional).
- Profile photograph (optional).

Collect only information necessary for the product's stated HR purposes.

Aadhaar, PAN, bank information and other highly sensitive identifiers are outside the initial scope.

### Scope Amendments (owner decisions, 2026-12-25)

- Platform operator MFA is required by default (`APP_PLATFORM_MFA_REQUIRED=true`); a first-time platform operator must enroll an authenticator app before opening the platform console. Setting the flag to `false` is an owner-approved exception recorded once as `PLATFORM_MFA_OPTIONAL` in the platform audit log.
- Bank and statutory identifier fields (for example Aadhaar/PAN) are optional, encrypted at rest, masked in API responses and readable only by authorised HR roles (GAP-M4-10).
- Job grades, cost centres and positions are optional organisation reference data beyond the 1.0 scope. They are not linked to employees or payroll (GAP-M3-05).
- Trial length comes from the plan `trial_days`. The server checks expiry on every request; an expired trial with no `ACTIVE` subscription locks the tenant. No tenant data is deleted while locked. Login, logout, account security, notifications, announcements, viewing/requesting a plan, privacy export and erasure rights stay available.
- A locked tenant admin chooses a paid plan and sends a request. Platform Owner/Billing activate it after offline payment; there is no payment gateway, invoice or GST handling. The Free plan is trial-only and cannot be chosen after expiry.
- **Billing decision (owner decisions, 2026-12-28):** prepaid monthly and annual plans paid through Razorpay Checkout (TEST keys from environment variables only; no automatic debit or e-mandate yet). Offline bank transfer remains: a Billing operator records the reference, date, amount and any TDS. Plan prices exclude GST; default rate 18%; rate, SAC code, supplier legal name, address, GSTIN, state and invoice prefix are platform settings for a CA to confirm. If no supplier GSTIN is set, no tax is charged and the document is not labelled "Tax Invoice". Live payments stay disabled until billing settings are confirmed. Simulated payments are off by default, require `BILLING_SIMULATION_ENABLED=true` and an explicit `BILLING_SIMULATED_SECRET`, and are refused under `prod`; without a gateway or simulation, tenants pay only by offline bank transfer recorded by the platform. Upgrades are pro-rated and immediate; downgrades apply at period end. After the paid period: reminders at 7, 3 and 1 days, `PAST_DUE` with 7 days' grace, then the existing `SUBSCRIPTION_REQUIRED` lock, computed on request and not scheduler-dependent. Refunds are Owner or Billing only, with step-up, a reason and a credit note. E-invoicing (IRN) is not built; the CA confirms whether turnover requires it. Invoices and payment records are kept for the statutory period through offboarding, erasure and purge. PADM-018 remains BLOCKED until a real signed counsel review is recorded.

## 7.3 Employee Status

- ACTIVE
- INACTIVE
- ON_NOTICE
- TERMINATED

Employee deactivation must not automatically delete historical attendance, leave or audit records.

## 7.4 Employee Code

Employee codes must be unique within a tenant.

Example:

POL-0001
POL-0002
POL-0003

Allow tenants to configure their employee-code prefix.

---

# 8. ATTENDANCE MANAGEMENT

## 8.1 Objective

Provide a simple and reliable attendance tracking system.

## 8.2 Attendance Features

- Employee check-in.
- Employee check-out.
- Daily attendance records.
- Attendance history.
- Monthly attendance summary.
- HR attendance correction.
- Attendance regularization requests.
- Late arrival identification.
- Early departure identification.
- Half-day identification.
- Absent-day identification.
- Holiday identification.
- Weekly-off identification.

## 8.3 Attendance Methods

Initial release:

1. Employee self-service check-in/check-out.
2. HR administrator attendance entry.
3. HR administrator attendance correction.

Do not implement biometric devices, GPS tracking or facial recognition initially.

## 8.4 Attendance Status

- PRESENT
- ABSENT
- HALF_DAY
- WEEKLY_OFF
- HOLIDAY
- ON_LEAVE
- WORK_FROM_HOME
- NOT_MARKED

## 8.5 Attendance Calculation

Attendance calculations must consider:

- Assigned shift.
- Shift start time.
- Shift end time.
- Grace period.
- Late arrival.
- Early departure.
- Total working duration.
- Break duration.
- Overnight shifts.
- Weekly offs.
- Holidays.
- Approved leave.

Use configurable tenant attendance policies.

Never hardcode a universal working-hour threshold for all organizations.

## 8.6 Attendance Regularization

Employees can request attendance corrections.

Example:

An employee forgets to check out.

The employee submits a correction request with:

- Attendance date.
- Requested check-in.
- Requested check-out.
- Reason.

HR or an authorized manager reviews the request.

Upon approval, update the attendance record while retaining the original values and audit history.

## 8.7 Attendance Locking

Implement a basic attendance period lock.

Once HR finalizes a month, ordinary employees cannot modify historical attendance.

Only authorized administrators may reopen or correct locked periods, with audit records.

---

# 9. LEAVE MANAGEMENT

## 9.1 Objective

Provide a simple leave application, balance and approval system.

## 9.2 Initial Leave Types

Support configurable leave types, such as:

- Casual Leave.
- Sick Leave.
- Earned Leave.
- Privilege Leave.
- Unpaid Leave.
- Compensatory Off.

These are examples, not universal statutory entitlements.

Each tenant must configure applicable leave categories according to its establishment, employee categories and applicable law.

## 9.3 Leave Policy Configuration

HR administrators can configure:

- Leave name.
- Leave code.
- Paid or unpaid classification.
- Annual entitlement.
- Accrual frequency.
- Carry-forward rules.
- Maximum carry-forward.
- Maximum consecutive days.
- Half-day availability.
- Applicable employee categories.
- Applicable locations.
- Effective date.
- Active/inactive status.

Avoid hardcoding leave entitlements.

## 9.4 Leave Application

Employees can:

- View leave balances.
- Apply for leave.
- Select leave type.
- Select start date.
- Select end date.
- Select full-day or half-day.
- Enter reason.
- View application status.
- Cancel eligible pending requests.

## 9.5 Leave Approval

Approval workflow:

Employee → Assigned Manager → HR (where configured).

For the initial release, support one manager approval stage and an optional HR approval stage.

Status:

- PENDING
- APPROVED
- REJECTED
- CANCELLED

## 9.6 Leave Balance

Maintain a proper leave ledger.

Example:

Opening balance: 12 days
Accrued: 2 days
Approved leave: 3 days
Available balance: 11 days

Do not calculate leave balances using only a manually edited numeric field.

Use transactional leave ledger entries.

Approved leave must affect attendance appropriately.

Prevent duplicate deductions, negative balances where prohibited, overlapping approved leave and invalid date ranges.

---

# 10. SHIFT MANAGEMENT

## 10.1 Objective

Allow organizations to define working shifts and assign them to employees.

## 10.2 Shift Configuration

Fields:

- Shift name.
- Shift code.
- Start time.
- End time.
- Break duration.
- Grace period.
- Working days.
- Weekly offs.
- Applicable location.
- Active status.

Example:

General Shift:
09:00 AM - 06:00 PM

Morning Shift:
06:00 AM - 02:00 PM

Night Shift:
10:00 PM - 06:00 AM

## 10.3 Shift Assignment

HR administrators can:

- Assign a shift to an employee.
- Change an employee's shift.
- Set shift effective dates.
- View current assignments.
- View historical assignments.

## 10.4 Shift Rules

- Support overnight shifts.
- Support effective-dated assignments.
- Validate overlapping assignments.
- Consider assigned shifts during attendance calculations.
- Respect employee work locations.
- Preserve historical shift assignments.

Shift changes must not silently rewrite previously calculated attendance.

---

# 11. DASHBOARD

## 11.1 Tenant Admin Dashboard

Display:

- Total employees.
- Active employees.
- Present today.
- Absent today.
- Employees on leave.
- Pending leave approvals.
- Attendance summary.
- Upcoming holidays.
- Recent HR activities.

## 11.2 Employee Dashboard

Display:

- Employee profile summary.
- Today's shift.
- Check-in/check-out status.
- Monthly attendance.
- Leave balances.
- Pending leave requests.
- Recent leave history.

## 11.3 Manager Dashboard

Display:

- Team size.
- Team attendance.
- Pending approvals.
- Team leave calendar.
- Assigned team members.

All dashboard statistics must be tenant-scoped and permission-aware.

---

# 12. INDIAN MARKET REQUIREMENTS

Polar HRMS is intended for the Indian market.

Indian compliance must be considered from the initial database and policy architecture.

## 12.1 Localization

Defaults:

- Country: India.
- Currency: INR.
- Time zone: Asia/Kolkata.
- Date format: DD-MM-YYYY.
- Week start: Monday (configurable).
- Language: English initially.

Support Indian mobile number validation, PIN codes and Indian state/UT master data.

## 12.2 Working Hours and Attendance

Provide configurable controls for:

- Daily working schedules.
- Weekly working days.
- Weekly rest days.
- Overtime identification.
- Night shifts.
- Rest intervals.
- Attendance records.
- Holiday calendars.
- Work location.

Do not treat a generic default shift as legally compliant for every Indian establishment.

## 12.3 Leave and Holidays

Support state-specific and establishment-specific holiday calendars.

Allow separate holiday configurations for branches.

Provide configurable leave entitlements, carry-forward, accrual and eligibility.

Do not assume every organization or employee category has identical leave entitlements.

## 12.4 Indian Labour Compliance

The platform must be designed with the four Indian Labour Codes in mind:

1. Code on Wages, 2019.
2. Industrial Relations Code, 2020.
3. Code on Social Security, 2020.
4. Occupational Safety, Health and Working Conditions Code, 2020.

The Codes came into effect on 21 November 2025. Central Rules were notified on 8 May 2026, while relevant state-level rules and transition requirements must also be considered.

The application must therefore use configurable rules based on:

- State/UT.
- Establishment type.
- Employee category.
- Applicable working conditions.
- Effective date.
- Applicable exemptions.

The initial release is an HR operations system, not a statutory compliance certification engine.

Before production use, validate policy configurations against the applicable central and state rules with qualified Indian labour-law professionals.

## 12.5 Data Protection

Design the platform with the Digital Personal Data Protection Act, 2023 and applicable DPDP Rules, 2025 in mind.

Implement:

- Purpose-based personal data collection.
- Appropriate notices.
- Access restrictions.
- Data accuracy controls.
- Secure storage.
- Data retention configuration.
- Audit trails.
- Data export capability.
- Secure deletion workflows where legally permissible.
- Personal data breach response procedures.

Do not assume that a privacy policy alone establishes compliance.

---

# 13. DATABASE DESIGN

Use PostgreSQL with Flyway migrations.

All tables must have proper primary keys, foreign keys, indexes and constraints.

Use UUID primary keys for major business entities.

Use TIMESTAMPTZ for audit timestamps and carefully distinguish date-only fields from timestamps.

## 13.1 Platform Tables

- platform_users
- tenants
- tenant_subscriptions
- tenant_settings

## 13.2 Authentication Tables

- users
- roles
- permissions
- user_roles
- role_permissions
- refresh_tokens
- email_verification_tokens
- password_reset_tokens

## 13.3 Organization Tables

- organizations
- branches
- departments
- designations
- employment_types
- work_locations

## 13.4 Core HR Tables

- employees
- employee_addresses
- employee_contacts
- employee_documents

## 13.5 Attendance Tables

- attendance_records
- attendance_regularization_requests
- attendance_policies
- attendance_period_locks

## 13.6 Leave Tables

- leave_types
- leave_policies
- leave_balances
- leave_ledger
- leave_requests
- leave_approvals

## 13.7 Shift Tables

- shifts
- shift_assignments
- shift_working_days

## 13.8 Common Tables

- holidays
- audit_logs
- notifications

## 13.9 Database Standards

Every tenant-owned table must have tenant_id.

Important constraints:

- Unique tenant slug.
- Unique employee code per tenant.
- Unique employee official email per tenant, where applicable.
- Unique attendance record per employee per attendance date.
- Valid foreign key relationships.
- Valid leave date ranges.
- Valid shift assignment periods.
- Non-negative balances where policy requires them.

Use composite foreign keys where necessary to prevent references between records belonging to different tenants.

Never allow tenant data isolation to depend solely on frontend filtering.

---

# 14. BACKEND PROJECT STRUCTURE

Recommended structure:

backend/
  src/
    main/
      java/
        com/
          polar/
            HRMS/
              PolarHRMSApplication.java

              config/
              common/
              security/
              exception/

              platform/
              auth/
              tenant/
              organization/
              corehr/
              attendance/
              leave/
              shift/
              audit/

      resources/
        application.yml
        application-dev.yml
        db/
          migration/

    test/
      java/
        com/
          polar/
            HRMS/

  pom.xml

Each module should use a consistent internal structure:

module/
  controller/
  service/
  repository/
  entity/
  dto/
  mapper/
  validation/

Keep controllers thin.

Business logic belongs in service classes.

Use DTOs for API requests and responses.

Never expose JPA entities directly through public APIs.

---

# 15. FRONTEND PROJECT STRUCTURE

frontend/
  src/
    app/
    assets/
    components/
    layouts/
    routes/
    services/
    hooks/
    utils/
    types/

    modules/
      auth/
      dashboard/
      organization/
      employees/
      attendance/
      leave/
      shifts/
      settings/

    styles/

  public/
  package.json
  vite.config.ts
  tsconfig.json

## Frontend Standards

- TypeScript strict mode.
- Reusable UI components.
- Compact enterprise density through the shared Tailwind scale and tokens in `docs/DESIGN_SYSTEM.md` (recalibrated so 100% browser zoom matches the prior compact pass at ~90% browser zoom; the sidebar brand header shows the logo only with no tenant name, followed by a centered iconized tenant date and live `hh:mm:ss AM/PM` clock ticking every second, the collapsed sidebar shows the centered icon with a non-wrapping `DD-MM-YY` / `hh:mm:ss` / `AM`/`PM` live clock, and the header uses a Lucide `Menu` three-bar collapse/expand toggle).
- Tenant Admin / HR Manager dashboard uses a top section with a main column plus a 288px right rail from `xl` (see `docs/DESIGN_SYSTEM.md` §6.1), with a content-height Welcome banner, five KPI cards directly below it, a bounded right rail that ends at the Employee Trend + Employee Status row, a full-width lower widget grid, and backend-driven data only.
- Dashboard widgets (see `docs/DESIGN_SYSTEM.md` §6.4): `Attendance Today` shows eight equal compact semantic-icon tiles and a real `X of Y Accounted` summary; `Attendance Trend – Last 7 Days` uses y-axis ticks, horizontal gridlines and a right-side vertical legend limited to the four backend trend fields; `Leave by Type – This Month` uses a donut with the approved-day total in the centre and a right-side legend with days, percentage and request count.
- Responsive layouts.
- Centralized API client.
- Centralized error handling.
- Protected routes.
- Permission-based navigation.
- Form validation.
- Loading states.
- Empty states.
- Error states.
- Confirmation before destructive actions.

Build a clean and professional SaaS dashboard.

Avoid unnecessary animations and complicated UI interactions.

---

# 16. REST API DESIGN

Base path:

/api/v1

## Authentication

POST /api/v1/auth/register

POST /api/v1/auth/login

POST /api/v1/auth/refresh

POST /api/v1/auth/logout

POST /api/v1/auth/verify-email

POST /api/v1/auth/forgot-password

POST /api/v1/auth/reset-password

## Tenant

GET /api/v1/tenant/profile

PUT /api/v1/tenant/profile

GET /api/v1/tenant/settings

PUT /api/v1/tenant/settings

## Organization

GET /api/v1/departments

POST /api/v1/departments

GET /api/v1/designations

POST /api/v1/designations

GET /api/v1/branches

POST /api/v1/branches

## Employees

GET /api/v1/employees

POST /api/v1/employees

GET /api/v1/employees/{id}

PUT /api/v1/employees/{id}

PATCH /api/v1/employees/{id}/status

## Attendance

POST /api/v1/attendance/check-in

POST /api/v1/attendance/check-out

GET /api/v1/attendance/me

GET /api/v1/attendance

POST /api/v1/attendance/regularization

GET /api/v1/attendance/summary

## Leave

GET /api/v1/leave/types

POST /api/v1/leave/requests

GET /api/v1/leave/requests

GET /api/v1/leave/balances

POST /api/v1/leave/requests/{id}/approve

POST /api/v1/leave/requests/{id}/reject

POST /api/v1/leave/requests/{id}/cancel

## Shifts

GET /api/v1/shifts

POST /api/v1/shifts

PUT /api/v1/shifts/{id}

POST /api/v1/shifts/assignments

GET /api/v1/shifts/assignments

These endpoints are the initial API contract proposal. Final request and response schemas must be documented through OpenAPI.

Use pagination, filtering and sorting for collection endpoints.

Use consistent HTTP status codes and structured error responses.

---

# 17. SECURITY REQUIREMENTS

Security is mandatory from the first development phase.

Implement:

1. Secure password hashing.
2. JWT validation.
3. Refresh token rotation.
4. Role-based authorization.
5. Tenant-level data isolation.
6. Input validation.
7. SQL injection protection.
8. CORS restrictions.
9. Rate limiting for authentication endpoints.
10. Secure error handling.
11. Audit logging.
12. Secure session management.
13. Secrets outside source control.
14. Database least-privilege access.
15. Secure production HTTPS configuration.

Never trust tenant_id, role_id, user_id or employee_id provided by the frontend without validating them against the authenticated identity and authorized context.

Avoid logging passwords, tokens, personal identifiers or sensitive employee data.

---

# 18. AUDIT LOGGING

Important actions must be recorded.

Examples:

- Tenant created.
- User created.
- Employee created.
- Employee updated.
- Employee deactivated.
- Attendance corrected.
- Leave approved.
- Leave rejected.
- Shift assigned.
- Organization settings changed.
- Role or permission changed.

Audit fields:

- id
- tenant_id (nullable for platform events)
- actor_user_id
- action
- entity_type
- entity_id
- timestamp
- request/correlation ID
- safe metadata

Audit history must not be editable through ordinary tenant interfaces.

Avoid storing unnecessary sensitive data in audit metadata.

---

# 19. DOCKER DATABASE CONFIGURATION

Use Docker Compose for PostgreSQL only.

Example docker-compose.yml:

name: polar-hrms

services:
  postgres:
    image: postgres:17
    container_name: polar-hrms-postgres
    restart: unless-stopped
    environment:
      POSTGRES_DB: polar_hrms
      POSTGRES_USER: polar_app
      POSTGRES_PASSWORD: ${DB_PASSWORD}
    ports:
      - "127.0.0.1:${DB_PORT:-5440}:5432"
    volumes:
      - polar_hrms_pgdata:/var/lib/postgresql/data
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U polar_app -d polar_hrms"]
      interval: 10s
      timeout: 5s
      retries: 5

volumes:
  polar_hrms_pgdata:
    name: polar_hrms_pgdata

Keep database credentials in a local .env file.

Never commit .env files.

Pin and update PostgreSQL image versions through a controlled upgrade process.

The application backend and frontend will run outside Docker during initial development.

Production infrastructure can be evaluated separately without changing the initial architecture.

---

# 20. ENVIRONMENT CONFIGURATION

## Backend

Example application-dev.yml configuration:

spring:
  datasource:
    url: jdbc:postgresql://localhost:5440/polar_hrms
    username: ${DB_USERNAME}
    password: ${DB_PASSWORD}

  jpa:
    hibernate:
      ddl-auto: validate
    open-in-view: false

  flyway:
    enabled: true

server:
  port: ${BACKEND_PORT:18080}

Never use Hibernate schema auto-update in production.

Use Flyway for all database schema changes.

## Frontend

VITE_API_BASE_URL=http://localhost:18080/api/v1

Frontend environment variables must never contain database passwords, JWT signing secrets or other backend secrets.

---

# 21. DEVELOPMENT ROADMAP

Development must follow the sequence below.

Do not develop all modules simultaneously.

## Phase 1 — Project Foundation

Deliverables:

- Git repository.
- React/Vite frontend.
- Spring Boot backend.
- PostgreSQL Docker configuration.
- Database connection.
- Flyway integration.
- Health check API.
- Basic frontend layout.
- Global exception handling.
- Initial project documentation.

Acceptance criteria:

- Frontend runs successfully.
- Backend starts successfully.
- PostgreSQL is accessible.
- Database migrations execute.
- Backend health endpoint responds.
- No unnecessary business modules are introduced.

## Phase 2 — SaaS Multi-Tenant Foundation

Deliverables:

- Tenant registration.
- Tenant provisioning.
- Tenant database model.
- Tenant administrator creation.
- Tenant context resolution.
- Tenant isolation.
- Platform administrator.
- Tenant status management.

Acceptance criteria:

- Multiple organizations can register.
- Each organization gets its own tenant.
- Tenant users cannot access another tenant.
- Platform administrator cannot access tenant records without explicitly authorized functionality.
- Cross-tenant isolation tests pass.

## Phase 3 — Authentication and Authorization

Deliverables:

- Login.
- Logout.
- JWT access tokens.
- Refresh token rotation.
- Password hashing.
- Role management.
- Permission checks.
- Email verification.
- Password recovery.

Acceptance criteria:

- Unauthorized requests are rejected.
- Expired tokens are handled.
- Revoked refresh tokens cannot be reused.
- Roles are enforced on backend endpoints.
- Tenant context is securely resolved.

## Phase 4 — Organization and Core HR

Deliverables:

- Organization profile.
- Departments.
- Designations.
- Branches.
- Work locations.
- Employee creation.
- Employee profile.
- Employee listing.
- Employee search.
- Employee status management.
- Reporting managers.

Acceptance criteria:

- HR can manage employees.
- Employee codes are unique per tenant.
- Employee records are isolated.
- Employee history is retained.
- Role permissions work correctly.

## Phase 5 — Shift Management

Deliverables:

- Shift creation.
- Shift configuration.
- Working days.
- Weekly offs.
- Grace period.
- Break duration.
- Shift assignment.
- Effective-date management.
- Overnight shift support.

Acceptance criteria:

- HR can create shifts.
- Employees can receive shifts.
- Historical assignments are preserved.
- Invalid overlapping assignments are rejected.
- Attendance can identify the correct assigned shift.

## Phase 6 — Attendance Management

Deliverables:

- Check-in.
- Check-out.
- Attendance records.
- Attendance history.
- Monthly summary.
- Late arrival.
- Early departure.
- Attendance correction.
- Regularization requests.
- Attendance period locking.

Acceptance criteria:

- Duplicate check-ins are prevented.
- Invalid check-outs are prevented.
- Working duration is correctly calculated.
- Overnight shifts are supported.
- Attendance correction requires authorization.
- Historical records are retained.
- Attendance calculations respect tenant policies.

## Phase 7 — Leave Management

Deliverables:

- Leave types.
- Leave policies.
- Leave entitlement.
- Leave balances.
- Leave ledger.
- Leave application.
- Leave approval.
- Leave rejection.
- Leave cancellation.
- Leave history.
- Holiday calendar.

Acceptance criteria:

- Employees can apply for leave.
- Managers can approve assigned requests.
- Leave balances update transactionally.
- Duplicate deductions are prevented.
- Overlapping approved leave is prevented.
- Approved leave is reflected in attendance.
- Policy changes do not silently rewrite historical transactions.

## Phase 8 — Dashboards and Final Integration

Deliverables:

- Tenant admin dashboard.
- HR dashboard.
- Manager dashboard.
- Employee dashboard.
- Attendance summaries.
- Leave summaries.
- Pending approvals.
- Upcoming holidays.
- Recent activity.

Acceptance criteria:

- All dashboard statistics are tenant-scoped.
- Data respects role permissions.
- All modules work together.
- Dashboard data is accurate.
- Responsive UI is functional.

## Phase 9 — Security and Production Readiness

> **Roadmap note (PA-14).** This roadmap covers Phases 1–9 as originally specified. Phases 10–16 and the stabilization work (S0–S4) are delivered and tracked in [Master development document](docs/MASTER_DEVELOPMENT.md).

Deliverables:

- Security testing.
- Tenant isolation testing.
- API validation.
- Database backup procedures.
- Logging.
- Monitoring.
- Production environment configuration.
- Deployment documentation.
- Recovery procedures.

Acceptance criteria:

- No known critical or high-severity security vulnerabilities remain unresolved.
- Tenant isolation tests pass.
- Database recovery is verified.
- Production secrets are protected.
- Application health monitoring works.
- All essential workflows pass end-to-end tests.

---

# 22. TESTING STRATEGY

## Backend

Use:

- JUnit 5.
- Mockito.
- Spring Boot Test.
- Testcontainers.

Test:

- Service logic.
- Repository queries.
- Authentication.
- Authorization.
- Tenant isolation.
- Employee CRUD.
- Attendance calculations.
- Overnight shifts.
- Leave calculations.
- Leave approvals.
- Shift assignment.
- Audit logging.

## Frontend

Use:

- Vitest.
- React Testing Library.

Test:

- Login.
- Route protection.
- Employee forms.
- Attendance screens.
- Leave application.
- Leave approval.
- Role-based navigation.
- API error handling.

## End-to-End

Use Playwright.

The end-to-end suite refuses to start unless it targets a verified disposable
stack. Start a disposable backend with `DISPOSABLE_STACK=true` on a loopback
port other than 18080, and a frontend on a loopback port other than 15173, then
run with explicit addresses:

```bash
PLAYWRIGHT_DISPOSABLE_STACK=true \
PLAYWRIGHT_API_BASE_URL=http://127.0.0.1:18081/api/v1 \
PLAYWRIGHT_APP_BASE_URL=http://127.0.0.1:15174 \
PLAYWRIGHT_START_WEB_SERVER=false \
npm run test:e2e
```

When you start the disposable frontend manually, set
`VITE_API_BASE_URL` to the same disposable API address (for example
`http://127.0.0.1:18081/api/v1`) so the browser does not call the default dev
backend on port 18080. The Playwright `webServer` passes this variable when it
starts Vite itself.

The global setup rejects the persistent dev backend (port 18080), the dev
frontend (port 15173), non-loopback hosts, and any backend whose `/api/v1/health`
response does not return `"disposable":"true"`. The suite must never run against
the persistent dev database.

Critical user journeys:

1. Register a new tenant.
2. Verify tenant administrator login.
3. Create departments.
4. Create designations.
5. Add employees.
6. Configure shifts.
7. Assign shifts.
8. Mark attendance.
9. Apply for leave.
10. Approve leave.
11. Verify attendance and leave summaries.
12. Verify that another tenant cannot access the records.

---

# 23. INITIAL REPOSITORY STRUCTURE

polar-hrms/
│
├── frontend/
│   ├── src/
│   ├── public/
│   ├── package.json
│   └── vite.config.ts
│
├── backend/
│   ├── src/
│   └── pom.xml
│
├── database/
│   ├── docker-compose.yml
│   └── README.md
│
├── docs/
│   ├── ARCHITECTURE.md
│   ├── DATABASE_DESIGN.md
│   ├── API_DESIGN.md
│   └── SECURITY.md
│
├── .gitignore
├── .env.example
└── README.md

The root README.md must remain the primary project specification.

Supporting documents should contain implementation details only when they become necessary. Do not create duplicate or conflicting product specifications.

---

# 24. DEVELOPMENT RULES

Every development task must follow these rules.

1. Follow this README as the primary development specification.
2. Do not introduce features outside the agreed initial scope.
3. Do not introduce microservices.
4. Do not add payroll.
5. Do not add unnecessary dependencies.
6. Do not hardcode tenant-specific business rules.
7. Do not hardcode Indian leave entitlements or statutory thresholds.
8. Do not trust tenant identifiers supplied by clients.
9. Do not expose database entities directly through APIs.
10. Use DTOs and validation.
11. Use database migrations.
12. Write tests for business-critical logic.
13. Maintain tenant isolation across every module.
14. Preserve historical attendance and leave records.
15. Use transactions for sensitive multi-step operations.
16. Handle errors consistently.
17. Document important architecture decisions.
18. Keep the application easy to maintain.
19. Never store secrets in Git.
20. Do not claim a feature is complete without validation.

## Git Development Rules

- Use feature branches.
- Keep commits focused.
- Never push directly to the main branch.
- Review changes before committing.
- Run relevant tests before merging.
- Never remove existing functionality without approval.
- Update `README.md` and `docs/MASTER_DEVELOPMENT.md` in the same pull request as any behaviour change (PA-14).

---

# 25. INITIAL RELEASE DEFINITION

The first production-ready version of Polar HRMS will be considered complete when the following capabilities work together:

### Platform

- SaaS tenant registration.
- Secure authentication.
- Role-based authorization.
- Tenant isolation.
- Organization settings.

### Core HR

- Department management.
- Designation management.
- Employee management.
- Employee profiles.
- Reporting manager assignment.

### Attendance

- Check-in and check-out.
- Attendance history.
- Monthly attendance summary.
- Attendance correction.

### Leave

- Leave policies.
- Leave application.
- Leave approval.
- Leave balances.
- Leave history.

### Shifts

- Shift creation.
- Shift assignment.
- Working days.
- Weekly offs.
- Overnight shift support.

### Security

- Secure authentication.
- Tenant data isolation.
- Audit logging.
- Input validation.
- Database security.
- Automated testing.

**The first release must do these things reliably before additional modules are considered.**

---

# 26. FINAL ARCHITECTURAL DECISION

Polar HRMS will follow the following fixed initial architecture:

| Layer | Technology |
|---|---|
| Frontend | React 18+ |
| Language | TypeScript |
| Build | Vite |
| Node Runtime | Node.js 22 |
| Backend | Java 21 |
| Framework | Spring Boot |
| API | REST |
| Security | Spring Security + JWT |
| Database | PostgreSQL |
| Database ORM | Hibernate / Spring Data JPA |
| Migration | Flyway |
| Infrastructure | Docker for PostgreSQL only |
| Architecture | Modular Monolith |
| Tenant Strategy | Shared Database / Shared Schema |
| Market | India |
| Product | Multi-Tenant SaaS HRMS |

**Product identity: Polar HRMS**

**Primary objective: Build a simple, secure, reliable and scalable HR management platform for Indian businesses.**

No unnecessary complexity. No premature enterprise features. No scope expansion without a clear business requirement.

---

## Deployment and Operations

- [Deployment guide](docs/DEPLOYMENT.md)
- [Operations runbook](docs/OPERATIONS.md)

---

# 27. PROJECT DOCUMENTATION

This README is the product specification (sections 1–26). Status is tracked only in these documents:

- [Master development document](docs/MASTER_DEVELOPMENT.md): all phases, what was built, what is next
- [Gap audit and fix plan](docs/audit/GAP_AUDIT_AND_FIX_PLAN.md): current gaps, old-report closure ledger and the ordered fix plan
- [API design](docs/API_DESIGN.md), [architecture](docs/ARCHITECTURE.md), [database design](docs/DATABASE_DESIGN.md), [security](docs/SECURITY.md), [deployment](docs/DEPLOYMENT.md), [operations](docs/OPERATIONS.md), [design system](docs/DESIGN_SYSTEM.md)
