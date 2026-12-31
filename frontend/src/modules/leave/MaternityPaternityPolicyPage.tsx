import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { PageHeader } from '../../components/ui/PageHeader'
import { Card, CardHeader } from '../../components/ui/Card'
import { Combobox } from '../../components/ui/Combobox'
import { Skeleton } from '../../components/ui/Skeleton'
import { useToast } from '../../components/ui/toastContext'
import { useAuth } from '../../auth/AuthContext'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { TextField } from '../../components/FormFields'
import {
  fetchLeaveTypes,
  fetchMaternityPaternityPolicy,
  updateMaternityPaternityPolicy,
} from './api'
import type { MaternityPaternityPolicy } from './types'

function StatutoryForm({
  initial,
  canWrite,
}: {
  initial: MaternityPaternityPolicy | null
  canWrite: boolean
}) {
  const { push } = useToast()
  const queryClient = useQueryClient()
  const [leaveTypeId, setLeaveTypeId] = useState(initial?.leaveTypeId ?? '')
  const [maxWeeks, setMaxWeeks] = useState(initial?.maxWeeks ?? 26)
  const [eligibilityMonths, setEligibilityMonths] = useState(
    initial?.eligibilityMonths ?? 12,
  )
  const [salaryPercent, setSalaryPercent] = useState(
    initial?.salaryPercent ?? 100,
  )
  const [requiresMedicalCertificate, setRequiresMedicalCertificate] = useState(
    initial?.requiresMedicalCertificate ?? true,
  )
  const [preDeliveryWeeks, setPreDeliveryWeeks] = useState(
    initial?.preDeliveryWeeks ?? 8,
  )
  const [postDeliveryWeeks, setPostDeliveryWeeks] = useState(
    initial?.postDeliveryWeeks ?? 18,
  )
  const [active, setActive] = useState(initial?.active ?? true)

  const typesQuery = useQuery({
    queryKey: ['leave-types', 'statutory'],
    queryFn: () => fetchLeaveTypes(true),
  })

  const saveMutation = useMutation({
    mutationFn: () =>
      updateMaternityPaternityPolicy({
        leaveTypeId,
        maxWeeks,
        eligibilityMonths,
        salaryPercent,
        requiresMedicalCertificate,
        preDeliveryWeeks,
        postDeliveryWeeks,
        active,
      }),
    onSuccess: () => {
      push({ tone: 'success', title: 'Statutory leave policy saved.' })
      queryClient.invalidateQueries({ queryKey: ['maternity-paternity-policy'] })
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to save the statutory policy.',
        description: apiErrorMessage(error, 'Check the week and month values.'),
      }),
  })

  return (
    <Card>
      <CardHeader
        title="Statutory configuration"
        description="Indian statutory defaults are pre-filled; adjust them to your organisation's policy."
      />
      <div className="mt-4 grid gap-4 sm:grid-cols-2">
        <div className="sm:col-span-2">
          <Combobox
            label="Leave type"
            name="statutory-leave-type"
            value={leaveTypeId}
            onChange={setLeaveTypeId}
            options={
              typesQuery.data?.map((type) => ({
                value: type.leaveTypeId,
                label: `${type.leaveTypeCode} · ${type.leaveTypeName}`,
              })) ?? []
            }
            placeholder="Select maternity or paternity leave"
            loading={typesQuery.isLoading}
            disabled={!canWrite}
          />
        </div>
        <TextField
          label="Maximum weeks"
          name="maxWeeks"
          type="number"
          min={1}
          max={104}
          value={maxWeeks}
          disabled={!canWrite}
          onChange={(event) => setMaxWeeks(Number(event.target.value))}
        />
        <TextField
          label="Eligibility (months)"
          name="eligibilityMonths"
          type="number"
          min={0}
          max={120}
          value={eligibilityMonths}
          disabled={!canWrite}
          onChange={(event) =>
            setEligibilityMonths(Number(event.target.value))
          }
        />
        <TextField
          label="Salary paid (%)"
          name="salaryPercent"
          type="number"
          min={0.01}
          max={100}
          step="0.01"
          value={salaryPercent}
          disabled={!canWrite}
          onChange={(event) => setSalaryPercent(Number(event.target.value))}
        />
        <TextField
          label="Pre-delivery weeks"
          name="preDeliveryWeeks"
          type="number"
          min={0}
          max={52}
          value={preDeliveryWeeks}
          disabled={!canWrite}
          onChange={(event) =>
            setPreDeliveryWeeks(Number(event.target.value))
          }
        />
        <TextField
          label="Post-delivery weeks"
          name="postDeliveryWeeks"
          type="number"
          min={0}
          max={52}
          value={postDeliveryWeeks}
          disabled={!canWrite}
          onChange={(event) =>
            setPostDeliveryWeeks(Number(event.target.value))
          }
        />
        <div className="flex flex-wrap items-center gap-4 border-t border-border-subtle pt-4 sm:col-span-2">
          <label className="flex items-center gap-2 text-sm text-text-secondary">
            <input
              type="checkbox"
              checked={requiresMedicalCertificate}
              disabled={!canWrite}
              onChange={(event) =>
                setRequiresMedicalCertificate(event.target.checked)
              }
            />
            Medical certificate required
          </label>
          <label className="flex items-center gap-2 text-sm text-text-secondary">
            <input
              type="checkbox"
              checked={active}
              disabled={!canWrite}
              onChange={(event) => setActive(event.target.checked)}
            />
            Active
          </label>
        </div>
      </div>
      {canWrite && (
        <div className="mt-5 flex justify-end">
          <button
            type="button"
            className="rounded-lg bg-brand-blue px-4 py-2 text-sm font-medium text-white disabled:opacity-60"
            disabled={saveMutation.isPending || !leaveTypeId}
            onClick={() => saveMutation.mutate()}
          >
            Save statutory policy
          </button>
        </div>
      )}
    </Card>
  )
}

export function MaternityPaternityPolicyPage() {
  const { user } = useAuth()
  const canWrite = user?.permissions.includes('LEAVE_POLICY_WRITE') ?? false
  const policyQuery = useQuery({
    queryKey: ['maternity-paternity-policy'],
    queryFn: fetchMaternityPaternityPolicy,
  })

  return (
    <div className="max-w-4xl space-y-4">
      <PageHeader
        title="Maternity & paternity policy"
        description="Statutory entitlement for the selected leave type. This is separate from the general leave policy."
        actions={
          <Link
            to="/dashboard/leave/policies"
            className="rounded-lg border border-border-default px-4 py-2 text-sm"
          >
            Leave policies
          </Link>
        }
      />

      {policyQuery.isLoading ? (
        <Card>
          <Skeleton className="h-52 w-full" />
        </Card>
      ) : (
        <StatutoryForm
          key={policyQuery.data?.statutoryPolicyId ?? 'new'}
          initial={policyQuery.data ?? null}
          canWrite={canWrite}
        />
      )}
    </div>
  )
}
