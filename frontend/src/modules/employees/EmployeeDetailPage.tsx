import { useState } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { useAuth } from '../../auth/AuthContext'
import { RequireAnyPermission } from '../../components/RequirePermission'
import { useConfirm } from '../../components/ui/useConfirm'
import { Tabs } from '../../components/ui/Tabs'
import { PageHeader } from '../../components/ui/PageHeader'
import { Button } from '../../components/ui/Button'
import { Avatar } from '../../components/ui/Avatar'
import { useToast } from '../../components/ui/toastContext'
import type { EmploymentStatus } from '../../types/employee'
import { deleteEmployee, fetchEmployee, updateEmployeeStatus, uploadEmployeePhoto } from './api'
import { EmployeeHistoryTimeline } from './EmployeeHistoryTimeline'
import { EmployeeProfileCard } from './EmployeeProfileCard'
import { EmployeeSubresources } from './EmployeeSubresources'
import { EmployeeShiftPanel } from '../shifts/EmployeeShiftPanel'
import {
  EmployeeAttendancePanel,
  EmployeeLeavePanel,
} from './EmployeeAttendanceLeavePanels'
import { EmployeeUserAccountPanel } from './EmployeeUserAccountPanel'
import {
  EmployeeBankSection,
  EmployeeEducationSection,
  EmployeeFamilySection,
  EmployeeStatutorySection,
} from './EmployeeRecordPanels'
import {
  EmployeeExitSection,
  EmployeeLifecycleSection,
} from './EmployeeLifecyclePanel'
import { Card } from '../../components/ui/Card'
import { ErrorState } from '../../components/ui/ErrorState'
import { SkeletonText } from '../../components/ui/Skeleton'
import { SelectField } from '../../components/FormFields'
import { EmployeeOnboardingPanel } from '../onboarding/EmployeeOnboardingPanel'
import { EmployeeLettersPanel } from '../letters/EmployeeLettersPanel'
import { PersonalDataExportPanel } from '../privacy/PersonalDataExportPanel'

function allowedTransitions(current: EmploymentStatus): EmploymentStatus[] {
  switch (current) {
    case 'ACTIVE':
      return ['INACTIVE', 'ON_NOTICE']
    case 'INACTIVE':
      return ['ACTIVE']
    case 'ON_NOTICE':
      return ['ACTIVE', 'TERMINATED']
    default:
      return []
  }
}

