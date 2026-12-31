import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useAuth } from '../../auth/AuthContext'
import { Card } from '../../components/ui/Card'
import { Button } from '../../components/ui/Button'
import { SelectField } from '../../components/FormFields'
import { useToast } from '../../components/ui/toastContext'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import {
  acknowledgeLetter,
  downloadLetterFile,
  fetchEmployeeLetters,
  fetchLetterTemplates,
  generateLetter,
  sendLetter,
  type EmployeeLetter,
} from './lettersApi'

export function EmployeeLettersPanel({
  employeeId,
  isSelf = false,
}: {
  employeeId: string
  isSelf?: boolean
}) {
  const { user } = useAuth()
  const { push } = useToast()
  const queryClient = useQueryClient()
  const canWrite = user?.permissions.includes('EMPLOYEE_WRITE') ?? false
  const [templateId, setTemplateId] = useState('')

  const lettersQuery = useQuery({
    queryKey: ['employee-letters', employeeId],
    queryFn: () => fetchEmployeeLetters(employeeId),
  })
  const templatesQuery = useQuery({
    queryKey: ['letter-templates'],
    queryFn: fetchLetterTemplates,
    enabled: canWrite,
  })

  const refresh = () =>
    queryClient.invalidateQueries({ queryKey: ['employee-letters', employeeId] })
  const onError = (error: unknown) =>
    push({
      tone: 'error',
      title: 'Unable to update the letter.',
      description: apiErrorMessage(error, 'Try again.'),
    })

  const generateMutation = useMutation({
    mutationFn: () => generateLetter(employeeId, { templateId }),
    onSuccess: () => {
      push({ tone: 'success', title: 'Letter generated.' })
      refresh()
    },
    onError,
  })
  const sendMutation = useMutation({
    mutationFn: (letter: EmployeeLetter) => sendLetter(employeeId, letter.letterId),
    onSuccess: () => {
      push({ tone: 'success', title: 'Letter sent to the employee.' })
      refresh()
    },
    onError,
  })
  const acknowledgeMutation = useMutation({
    mutationFn: (letter: EmployeeLetter) => acknowledgeLetter(employeeId, letter.letterId),
    onSuccess: () => {
      push({ tone: 'success', title: 'Letter acknowledged.' })
      refresh()
    },
    onError,
  })
  const downloadMutation = useMutation({
    mutationFn: (letter: EmployeeLetter) => downloadLetterFile(employeeId, letter.letterId),
    onSuccess: (blob, letter) => {
      const url = URL.createObjectURL(blob)
      const anchor = document.createElement('a')
      anchor.href = url
      anchor.download = `${letter.title}.pdf`
      anchor.click()
      URL.revokeObjectURL(url)
    },
    onError,
  })

  const letters = lettersQuery.data ?? []
  const templates = templatesQuery.data ?? []

  return (
    <Card className="p-4 space-y-3" padded={false}>
      <h2 className="text-base font-semibold text-text-primary">Letters</h2>
      {canWrite && (
        <div className="flex flex-wrap items-end gap-3">
          <div className="w-64">
            <SelectField
              label="Letter template"
              name="employeeLetterTemplate"
              value={templateId}
              placeholder="Select a template"
              onChange={setTemplateId}
              options={templates
                .filter((template) => template.active)
                .map((template) => ({ value: template.templateId, label: template.name }))}
            />
          </div>
          <Button
            type="button"
            disabled={!templateId}
            loading={generateMutation.isPending}
            onClick={() => generateMutation.mutate()}
          >
            Generate letter
          </Button>
        </div>
      )}
      {lettersQuery.isLoading ? (
        <p className="text-sm text-text-secondary">Loading letters...</p>
      ) : lettersQuery.isError ? (
        <p className="text-sm text-red-700">Unable to load letters.</p>
      ) : letters.length === 0 ? (
        <p className="text-sm text-text-secondary">No letters generated for this employee.</p>
      ) : (
        <ul className="space-y-2">
          {letters.map((letter) => (
            <li
              key={letter.letterId}
              className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-border-subtle p-3"
            >
              <div>
                <p className="text-sm font-medium text-text-primary">{letter.title}</p>
                <p className="text-xs text-text-secondary">
                  {letter.letterType} · {letter.status}
                </p>
              </div>
              <div className="flex flex-wrap items-center gap-2">
                <Button
                  type="button"
                  variant="secondary"
                  onClick={() => downloadMutation.mutate(letter)}
                >
                  Download PDF
                </Button>
                {canWrite && letter.status === 'GENERATED' && (
                  <Button type="button" onClick={() => sendMutation.mutate(letter)}>
                    Send
                  </Button>
                )}
                {isSelf && letter.status === 'SENT' && (
                  <Button type="button" onClick={() => acknowledgeMutation.mutate(letter)}>
                    Acknowledge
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
