import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { PageHeader } from '../../components/ui/PageHeader'
import { Card } from '../../components/ui/Card'
import { Button } from '../../components/ui/Button'
import { SelectField, TextField } from '../../components/FormFields'
import { useToast } from '../../components/ui/toastContext'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import {
  createOnboardingTemplateItem,
  deleteOnboardingTemplateItem,
  fetchOnboardingTemplate,
  type OnboardingCategory,
} from './onboardingApi'

const CATEGORIES: OnboardingCategory[] = [
  'DOCUMENT',
  'IT',
  'INDUCTION',
  'PROBATION',
  'HR',
  'GENERAL',
]

export function OnboardingTemplatePage() {
  const { push } = useToast()
  const queryClient = useQueryClient()
  const [title, setTitle] = useState('')
  const [category, setCategory] = useState<OnboardingCategory>('DOCUMENT')
  const [ownerName, setOwnerName] = useState('')
  const [dueDaysOffset, setDueDaysOffset] = useState('0')

  const templateQuery = useQuery({
    queryKey: ['onboarding-template'],
    queryFn: fetchOnboardingTemplate,
  })

  const createMutation = useMutation({
    mutationFn: () =>
      createOnboardingTemplateItem({
        title: title.trim(),
        category,
        ownerName: ownerName.trim() || undefined,
        dueDaysOffset: Number(dueDaysOffset) || 0,
        sortOrder: (templateQuery.data?.length ?? 0) + 1,
      }),
    onSuccess: () => {
      push({ tone: 'success', title: 'Onboarding task added to template.' })
      setTitle('')
      setOwnerName('')
      queryClient.invalidateQueries({ queryKey: ['onboarding-template'] })
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to add the template task.',
        description: apiErrorMessage(error, 'Try again.'),
      }),
  })

  const deleteMutation = useMutation({
    mutationFn: (itemId: string) => deleteOnboardingTemplateItem(itemId),
    onSuccess: () => {
      push({ tone: 'success', title: 'Onboarding template task removed.' })
      queryClient.invalidateQueries({ queryKey: ['onboarding-template'] })
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to remove the template task.',
        description: apiErrorMessage(error, 'Try again.'),
      }),
  })

  const items = templateQuery.data ?? []

  return (
    <div className="space-y-4">
      <PageHeader
        title="Onboarding checklist template"
        description="Configure the tasks created for each new employee."
      />

      <Card className="p-4" padded={false}>
        <form
          className="grid gap-3 sm:grid-cols-2 lg:grid-cols-5 lg:items-end"
          onSubmit={(event) => {
            event.preventDefault()
            if (!title.trim()) {
              return
            }
            createMutation.mutate()
          }}
        >
          <TextField
            label="Task title *"
            name="onboardingTitle"
            value={title}
            onChange={(event) => setTitle(event.target.value)}
          />
          <SelectField
            label="Category"
            name="onboardingCategory"
            value={category}
            onChange={(value) => setCategory(value as OnboardingCategory)}
            options={CATEGORIES.map((value) => ({ value, label: value }))}
          />
          <TextField
            label="Owner"
            name="onboardingOwner"
            value={ownerName}
            onChange={(event) => setOwnerName(event.target.value)}
          />
          <TextField
            label="Due after joining (days)"
            name="onboardingDueDays"
            type="number"
            min={0}
            max={365}
            value={dueDaysOffset}
            onChange={(event) => setDueDaysOffset(event.target.value)}
          />
          <Button type="submit" loading={createMutation.isPending} disabled={!title.trim()}>
            Add task
          </Button>
        </form>
      </Card>

      <Card className="p-4" padded={false}>
        {templateQuery.isLoading ? (
          <p className="text-sm text-text-secondary">Loading onboarding template...</p>
        ) : templateQuery.isError ? (
          <div className="flex items-center gap-3">
            <p className="text-sm text-red-700">Unable to load the onboarding template.</p>
            <Button type="button" variant="secondary" onClick={() => templateQuery.refetch()}>
              Retry
            </Button>
          </div>
        ) : items.length === 0 ? (
          <p className="text-sm text-text-secondary">
            No template tasks yet. New employees receive the default checklist until you add
            tasks here.
          </p>
        ) : (
          <div className="overflow-x-auto">
            <table className="min-w-full text-sm">
              <thead>
                <tr className="border-b border-border-default text-left text-text-secondary">
                  <th className="py-2 pr-4 font-medium">Task</th>
                  <th className="py-2 pr-4 font-medium">Category</th>
                  <th className="py-2 pr-4 font-medium">Owner</th>
                  <th className="py-2 pr-4 font-medium">Due (days)</th>
                  <th className="py-2 font-medium" />
                </tr>
              </thead>
              <tbody>
                {items.map((item) => (
                  <tr key={item.itemId} className="border-b border-border-subtle">
                    <td className="py-2 pr-4 font-medium text-text-primary">{item.title}</td>
                    <td className="py-2 pr-4">{item.category}</td>
                    <td className="py-2 pr-4">{item.ownerName ?? '—'}</td>
                    <td className="py-2 pr-4">{item.dueDaysOffset}</td>
                    <td className="py-2 text-right">
                      <button
                        type="button"
                        className="text-sm font-medium text-red-700 hover:underline"
                        onClick={() => deleteMutation.mutate(item.itemId)}
                      >
                        Remove
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>
    </div>
  )
}