export function EmployeeDetailPage() {
  const { employeeId = '' } = useParams<{ employeeId: string }>()
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const { push } = useToast()
  const [searchParams, setSearchParams] = useSearchParams()
  const { user } = useAuth()
  const canWrite = user?.permissions.includes('EMPLOYEE_WRITE') ?? false
const isDeletableStatus = (status: string) =>
  status === 'INACTIVE' || status === 'TERMINATED'
  const canChangeStatus = user?.permissions.includes('EMPLOYEE_STATUS_WRITE') ?? false
  const canReadShift =
    (user?.permissions.includes('SHIFT_ASSIGNMENT_READ') ?? false) ||
    (user?.permissions.includes('SHIFT_SELF_READ') ?? false)
  const canReadAttendance = user?.permissions.includes('ATTENDANCE_READ') ?? false
  const canReadLeave = user?.permissions.includes('LEAVE_REQUEST_READ') ?? false
  const hasAny = (permissions: string[]) =>
    permissions.some((permission) => user?.permissions.includes(permission) ?? false)
  const canReadRecords = hasAny([
    'EMPLOYEE_READ',
    'EMPLOYEE_READ_SELF',
    'EMPLOYEE_READ_TEAM',
    'EMPLOYEE_WRITE',
  ])

  const recordTabs = [
    'education',
    'family',
    'bank',
    'statutory',
    'lifecycle',
    'exit',
    'onboarding',
    'letters',
  ] as const
  type RecordTab = (typeof recordTabs)[number]
  const isRecordTab = (value: string | null): value is RecordTab =>
    recordTabs.includes(value as RecordTab)

  const { confirm, dialog } = useConfirm()
  const requestedTab = searchParams.get('tab')
  const activeTab:
    | 'overview'
    | 'history'
    | 'shift'
    | 'attendance'
    | 'leave'
    | RecordTab =
    requestedTab === 'history' ||
    (requestedTab === 'shift' && canReadShift) ||
    (requestedTab === 'attendance' && canReadAttendance) ||
    (requestedTab === 'leave' && canReadLeave) ||
    (isRecordTab(requestedTab) && canReadRecords && (requestedTab !== 'exit' || canWrite))
      ? (requestedTab as
          | 'overview'
          | 'history'
          | 'shift'
          | 'attendance'
          | 'leave'
          | RecordTab)
      : 'overview'
  const setActiveTab = (tab: string) => {
    setSearchParams(tab === 'overview' ? {} : { tab }, { replace: true })
  }
  const [nextStatus, setNextStatus] = useState('')

  const employeeQuery = useQuery({
    queryKey: ['employee', employeeId],
    queryFn: () => fetchEmployee(employeeId),
    enabled: Boolean(employeeId),
  })

  const statusMutation = useMutation({
    mutationFn: (status: EmploymentStatus) => updateEmployeeStatus(employeeId, status),
    onSuccess: (updated) => {
      queryClient.setQueryData(['employee', employeeId], updated)
      push({
        tone: 'success',
        title: `Employment status updated to ${updated.employmentStatus}.`,
      })
      setNextStatus('')
    },
    onError: (error) => {
      push({
        tone: 'error',
        title: 'Unable to update status',
        description: apiErrorMessage(error, 'Unable to update the employment status.'),
      })
    },
  })

  const photoMutation = useMutation({
    mutationFn: (file: File) => uploadEmployeePhoto(employeeId, file),
    onSuccess: async () => {
      push({ tone: 'success', title: 'Profile photo updated.' })
      await queryClient.invalidateQueries({ queryKey: ['employee', employeeId] })
    },
    onError: (error) => {
      push({
        tone: 'error',
        title: 'Unable to upload photo',
        description: apiErrorMessage(error, 'Use a PNG, JPEG or WebP image up to 2 MB.'),
      })
    },
  })

  const deleteMutation = useMutation({
    mutationFn: () => deleteEmployee(employeeId),
    onSuccess: async () => {
      push({ tone: 'success', title: 'Employee deleted.' })
      await queryClient.invalidateQueries({ queryKey: ['employees'] })
      navigate('/dashboard/employees')
    },
    onError: (error) => {
      push({
        tone: 'error',
        title: 'Unable to delete employee',
        description: apiErrorMessage(error, 'Unable to delete the employee.'),
      })
    },
  })

  return (
    <RequireAnyPermission
      permissions={['EMPLOYEE_READ', 'EMPLOYEE_READ_SELF', 'EMPLOYEE_READ_TEAM']}
    >
      <div className="space-y-4">
        <div>
          <Link to="/dashboard/employees" className="text-sm text-brand-navy hover:underline">
            ← Back to employees
          </Link>
        </div>

        {employeeQuery.isLoading && (
          <Card className="p-4" padded={false}>
            <div role="status" aria-busy="true">
              <SkeletonText lines={8} />
              <span className="sr-only">Loading employee…</span>
            </div>
          </Card>
        )}

        {employeeQuery.isError && (
          <ErrorState
            error={employeeQuery.error}
            fallback="Unable to load this employee."
            fallbackForUnknownError
            onRetry={() => employeeQuery.refetch()}
          />
        )}

        {employeeQuery.data && (
          <>
            <PageHeader
              title={`${employeeQuery.data.firstName} ${employeeQuery.data.lastName}`}
              description={[
                employeeQuery.data.employeeCode,
                employeeQuery.data.designationName,
                employeeQuery.data.departmentName,
              ]
                .filter(Boolean)
                .join(' · ')}
              meta={
                employeeQuery.data.dateOfJoining
                  ? `Joined ${employeeQuery.data.dateOfJoining}`
                  : undefined
              }
              actions={
                canWrite ? (
                  <>
                    <Button
                      onClick={() =>
                        navigate(
                          `/dashboard/employees/${employeeQuery.data.employeeId}/edit`,
                        )
                      }
                    >
                      Edit employee
                    </Button>
                    {isDeletableStatus(employeeQuery.data.employmentStatus) && (
                      <Button
                        variant="destructive"
                        onClick={async () => {
                          const confirmed = await confirm({
                            title: 'Delete employee?',
                            description:
                              'Only inactive or terminated employees can be deleted. The record will be soft-deleted and hidden from the directory. Historical data is retained.',
                            confirmLabel: 'Delete employee',
                            tone: 'destructive',
                          })
                          if (confirmed) {
                            deleteMutation.mutate()
                          }
                        }}
                        loading={deleteMutation.isPending}
                      >
                        Delete employee
                      </Button>
                    )}
                    {dialog}
                  </>
                ) : undefined
              }
            />

            <Card className="flex flex-wrap items-center gap-4 p-4" padded={false}>
              <Avatar
                name={`${employeeQuery.data.firstName} ${employeeQuery.data.lastName}`}
                src={employeeQuery.data.profilePhotoUrl}
                size="xl"
                variant="colorful"
              />
              {canWrite && (
                <label className="inline-flex cursor-pointer items-center gap-2 rounded-md border border-border bg-surface px-3 py-2 text-sm font-medium text-text-primary hover:bg-surface-muted">
                  <span>{employeeQuery.data.profilePhotoUrl ? 'Replace photo' : 'Upload photo'}</span>
                  <input
                    type="file"
                    accept="image/png,image/jpeg,image/webp"
                    className="sr-only"
                    aria-label="Upload profile photo"
                    disabled={photoMutation.isPending}
                    onChange={(event) => {
                      const file = event.target.files?.[0]
                      if (file) photoMutation.mutate(file)
                      event.target.value = ''
                    }}
                  />
                </label>
              )}
            </Card>

            {canChangeStatus && allowedTransitions(employeeQuery.data.employmentStatus).length > 0 && (
              <Card className="p-4 flex flex-col gap-2 sm:flex-row sm:items-end" padded={false}>
                <div className="sm:w-64">
                  <SelectField
                    label="Change employment status"
                    name="employment-status"
                    value={nextStatus}
                    options={allowedTransitions(employeeQuery.data.employmentStatus).map(
                      (status) => ({ value: status, label: status.replaceAll('_', ' ') })
                    )}
                    placeholder="Select a status"
                    onChange={setNextStatus}
                  />
                </div>
                <Button
                  type="button"
                  disabled={!nextStatus}
                  loading={statusMutation.isPending}
                  onClick={() => statusMutation.mutate(nextStatus as EmploymentStatus)}
                >
                  Update status
                </Button>
              </Card>
            )}

            <Tabs
              ariaLabel="Employee sections"
              value={activeTab}
              onChange={setActiveTab}
              tabs={[
                { id: 'overview', label: 'Overview' },
                { id: 'history', label: 'History' },
                ...(canReadShift ? [{ id: 'shift', label: 'Shift' }] : []),
                ...(canReadAttendance ? [{ id: 'attendance', label: 'Attendance' }] : []),
                ...(canReadLeave ? [{ id: 'leave', label: 'Leave' }] : []),
                ...(canReadRecords
                  ? [
                      { id: 'education', label: 'Education' },
                      { id: 'family', label: 'Family' },
                      { id: 'bank', label: 'Bank' },
                      { id: 'statutory', label: 'Statutory' },
                      { id: 'lifecycle', label: 'Lifecycle' },
                      { id: 'onboarding', label: 'Onboarding' },
                      { id: 'letters', label: 'Letters' },
                    ]
                  : []),
                ...(canReadRecords && canWrite ? [{ id: 'exit', label: 'Exit' }] : []),
              ]}
            />

            {activeTab === 'overview' && (
              <div
                role="tabpanel"
                id="panel-overview"
                aria-labelledby="tab-overview"
                className="space-y-4"
              >
                <EmployeeProfileCard employee={employeeQuery.data} />
                {user?.permissions.includes('EMPLOYEE_READ') && (
                  <PersonalDataExportPanel employeeId={employeeQuery.data.employeeId} />
                )}
                <EmployeeUserAccountPanel employee={employeeQuery.data} />
                <EmployeeSubresources
                  employeeId={employeeQuery.data.employeeId}
                  canWrite={canWrite}
                />
              </div>
            )}

            {activeTab === 'history' && (
              <div
                role="tabpanel"
                id="panel-history"
                aria-labelledby="tab-history"
              >
                <EmployeeHistoryTimeline employeeId={employeeQuery.data.employeeId} />
              </div>
            )}

            {activeTab === 'education' && canReadRecords && (
              <div role="tabpanel" id="panel-education" aria-labelledby="tab-education">
                <EmployeeEducationSection
                  employeeId={employeeQuery.data.employeeId}
                  canWrite={canWrite}
                />
              </div>
            )}

            {activeTab === 'family' && canReadRecords && (
              <div role="tabpanel" id="panel-family" aria-labelledby="tab-family">
                <EmployeeFamilySection
                  employeeId={employeeQuery.data.employeeId}
                  canWrite={canWrite}
                />
              </div>
            )}

            {activeTab === 'bank' && canReadRecords && (
              <div role="tabpanel" id="panel-bank" aria-labelledby="tab-bank">
                <EmployeeBankSection
                  employeeId={employeeQuery.data.employeeId}
                  canWrite={canWrite}
                />
              </div>
            )}

            {activeTab === 'statutory' && canReadRecords && (
              <div role="tabpanel" id="panel-statutory" aria-labelledby="tab-statutory">
                <EmployeeStatutorySection
                  employeeId={employeeQuery.data.employeeId}
                  canWrite={canWrite}
                />
              </div>
            )}

            {activeTab === 'lifecycle' && canReadRecords && (
              <div role="tabpanel" id="panel-lifecycle" aria-labelledby="tab-lifecycle">
                <EmployeeLifecycleSection
                  employeeId={employeeQuery.data.employeeId}
                  canWrite={canWrite}
                />
              </div>
            )}

            {activeTab === 'onboarding' && canReadRecords && (
              <div role="tabpanel" id="panel-onboarding" aria-labelledby="tab-onboarding">
                <EmployeeOnboardingPanel employeeId={employeeQuery.data.employeeId} />
              </div>
            )}

            {activeTab === 'letters' && canReadRecords && (
              <div role="tabpanel" id="panel-letters" aria-labelledby="tab-letters">
                <EmployeeLettersPanel employeeId={employeeQuery.data.employeeId} />
              </div>
            )}

            {activeTab === 'exit' && canWrite && (
              <div role="tabpanel" id="panel-exit" aria-labelledby="tab-exit">
                <EmployeeExitSection
                  employeeId={employeeQuery.data.employeeId}
                  canWrite={canWrite}
                />
              </div>
            )}

            {activeTab === 'attendance' && canReadAttendance && (
              <div role="tabpanel" id="panel-attendance" aria-labelledby="tab-attendance">
                <EmployeeAttendancePanel employeeId={employeeQuery.data.employeeId} />
              </div>
            )}

            {activeTab === 'leave' && canReadLeave && (
              <div role="tabpanel" id="panel-leave" aria-labelledby="tab-leave">
                <EmployeeLeavePanel employeeId={employeeQuery.data.employeeId} />
              </div>
            )}

            {activeTab === 'shift' && canReadShift && (
              <div
                role="tabpanel"
                id="panel-shift"
                aria-labelledby="tab-shift"
              >
                <EmployeeShiftPanel
                  employeeId={employeeQuery.data.employeeId}
                  employeeWorkLocationId={employeeQuery.data.workLocationId}
                  employeeWorkLocationName={employeeQuery.data.workLocationName}
                />
              </div>
            )}
          </>
        )}
      </div>
    </RequireAnyPermission>
  )
}
