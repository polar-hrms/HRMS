import { lazy, type ComponentType } from 'react'
import { createBrowserRouter, Navigate } from 'react-router-dom'
import { AuthLayout } from '../layouts/AuthLayout'
import { DashboardLayout } from '../layouts/DashboardLayout'
import { ProtectedRoute } from '../auth/ProtectedRoute'
import {
  RequireAnyPermission,
  RequireAnyRole,
  RequirePermission,
  RequireSecurityAccess,
  RequireTenantUser,
} from '../components/RequirePermission'
import { PLATFORM_ROLES } from '../auth/platformRoles'
import {
  PlatformProfileGateway,
  PlatformSecurityGateway,
} from '../components/PlatformRouteGuards'
import { ForgotPasswordPage } from '../modules/auth/ForgotPasswordPage'
import { LoginPage } from '../modules/auth/LoginPage'
import { OnboardingPage } from '../modules/auth/OnboardingPage'
import { RegistrationPage } from '../modules/auth/RegistrationPage'
import { ResetPasswordPage } from '../modules/auth/ResetPasswordPage'
import { VerifyEmailPage } from '../modules/auth/VerifyEmailPage'
import { PlatformMfaSetupPage } from '../modules/auth/PlatformMfaSetupPage'

/**
 * FE-009: every dashboard module page is a separate chunk, loaded on first
 * visit. The Suspense boundary lives in DashboardLayout, so navigating keeps
 * the shell, sidebar and header mounted and only the content area shows the
 * skeleton fallback.
 */
function lazyPage(
  loader: () => Promise<Record<string, unknown>>,
  exportName: string,
) {
  return lazy(() =>
    loader().then((module) => ({ default: module[exportName] as ComponentType })),
  )
}

const DashboardRouter = lazyPage(() => import('../modules/dashboard/DashboardRouter'), 'DashboardRouter')
const HealthPage = lazyPage(() => import('../modules/dashboard/HealthPage'), 'HealthPage')
const PlatformTenantsPage = lazyPage(
  () => import('../modules/platform/PlatformTenantsPage'),
  'PlatformTenantsPage',
)
const GlobalMastersPage = lazyPage(
  () => import('../modules/platform/GlobalMastersPage'),
  'GlobalMastersPage',
)
const PlatformTenantDetailPage = lazyPage(
  () => import('../modules/platform/PlatformTenantDetailPage'),
  'PlatformTenantDetailPage',
)
const PlatformSettingsPage = lazyPage(
  () => import('../modules/platform/PlatformSettingsPage'),
  'PlatformSettingsPage',
)
const PlatformBillingPage = lazyPage(
  () => import('../modules/platform/PlatformBillingPage'),
  'PlatformBillingPage',
)
const PlatformFeaturesPage = lazyPage(
  () => import('../modules/platform/PlatformFeaturesPage'),
  'PlatformFeaturesPage',
)
const PlatformCompliancePage = lazyPage(
  () => import('../modules/platform/PlatformCompliancePage'),
  'PlatformCompliancePage',
)
const PlatformSupportPage = lazyPage(
  () => import('../modules/platform/PlatformSupportPage'),
  'PlatformSupportPage',
)

