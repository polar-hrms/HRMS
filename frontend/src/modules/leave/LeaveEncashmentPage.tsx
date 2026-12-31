import { useState } from 'react'
import { invalidateDashboardCounts } from '../dashboard/dashboardCache'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Plus } from 'lucide-react'
import { PageHeader } from '../../components/ui/PageHeader'
import { Card, CardHeader } from '../../components/ui/Card'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { Combobox } from '../../components/ui/Combobox'
import { Modal } from '../../components/ui/Modal'
import { useToast } from '../../components/ui/toastContext'
import { useAuth } from '../../auth/AuthContext'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { SelectField, TextField } from '../../components/FormFields'
import { ActiveBadge, StatusBadge } from '../../components/StatusBadge'
import { fetchEmployees } from '../employees/api'
import {
  approveEncashment,
  createEncashmentRequest,
  fetchEncashmentPolicies,
  fetchEncashmentRequests,
  fetchLeaveTypes,
  rejectEncashment,
  saveEncashmentPolicy,
} from './api'
import type {
  EncashmentRate,
  LeaveEncashmentPolicy,
  LeaveEncashmentRequest,
} from './types'

export function LeaveEncashmentPage() {
  const { user } = useAuth()
  const { push } = useToast()
  const queryClient = useQueryClient()
  const canManage =
    user?.permissions.includes('LEAVE_BALANCE_ADJUST') ?? false


  const [policyOpen, setPolicyOpen] = useState(false)
  const [policyTypeId, setPolicyTypeId] = useState('')
  const [maxPercent, setMaxPercent] = useState(50)
  const [eligibilityMonths, setEligibilityMonths] = useState(12)
  const [rate, setRate] = useState<EncashmentRate>('BASIC')

  const [requestOpen, setRequestOpen] = useState(false)
  const [requestEmployeeId, setRequestEmployeeId] = useState('')
  const [requestTypeId, setRequestTypeId] = useState('')
  const [days, setDays] = useState(1)

  const policiesQuery = useQuery({
    queryKey: ['encashment-policies'],
    queryFn: fetchEncashmentPolicies,
  })
  const requestsQuery = useQuery({
    queryKey: ['encashment-requests'],
    queryFn: fetchEncashmentRequests,
  })
  const typesQuery = useQuery({
    queryKey: ['leave-types', 'encashment'],
    queryFn: () => fetchLeaveTypes(true),
  })
  const employeesQuery = useQuery({
    queryKey: ['employees', 'encashment'],
    queryFn: () =>
      fetchEmployees({ page: 0, size: 200, employmentStatus: 'ACTIVE' }),
    enabled: canManage,
  })

  const typeOptions =
    typesQuery.data?.map((type) => ({
      value: type.leaveTypeId,
      label: `${type.leaveTypeCode} · ${type.leaveTypeName}`,
    })) ?? []

  const savePolicy = useMutation({
    mutationFn: () =>
      saveEncashmentPolicy({
        leaveTypeId: policyTypeId,
        maxEncashmentPercent: maxPercent,
        eligibilityMonths,
        encashmentRate: rate,
        active: true,
      }),
    onSuccess: () => {
      push({ tone: 'success', title: 'Encashment policy saved.' })
      setPolicyOpen(false)
      queryClient.invalidateQueries({ queryKey: ['encashment-policies'] })
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to save the encashment policy.',
        description: apiErrorMessage(error, 'This leave type may already have one.'),
      }),
  })

  const createRequest = useMutation({
    mutationFn: () =>
      createEncashmentRequest({
        employeeId: requestEmployeeId,
        leaveTypeId: requestTypeId,
        daysRequested: days,
      }),
    onSuccess: () => {
      push({ tone: 'success', title: 'Encashment request submitted.' })
      setRequestOpen(false)
      queryClient.invalidateQueries({ queryKey: ['encashment-requests'] })
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to request encashment.',
        description: apiErrorMessage(error, 'Check the available balance.'),
      }),
  })

  const review = useMutation({
    mutationFn: (input: { id: string; approve: boolean }) =>
      input.approve
        ? approveEncashment(input.id)
        : rejectEncashment(input.id, 'Rejected by reviewer'),
    onSuccess: () => {
      push({ tone: 'success', title: 'Encashment request updated.' })
      queryClient.invalidateQueries({ queryKey: ['encashment-requests'] })
      invalidateDashboardCounts(queryClient)
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to review the request.',
        description: apiErrorMessage(error, 'Try again.'),
      }),
  })

  const policyColumns: Column<LeaveEncashmentPolicy>[] = [
    {
      key: 'type',
      header: 'Leave type',
      render: (policy) =>
        policy.leaveTypeName
          ? `${policy.leaveTypeCode} · ${policy.leaveTypeName}`
          : policy.leaveTypeCode,
    },
    {
      key: 'percent',
      header: 'Max encashable',
      render: (policy) => `${policy.maxEncashmentPercent}%`,
    },
    {
      key: 'eligibility',
      header: 'Eligibility',
      render: (policy) => `${policy.eligibilityMonths} months`,
    },
    {
      key: 'rate',
      header: 'Rate',
      render: (policy) => policy.encashmentRate,
    },
    {
      key: 'status',
      header: 'Status',
      render: (policy) => <ActiveBadge active={policy.active} />,
    },
  ]

  const requestColumns: Column<LeaveEncashmentRequest>[] = [
    {
      key: 'employee',
      header: 'Employee',
      render: (request) =>
        request.employeeName
          ? `${request.employeeName} (${request.employeeCode})`
          : request.employeeCode,
    },
    {
      key: 'type',
      header: 'Leave type',
      render: (request) => request.leaveTypeName ?? request.leaveTypeCode,
    },
    {
      key: 'days',
      header: 'Days',
      render: (request) => request.daysRequested,
    },
    {
      key: 'value',
      header: 'Value',
      render: (request) => request.encashmentValue.toFixed(2),
    },
    {
      key: 'status',
      header: 'Status',
      render: (request) => <StatusBadge status={request.status} />,
    },
    {
      key: 'actions',
      header: '',
      align: 'right',
      render: (request) =>
        canManage && request.status === 'PENDING' ? (
          <div className="flex justify-end gap-3">
            <button
              type="button"
              className="text-sm font-medium text-emerald-700 hover:underline"
              onClick={() =>
                review.mutate({ id: request.encashmentRequestId, approve: true })
              }
            >
              Approve
            </button>
            <button
              type="button"
              className="text-sm font-medium text-red-700 hover:underline"
              onClick={() =>
                review.mutate({ id: request.encashmentRequestId, approve: false })
              }
            >
              Reject
            </button>
          </div>
        ) : null,
    },
  ]

  return (
    <div className="space-y-4">
      <PageHeader
        title="Leave encashment"
        description="Admin-only encashment. HR or a tenant admin creates and approves requests; employees cannot self-request. Approved requests post a negative ledger entry; payroll payout is out of scope."
        actions={
          canManage ? (
            <button
              type="button"
              className="inline-flex items-center gap-1 rounded-lg bg-brand-blue px-4 py-2 text-sm font-medium text-white hover:bg-brand-blue/90"
              onClick={() => setRequestOpen(true)}
            >
              <Plus className="h-4 w-4" aria-hidden /> Request encashment
            </button>
          ) : undefined
        }
      />

      <div role="note" className="rounded-lg border border-border-default bg-surface-muted px-4 py-3 text-sm text-text-secondary">
        Encashment stays admin-only. Employees see their balance and ledger, but only HR or a tenant admin can create, approve or reject an encashment request.
      </div>

      <Card padded={false}>
        <div className="flex items-center justify-between p-4">
          <CardHeader
            title="Encashment policies"
            description="One policy per leave type."
          />
          {canManage && (
            <button
              type="button"
              className="rounded-lg border border-border-default px-3 py-2 text-sm"
              onClick={() => setPolicyOpen(true)}
            >
              Add policy
            </button>
          )}
        </div>
        <DataTable
          data={policiesQuery.data}
          columns={policyColumns}
          rowKey={(policy) => policy.encashmentPolicyId}
          loading={policiesQuery.isLoading}
          error={policiesQuery.isError ? policiesQuery.error : undefined}
          onRetry={() => policiesQuery.refetch()}
          caption="Encashment policies"
          empty={{
            title: 'No encashment policies.',
            description: 'Add a policy before employees can request encashment.',
          }}
        />
      </Card>

      <DataTable
        data={requestsQuery.data}
        columns={requestColumns}
        rowKey={(request) => request.encashmentRequestId}
        loading={requestsQuery.isLoading}
        error={requestsQuery.isError ? requestsQuery.error : undefined}
        onRetry={() => requestsQuery.refetch()}
        caption="Encashment requests"
        empty={{
          title: 'No encashment requests.',
          description: 'Requests appear here once submitted.',
        }}
      />

      <Modal
        open={policyOpen}
        title="Encashment policy"
        onClose={() => setPolicyOpen(false)}
        footer={
          <>
            <button
              type="button"
              className="rounded-lg border border-border-default px-4 py-2 text-sm"
              onClick={() => setPolicyOpen(false)}
            >
              Cancel
            </button>
            <button
              type="button"
              className="rounded-lg bg-brand-blue px-4 py-2 text-sm font-medium text-white disabled:opacity-60"
              disabled={savePolicy.isPending || !policyTypeId}
              onClick={() => savePolicy.mutate()}
            >
              Save policy
            </button>
          </>
        }
      >
        <div className="space-y-4">
          <Combobox
            label="Leave type"
            name="encashment-type"
            value={policyTypeId}
            onChange={setPolicyTypeId}
            options={typeOptions}
            loading={typesQuery.isLoading}
          />
          <div className="grid gap-4 sm:grid-cols-2">
            <TextField
              label="Max encashable (%)"
              name="maxEncashmentPercent"
              type="number"
              min={0.01}
              max={100}
              step="0.01"
              value={maxPercent}
              onChange={(event) => setMaxPercent(Number(event.target.value))}
            />
            <TextField
              label="Eligibility (months)"
              name="eligibilityMonths"
              type="number"
              min={0}
              max={120}
              value={eligibilityMonths}
              onChange={(event) =>
                setEligibilityMonths(Number(event.target.value))
              }
            />
          </div>
          <SelectField
            label="Rate"
            name="encashmentRate"
            value={rate}
            onChange={(value) => setRate(value as EncashmentRate)}
            options={[
              { value: 'BASIC', label: 'Basic' },
              { value: 'GROSS', label: 'Gross' },
              { value: 'CUSTOM', label: 'Custom' },
            ]}
          />
        </div>
      </Modal>

      <Modal
        open={requestOpen}
        title="Request leave encashment"
        onClose={() => setRequestOpen(false)}
        footer={
          <>
            <button
              type="button"
              className="rounded-lg border border-border-default px-4 py-2 text-sm"
              onClick={() => setRequestOpen(false)}
            >
              Cancel
            </button>
            <button
              type="button"
              className="rounded-lg bg-brand-blue px-4 py-2 text-sm font-medium text-white disabled:opacity-60"
              disabled={
                createRequest.isPending ||
                !requestEmployeeId ||
                !requestTypeId ||
                days <= 0
              }
              onClick={() => createRequest.mutate()}
            >
              Submit request
            </button>
          </>
        }
      >
        <div className="space-y-4">
          <Combobox
            label="Employee"
            name="encashment-employee"
            value={requestEmployeeId}
            onChange={setRequestEmployeeId}
            options={
              employeesQuery.data?.content.map((employee) => ({
                value: employee.employeeId,
                label: `${employee.firstName} ${employee.lastName}`,
                hint: employee.employeeCode,
              })) ?? []
            }
            loading={employeesQuery.isLoading}
          />
          <Combobox
            label="Leave type"
            name="encashment-request-type"
            value={requestTypeId}
            onChange={setRequestTypeId}
            options={typeOptions}
            loading={typesQuery.isLoading}
          />
          <TextField
            label="Days"
            name="daysRequested"
            type="number"
            min={0.5}
            step="0.5"
            value={days}
            onChange={(event) => setDays(Number(event.target.value))}
          />
        </div>
      </Modal>
    </div>
  )
}
