import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useAuth } from '../../auth/AuthContext'
import { Card } from '../../components/ui/Card'
import { Button } from '../../components/ui/Button'
import { useToast } from '../../components/ui/toastContext'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import {
  fetchEmployeeOnboarding,
  updateOnboardingTask,
  type OnboardingTask,
} from './onboardingApi'

export function EmployeeOnboardingPanel({ employeeId }: { employeeId: string }) {
  const { user } = useAuth()
  const { push } = useToast()
  const queryClient = useQueryClient()
  const canWrite = user?.permissions.includes('EMPLOYEE_WRITE') ?? false

  const onboardingQuery = useQuery({
    queryKey: ['employee-onboarding', employeeId],
    queryFn: () => fetchEmployeeOnboarding(employeeId),
  })

  const updateMutation = useMutation({
    mutationFn: ({ task, status }: { task: OnboardingTask; status: 'COMPLETED' | 'PENDING' }) =>
      updateOnboardingTask(employeeId, task.taskId, status),
    onSuccess: () => {
      push({ tone: 'success', title: 'Onboarding task updated.' })
      queryClient.invalidateQueries({ queryKey: ['employee-onboarding', employeeId] })
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to update the onboarding task.',
        description: apiErrorMessage(error, 'Try again.'),
      }),
  })

  if (onboardingQuery.isLoading) {
    return (
      <Card className="p-4" padded={false}>
        <p className="text-sm text-text-secondary">Loading onboarding checklist...</p>
      </Card>
    )
  }
  if (onboardingQuery.isError) {
    return (
      <Card className="p-4" padded={false}>
        <p className="text-sm text-red-700">Unable to load the onboarding checklist.</p>
      </Card>
    )
  }
  const data = onboardingQuery.data
  if (!data) {
    return null
  }

  return (
    <Card className="p-4 space-y-3" padded={false}>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-base font-semibold text-text-primary">Onboarding checklist</h2>
        <p className="text-sm text-text-secondary">
          {data.completed + data.waived} of {data.total} done
        </p>
      </div>
      {data.tasks.length === 0 ? (
        <p className="text-sm text-text-secondary">No onboarding tasks for this employee.</p>
      ) : (
        <ul className="space-y-2">
          {data.tasks.map((task) => (
            <li
              key={task.taskId}
              className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-border-subtle p-3"
            >
              <div>
                <p className="text-sm font-medium text-text-primary">{task.title}</p>
                <p className="text-xs text-text-secondary">
                  {task.category}
                  {task.ownerName ? ` · Owner: ${task.ownerName}` : ''}
                  {task.dueDate ? ` · Due ${task.dueDate}` : ''}
                </p>
              </div>
              <div className="flex items-center gap-3">
                <span className="text-xs font-medium text-text-secondary">{task.status}</span>
                {task.status === 'PENDING' && canWrite && (
                  <Button
                    type="button"
                    variant="secondary"
                    onClick={() => updateMutation.mutate({ task, status: 'COMPLETED' })}
                  >
                    Mark done
                  </Button>
                )}
                {task.status !== 'PENDING' && canWrite && (
                  <Button
                    type="button"
                    variant="secondary"
                    onClick={() => updateMutation.mutate({ task, status: 'PENDING' })}
                  >
                    Reopen
                  </Button>
                )}
              </div>
            </li>
          ))}
        </ul>
      )}
    </Card>
  )
}