const SubscriptionPlansPage = lazyPage(
  () => import('../modules/platform/SubscriptionPlansPage'),
  'SubscriptionPlansPage',
)
const NotificationTemplatesPage = lazyPage(
  () => import('../modules/platform/NotificationTemplatesPage'),
  'NotificationTemplatesPage',
)
const WorkflowTemplatesPage = lazyPage(
  () => import('../modules/platform/WorkflowTemplatesPage'),
  'WorkflowTemplatesPage',
)
const SubscriptionPage = lazyPage(
  () => import('../modules/settings/SubscriptionPage'),
  'SubscriptionPage',
)
const TenantBillingPage = lazyPage(
  () => import('../modules/billing/TenantBillingPage'),
  'TenantBillingPage',
)
const TenantNotificationTemplatesPage = lazyPage(
  () => import('../modules/settings/TenantNotificationTemplatesPage'),
  'TenantNotificationTemplatesPage',
)
const RolesPage = lazyPage(() => import('../modules/settings/RolesPage'), 'RolesPage')
const SecuritySettingsPage = lazyPage(
  () => import('../modules/settings/SecuritySettingsPage'),
  'SecuritySettingsPage',
)
const AuditLogPage = lazyPage(() => import('../modules/audit/AuditLogPage'), 'AuditLogPage')
const ReportsPage = lazyPage(() => import('../modules/reports/ReportsPage'), 'ReportsPage')
const NotificationsPage = lazyPage(
  () => import('../modules/notifications/NotificationsPage'),
  'NotificationsPage',
)
const TenantAnnouncementsPage = lazyPage(
  () => import('../modules/announcements/TenantAnnouncementsPage'),
  'TenantAnnouncementsPage',
)
const PlatformAuditPage = lazyPage(() => import('../modules/audit/AuditLogPage'), 'PlatformAuditPage')
const OperationsPage = lazyPage(() => import('../modules/operations/OperationsPage'), 'OperationsPage')
const OrgProfilePage = lazyPage(() => import('../modules/org/OrgProfilePage'), 'OrgProfilePage')
const OrgStructurePage = lazyPage(
  () => import('../modules/org/OrgStructurePage'),
  'OrgStructurePage'
)
const OrgChartPage = lazyPage(
  () => import('../modules/org/OrgChartPage'),
  'OrgChartPage'
)
const DepartmentsPage = lazyPage(() => import('../modules/org/DepartmentsPage'), 'DepartmentsPage')
const DesignationsPage = lazyPage(() => import('../modules/org/DesignationsPage'), 'DesignationsPage')
const BranchesPage = lazyPage(() => import('../modules/org/BranchesPage'), 'BranchesPage')
const WorkLocationsPage = lazyPage(() => import('../modules/org/WorkLocationsPage'), 'WorkLocationsPage')
const EmploymentTypesPage = lazyPage(
  () => import('../modules/org/EmploymentTypesPage'),
  'EmploymentTypesPage',
)
const EmployeesPage = lazyPage(() => import('../modules/employees/EmployeesPage'), 'EmployeesPage')
const EmployeeFormPage = lazyPage(
  () => import('../modules/employees/EmployeeFormPage'),
  'EmployeeFormPage',
)
const EmployeeDetailPage = lazyPage(
  () => import('../modules/employees/EmployeeDetailPage'),
  'EmployeeDetailPage',
)
const EmployeeImportPage = lazyPage(
  () => import('../modules/employees/EmployeeImportPage'),
  'EmployeeImportPage',
)
const MyProfilePage = lazyPage(() => import('../modules/employees/MyProfilePage'), 'MyProfilePage')
const PlatformAccountPage = lazyPage(
  () => import('../modules/settings/PlatformAccountPage'),
  'PlatformAccountPage',
)
const PrivacyNoticePage = lazyPage(
  () => import('../modules/privacy/PrivacyNoticePage'),
  'PrivacyNoticePage',
)
const ErasureRequestsPage = lazyPage(
  () => import('../modules/privacy/ErasureRequestsPage'),
  'ErasureRequestsPage',
)
const RetentionSettingsPage = lazyPage(
  () => import('../modules/privacy/RetentionSettingsPage'),
  'RetentionSettingsPage',
)
const LabourCodeSettingsPage = lazyPage(
  () => import('../modules/org/LabourCodeSettingsPage'),
  'LabourCodeSettingsPage',
)
const CustomFieldsPage = lazyPage(
  () => import('../modules/org/CustomFieldsPage'),
  'CustomFieldsPage',
)
const ShiftRosterPage = lazyPage(
  () => import('../modules/shifts/ShiftRosterPage'),
  'ShiftRosterPage',
)
const ApprovalInboxPage = lazyPage(
  () => import('../modules/approvals/ApprovalInboxPage'),
  'ApprovalInboxPage',
)
const OnboardingTemplatePage = lazyPage(
  () => import('../modules/onboarding/OnboardingTemplatePage'),
  'OnboardingTemplatePage',
)
const EmployeeChangeRequestsPage = lazyPage(
  () => import('../modules/employees/EmployeeChangeRequestsPage'),
  'EmployeeChangeRequestsPage',
)
const LetterTemplatesPage = lazyPage(
  () => import('../modules/letters/LetterTemplatesPage'),
  'LetterTemplatesPage',
)
const BreachRegisterPage = lazyPage(
  () => import('../modules/privacy/BreachRegisterPage'),
  'BreachRegisterPage',
)
const PlatformBreachRegisterPage = lazyPage(
  () => import('../modules/privacy/BreachRegisterPage'),
  'PlatformBreachRegisterPage',
)
const MyTeamPage = lazyPage(() => import('../modules/employees/MyTeamPage'), 'MyTeamPage')
const ShiftsPage = lazyPage(() => import('../modules/shifts/ShiftsPage'), 'ShiftsPage')
const ShiftFormPage = lazyPage(() => import('../modules/shifts/ShiftFormPage'), 'ShiftFormPage')
const ShiftDetailPage = lazyPage(() => import('../modules/shifts/ShiftDetailPage'), 'ShiftDetailPage')
const MyShiftPage = lazyPage(() => import('../modules/shifts/MyShiftPage'), 'MyShiftPage')
const RotationPatternsPage = lazyPage(
  () => import('../modules/shifts/RotationPatternsPage'),
  'RotationPatternsPage',
)
const ShiftSwapPage = lazyPage(
  () => import('../modules/shifts/ShiftSwapPage'),
  'ShiftSwapPage',
)
const MyAttendancePage = lazyPage(
  () => import('../modules/attendance/MyAttendancePage'),
  'MyAttendancePage',
)
const MyRegularizationPage = lazyPage(
  () => import('../modules/attendance/MyRegularizationPage'),
  'MyRegularizationPage',
)
const AttendanceListPage = lazyPage(
  () => import('../modules/attendance/AttendanceListPage'),
  'AttendanceListPage',
)
const AttendanceDetailPage = lazyPage(
  () => import('../modules/attendance/AttendanceDetailPage'),
  'AttendanceDetailPage',
)
const MusterRollPage = lazyPage(
  () => import('../modules/attendance/MusterRollPage'),
  'MusterRollPage',
)
const RegularizationReviewPage = lazyPage(
  () => import('../modules/attendance/RegularizationReviewPage'),
  'RegularizationReviewPage',
)
const AttendancePolicyPage = lazyPage(
  () => import('../modules/attendance/AttendancePolicyPage'),
  'AttendancePolicyPage',
)
const HolidaysPage = lazyPage(() => import('../modules/attendance/HolidaysPage'), 'HolidaysPage')
const OvertimePage = lazyPage(
  () => import('../modules/attendance/OvertimePage'),
  'OvertimePage',
)
const MissingPunchesPage = lazyPage(
  () => import('../modules/attendance/MissingPunchesPage'),
  'MissingPunchesPage',
)
const PeriodLocksPage = lazyPage(
  () => import('../modules/attendance/PeriodLocksPage'),
  'PeriodLocksPage',
)
const MyLeavePage = lazyPage(() => import('../modules/leave/MyLeavePage'), 'MyLeavePage')
const LeaveApprovalsPage = lazyPage(
  () => import('../modules/leave/LeaveApprovalsPage'),
  'LeaveApprovalsPage',
)
const LeaveTypesPage = lazyPage(() => import('../modules/leave/LeaveTypesPage'), 'LeaveTypesPage')
const LeavePoliciesPage = lazyPage(
  () => import('../modules/leave/LeavePoliciesPage'),
  'LeavePoliciesPage',
)
const LeaveBalancesPage = lazyPage(
  () => import('../modules/leave/LeaveBalancesPage'),
  'LeaveBalancesPage',
)
const LeaveWorkflowPage = lazyPage(
  () => import('../modules/leave/LeaveWorkflowPage'),
  'LeaveWorkflowPage',
)
const LeaveEncashmentPage = lazyPage(
  () => import('../modules/leave/LeaveEncashmentPage'),
  'LeaveEncashmentPage',
)
const MaternityPaternityPolicyPage = lazyPage(
  () => import('../modules/leave/MaternityPaternityPolicyPage'),
  'MaternityPaternityPolicyPage',
)

const EMPLOYEE_READ_PERMISSIONS = [
  'EMPLOYEE_READ',
  'EMPLOYEE_READ_SELF',
  'EMPLOYEE_READ_TEAM',
]

export const routes = [
  {
    path: '/',
    element: <AuthLayout />,
    children: [
      {
        index: true,
        element: <Navigate to="/dashboard" replace />,
      },
      {
        path: 'login',
        element: <LoginPage />,
      },
      {
        path: 'mfa-setup',
        element: <PlatformMfaSetupPage />,
      },
      {
        path: 'register',
        element: <RegistrationPage />,
      },
      {
        path: 'forgot-password',
        element: <ForgotPasswordPage />,
      },
      {
        path: 'reset-password',
        element: <ResetPasswordPage />,
      },
      {
        path: 'verify-email',
        element: <VerifyEmailPage />,
      },
      {
        path: 'onboarding',
        element: <OnboardingPage />,
      },
    ],
  },
  {
    path: '/dashboard',
    element: <ProtectedRoute />,
    children: [
      {
        element: <DashboardLayout />,
        children: [
          {
            index: true,
            element: <DashboardRouter />,
          },
          {
            path: 'health',
            element: <Navigate to="/dashboard/platform/health" replace />,
          },
          {
            path: 'platform/health',
            element: (
              <RequireAnyRole roles={PLATFORM_ROLES}>
                <HealthPage />
              </RequireAnyRole>
            ),
          },
          {
            path: 'platform/security',
            element: (
              <RequireAnyRole roles={PLATFORM_ROLES}>
                <SecuritySettingsPage />
              </RequireAnyRole>
            ),
          },
          {
            path: 'platform/tenants',
            element: (
              <RequireAnyRole roles={PLATFORM_ROLES}>
                <PlatformTenantsPage />
              </RequireAnyRole>
            ),
          },
          {
            path: 'platform/tenants/:tenantId',
            element: (
              <RequireAnyRole roles={PLATFORM_ROLES}>
                <PlatformTenantDetailPage />
              </RequireAnyRole>
            ),
          },
          {
            path: 'platform/settings',
            element: (
              <RequireAnyRole roles={PLATFORM_ROLES}>
                <PlatformSettingsPage />
              </RequireAnyRole>
            ),
          },
          {
            path: 'platform/billing',
            element: (
              <RequireAnyRole roles={PLATFORM_ROLES}>
                <PlatformBillingPage />
              </RequireAnyRole>
            ),
          },
          {
            path: 'platform/features',
            element: (
              <RequireAnyRole roles={PLATFORM_ROLES}>
                <PlatformFeaturesPage />
              </RequireAnyRole>
            ),
          },
          {
            path: 'platform/compliance',
            element: (
              <RequireAnyRole roles={PLATFORM_ROLES}>
                <PlatformCompliancePage />
              </RequireAnyRole>
            ),
          },
          {
            path: 'platform/support',
            element: (
              <RequireAnyRole roles={PLATFORM_ROLES}>
                <PlatformSupportPage />
              </RequireAnyRole>
            ),
          },
          {
            path: 'platform/masters',
            element: (
              <RequireAnyRole roles={PLATFORM_ROLES}>
                <GlobalMastersPage />
              </RequireAnyRole>
            ),
          },
          {
            path: 'platform/plans',
            element: (
              <RequireAnyRole roles={PLATFORM_ROLES}>
                <SubscriptionPlansPage />
              </RequireAnyRole>
            ),
          },
          {
            path: 'platform/notifications',
            element: (
              <RequireAnyRole roles={PLATFORM_ROLES}>
                <NotificationTemplatesPage />
              </RequireAnyRole>
            ),
          },
          {
            path: 'platform/workflows',
            element: (
              <RequireAnyRole roles={PLATFORM_ROLES}>
                <WorkflowTemplatesPage />
              </RequireAnyRole>
            ),
          },
          {
            path: 'settings/subscription',
            element: (
              <RequirePermission permission="TENANT_SETTINGS_MANAGE">
                <SubscriptionPage />
              </RequirePermission>
            ),
          },
          {
            path: 'settings/billing',
            element: (
              <RequirePermission permission="TENANT_SETTINGS_MANAGE">
                <TenantBillingPage />
              </RequirePermission>
            ),
          },
          {
            path: 'settings/roles',
            element: (
              <RequirePermission permission="TENANT_SETTINGS_MANAGE">
                <RolesPage />
              </RequirePermission>
            ),
          },
          {
            path: 'settings/security',
            element: (
              <RequireSecurityAccess>
                <PlatformSecurityGateway>
                  <SecuritySettingsPage />
                </PlatformSecurityGateway>
              </RequireSecurityAccess>
            ),
          },
          {
            path: 'settings/retention',
            element: (
              <RequirePermission permission="TENANT_SETTINGS_MANAGE">
                <RetentionSettingsPage />
              </RequirePermission>
            ),
          },
          {
            path: 'settings/labour-code',
            element: (
              <RequirePermission permission="TENANT_SETTINGS_MANAGE">
                <LabourCodeSettingsPage />
              </RequirePermission>
            ),
          },
          {
            path: 'settings/custom-fields',
            element: (
              <RequireAnyPermission
                permissions={['TENANT_SETTINGS_MANAGE', 'ORG_PROFILE_WRITE']}
              >
                <CustomFieldsPage />
              </RequireAnyPermission>
            ),
          },
          {
            path: 'settings/onboarding',
            element: (
              <RequireAnyPermission
                permissions={['TENANT_SETTINGS_MANAGE', 'ORG_PROFILE_WRITE']}
              >
                <OnboardingTemplatePage />
              </RequireAnyPermission>
            ),
          },
          {
            path: 'settings/letter-templates',
            element: (
              <RequireAnyPermission
                permissions={['TENANT_SETTINGS_MANAGE', 'ORG_PROFILE_WRITE']}
              >
                <LetterTemplatesPage />
              </RequireAnyPermission>
            ),
          },
          {
            path: 'employee-change-requests',
            element: (
              <RequirePermission permission="EMPLOYEE_CHANGE_REQUEST_REVIEW">
                <EmployeeChangeRequestsPage />
              </RequirePermission>
            ),
          },
          {
            path: 'approvals',
            element: (
              <RequireAnyPermission
                permissions={[
                  'LEAVE_REQUEST_APPROVE',
                  'ATTENDANCE_REGULARIZATION_REVIEW',
                  'ATTENDANCE_WRITE',
                  'SHIFT_SWAP_REVIEW',
                ]}
              >
                <ApprovalInboxPage />
              </RequireAnyPermission>
            ),
          },
          {
            path: 'settings/notifications',
            element: (
              <RequirePermission permission="TENANT_NOTIFICATION_READ">
                <TenantNotificationTemplatesPage />
              </RequirePermission>
            ),
          },
          {
            path: 'platform/breach-incidents',
            element: (
              <RequireAnyRole roles={PLATFORM_ROLES}>
                <PlatformBreachRegisterPage />
              </RequireAnyRole>
            ),
          },
          {
            path: 'platform/audit',
            element: (
              <RequireAnyRole roles={PLATFORM_ROLES}>
                <PlatformAuditPage />
              </RequireAnyRole>
            ),
          },
          {
            path: 'operations',
            element: (
              <RequirePermission permission="SCHEDULER_JOB_RUN">
                <OperationsPage />
              </RequirePermission>
            ),
          },
          {
            path: 'audit-log',
            element: (
              <RequirePermission permission="AUDIT_LOG_READ">
                <AuditLogPage />
              </RequirePermission>
            ),
          },
          {
            path: 'reports',
            element: (
              <RequireAnyPermission
                permissions={[
                  'EMPLOYEE_READ',
                  'EMPLOYEE_READ_TEAM',
                  'ATTENDANCE_READ',
                  'ATTENDANCE_TEAM_READ',
                  'LEAVE_BALANCE_READ',
                  'LEAVE_BALANCE_READ_TEAM',
                  'SHIFT_ASSIGNMENT_READ',
                  'AUDIT_LOG_READ',
                ]}
              >
                <ReportsPage />
              </RequireAnyPermission>
            ),
          },
          {
            path: 'notifications',
            element: (
              <RequirePermission permission="NOTIFICATION_READ">
                <NotificationsPage />
              </RequirePermission>
            ),
          },
          {
            path: 'announcements',
            element: (
              <RequireTenantUser>
                <TenantAnnouncementsPage />
              </RequireTenantUser>
            ),
          },
          {
            path: 'my-profile',
            element: (
              <PlatformProfileGateway
                platform={<PlatformAccountPage />}
                tenant={
                  <RequirePermission permission="EMPLOYEE_READ_SELF">
                    <MyProfilePage />
                  </RequirePermission>
                }
              />
            ),
          },
          {
            path: 'privacy',
            element: (
              <RequireTenantUser>
                <PrivacyNoticePage />
              </RequireTenantUser>
            ),
          },
          {
            path: 'privacy/erasure',
            element: (
              <RequireTenantUser>
                <ErasureRequestsPage />
              </RequireTenantUser>
            ),
          },
          {
            path: 'privacy/breach-incidents',
            element: (
              <RequirePermission permission="BREACH_REGISTER_MANAGE">
                <BreachRegisterPage />
              </RequirePermission>
            ),
          },
          {
            path: 'my-team',
            element: (
              <RequirePermission permission="EMPLOYEE_READ_TEAM">
                <MyTeamPage />
              </RequirePermission>
            ),
          },
          {
            path: 'my-shift',
            element: (
              <RequirePermission permission="SHIFT_SELF_READ">
                <MyShiftPage />
              </RequirePermission>
            ),
          },
          {
            path: 'attendance/my',
            element: (
              <RequirePermission permission="ATTENDANCE_SELF_READ">
                <MyAttendancePage />
              </RequirePermission>
            ),
          },
          {
            path: 'attendance/regularization',
            element: (
              <RequirePermission permission="ATTENDANCE_REGULARIZATION_SELF_CREATE">
                <MyRegularizationPage />
              </RequirePermission>
            ),
          },
          {
            path: 'attendance/records',
            element: (
              <RequireAnyPermission
                permissions={['ATTENDANCE_READ', 'ATTENDANCE_TEAM_READ']}
              >
                <AttendanceListPage />
              </RequireAnyPermission>
            ),
          },
          {
            path: 'attendance/records/:attendanceId',
            element: (
              <RequireAnyPermission
                permissions={[
                  'ATTENDANCE_SELF_READ',
                  'ATTENDANCE_READ',
                  'ATTENDANCE_TEAM_READ',
                ]}
              >
                <AttendanceDetailPage />
              </RequireAnyPermission>
            ),
          },
          {
            path: 'attendance/muster',
            element: (
              <RequireAnyPermission
                permissions={['ATTENDANCE_READ', 'ATTENDANCE_TEAM_READ']}
              >
                <MusterRollPage />
              </RequireAnyPermission>
            ),
          },
          {
            path: 'attendance/regularization/review',
            element: (
              <RequirePermission permission="ATTENDANCE_REGULARIZATION_REVIEW">
                <RegularizationReviewPage />
              </RequirePermission>
            ),
          },
          {
            path: 'attendance/policy',
            element: (
              <RequirePermission permission="ATTENDANCE_POLICY_WRITE">
                <AttendancePolicyPage />
              </RequirePermission>
            ),
          },
          {
            path: 'attendance/holidays',
            element: (
              <RequirePermission permission="ATTENDANCE_HOLIDAY_WRITE">
                <HolidaysPage />
              </RequirePermission>
            ),
          },
          {
            path: 'attendance/overtime',
            element: (
              <RequirePermission permission="ATTENDANCE_READ">
                <OvertimePage />
              </RequirePermission>
            ),
          },
          {
            path: 'attendance/missing-punches',
            element: (
              <RequirePermission permission="ATTENDANCE_READ">
                <MissingPunchesPage />
              </RequirePermission>
            ),
          },
          {
            path: 'attendance/period-locks',
            element: (
              <RequirePermission permission="ATTENDANCE_PERIOD_LOCK_WRITE">
                <PeriodLocksPage />
              </RequirePermission>
            ),
          },
          {
            path: 'leave/my',
            element: (
              <RequireAnyPermission
                permissions={['LEAVE_REQUEST_SELF_READ', 'LEAVE_REQUEST_SELF_CREATE']}
              >
                <MyLeavePage />
              </RequireAnyPermission>
            ),
          },
          {
            path: 'leave/approvals',
            element: (
              <RequirePermission permission="LEAVE_REQUEST_APPROVE">
                <LeaveApprovalsPage />
              </RequirePermission>
            ),
          },
          {
            path: 'leave/types',
            element: (
              <RequirePermission permission="LEAVE_TYPE_WRITE">
                <LeaveTypesPage />
              </RequirePermission>
            ),
          },
          {
            path: 'leave/policies',
            element: (
              <RequirePermission permission="LEAVE_POLICY_WRITE">
                <LeavePoliciesPage />
              </RequirePermission>
            ),
          },
          {
            path: 'leave/policies/maternity',
            element: (
              <RequirePermission permission="LEAVE_POLICY_WRITE">
                <MaternityPaternityPolicyPage />
              </RequirePermission>
            ),
          },
          {
            path: 'leave/policies/:leavePolicyId/workflow',
            element: (
              <RequirePermission permission="LEAVE_POLICY_WRITE">
                <LeaveWorkflowPage />
              </RequirePermission>
            ),
          },
          {
            path: 'leave/encashment',
            element: (
              <RequirePermission permission="LEAVE_BALANCE_ADJUST">
                <LeaveEncashmentPage />
              </RequirePermission>
            ),
          },
          {
            path: 'leave/balances',
            element: (
              <RequireAnyPermission
                permissions={[
                  'LEAVE_BALANCE_READ',
                  'LEAVE_BALANCE_READ_TEAM',
                  'LEAVE_BALANCE_ADJUST',
                  'LEAVE_BALANCE_INITIALIZE',
                ]}
              >
                <LeaveBalancesPage />
              </RequireAnyPermission>
            ),
          },
          {
            path: 'shifts/rotation-patterns',
            element: (
              <RequirePermission permission="SHIFT_READ">
                <RotationPatternsPage />
              </RequirePermission>
            ),
          },
          {
            path: 'shifts/roster',
            element: (
              <RequireAnyPermission
                permissions={['SHIFT_ASSIGNMENT_READ', 'SHIFT_ROSTER_TEAM_READ']}
              >
                <ShiftRosterPage />
              </RequireAnyPermission>
            ),
          },
          {
            path: 'shifts/swap',
            element: (
              <RequireAnyPermission
                permissions={['SHIFT_SWAP_CREATE', 'SHIFT_SWAP_REVIEW']}
              >
                <ShiftSwapPage />
              </RequireAnyPermission>
            ),
          },
          {
            path: 'shifts',
            element: (
              <RequirePermission permission="SHIFT_READ">
                <ShiftsPage />
              </RequirePermission>
            ),
          },
          {
            path: 'shifts/new',
            element: (
              <RequirePermission permission="SHIFT_WRITE">
                <ShiftFormPage />
              </RequirePermission>
            ),
          },
          {
            path: 'shifts/:shiftId',
            element: (
              <RequirePermission permission="SHIFT_READ">
                <ShiftDetailPage />
              </RequirePermission>
            ),
          },
          {
            path: 'shifts/:shiftId/edit',
            element: (
              <RequirePermission permission="SHIFT_WRITE">
                <ShiftFormPage />
              </RequirePermission>
            ),
          },
          {
            path: 'organization/structure',
            element: (
              <RequireAnyPermission
                permissions={[
                  'ORG_DEPARTMENT_WRITE',
                  'ORG_DIVISION_WRITE',
                  'ORG_TEAM_WRITE',
                  'ORG_JOB_GRADE_WRITE',
                  'ORG_COST_CENTER_WRITE',
                  'ORG_POSITION_WRITE',
                ]}
              >
                <OrgStructurePage />
              </RequireAnyPermission>
            ),
          },
          {
            path: 'organization/chart',
            element: (
              <RequirePermission permission="ORG_CHART_READ">
                <OrgChartPage />
              </RequirePermission>
            ),
          },
          {
            path: 'organization/profile',
            element: (
              <RequirePermission permission="ORG_PROFILE_WRITE">
                <OrgProfilePage />
              </RequirePermission>
            ),
          },
          {
            path: 'organization/departments',
            element: (
              <RequirePermission permission="ORG_DEPARTMENT_WRITE">
                <DepartmentsPage />
              </RequirePermission>
            ),
          },
          {
            path: 'organization/designations',
            element: (
              <RequirePermission permission="ORG_DESIGNATION_WRITE">
                <DesignationsPage />
              </RequirePermission>
            ),
          },
          {
            path: 'organization/branches',
            element: (
              <RequirePermission permission="ORG_BRANCH_WRITE">
                <BranchesPage />
              </RequirePermission>
            ),
          },
          {
            path: 'organization/work-locations',
            element: (
              <RequirePermission permission="ORG_WORK_LOCATION_WRITE">
                <WorkLocationsPage />
              </RequirePermission>
            ),
          },
          {
            path: 'organization/employment-types',
            element: (
              <RequirePermission permission="ORG_EMPLOYMENT_TYPE_WRITE">
                <EmploymentTypesPage />
              </RequirePermission>
            ),
          },
          {
            path: 'employees',
            element: (
              <RequirePermission permission="EMPLOYEE_READ">
                <EmployeesPage />
              </RequirePermission>
            ),
          },
          {
            path: 'employees/new',
            element: (
              <RequirePermission permission="EMPLOYEE_WRITE">
                <EmployeeFormPage />
              </RequirePermission>
            ),
          },
          {
            path: 'employees/import',
            element: (
              <RequirePermission permission="EMPLOYEE_WRITE">
                <EmployeeImportPage />
              </RequirePermission>
            ),
          },
          {
            path: 'employees/:employeeId',
            element: (
              <RequireAnyPermission permissions={EMPLOYEE_READ_PERMISSIONS}>
                <EmployeeDetailPage />
              </RequireAnyPermission>
            ),
          },
          {
            path: 'employees/:employeeId/edit',
            element: (
              <RequirePermission permission="EMPLOYEE_WRITE">
                <EmployeeFormPage />
              </RequirePermission>
            ),
          },
        ],
      },
    ],
  },
  {
    path: '*',
    element: (
      <div className="min-h-screen flex items-center justify-center bg-surface-bg">
        <div className="text-center">
          <h1 className="text-4xl font-bold text-text-primary">404</h1>
          <p className="text-text-secondary mt-2">Page not found</p>
        </div>
      </div>
    ),
  },
]

export const router = createBrowserRouter(routes)
