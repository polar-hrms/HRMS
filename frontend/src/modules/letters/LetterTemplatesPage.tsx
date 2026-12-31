import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { PageHeader } from '../../components/ui/PageHeader'
import { Card } from '../../components/ui/Card'
import { Button } from '../../components/ui/Button'
import { SelectField, TextAreaField, TextField } from '../../components/FormFields'
import { useToast } from '../../components/ui/toastContext'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import {
  createLetterTemplate,
  deleteLetterTemplate,
  fetchLetterTemplates,
  type LetterType,
} from './lettersApi'

const LETTER_TYPES: LetterType[] = ['OFFER', 'EXPERIENCE', 'RELIEVING', 'GENERAL']

export function LetterTemplatesPage() {
  const { push } = useToast()
  const queryClient = useQueryClient()
  const [name, setName] = useState('')
  const [letterType, setLetterType] = useState<LetterType>('OFFER')
  const [subject, setSubject] = useState('')
  const [bodyTemplate, setBodyTemplate] = useState('')
  const [formError, setFormError] = useState<string | null>(null)

  const templatesQuery = useQuery({
    queryKey: ['letter-templates'],
    queryFn: fetchLetterTemplates,
  })

  const createMutation = useMutation({
    mutationFn: () =>
      createLetterTemplate({
        name: name.trim(),
        letterType,
        subject: subject.trim(),
        bodyTemplate,
      }),
    onSuccess: () => {
      push({ tone: 'success', title: 'Letter template created.' })
      setName('')
      setSubject('')
      setBodyTemplate('')
      setFormError(null)
      queryClient.invalidateQueries({ queryKey: ['letter-templates'] })
    },
    onError: (error) =>
      setFormError(apiErrorMessage(error, 'Unable to create the letter template.')),
  })

  const deleteMutation = useMutation({
    mutationFn: (templateId: string) => deleteLetterTemplate(templateId),
    onSuccess: () => {
      push({ tone: 'success', title: 'Letter template removed.' })
      queryClient.invalidateQueries({ queryKey: ['letter-templates'] })
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to remove the letter template.',
        description: apiErrorMessage(error, 'Try again.'),
      }),
  })

  const templates = templatesQuery.data ?? []

  return (
    <div className="space-y-4">
      <PageHeader
        title="Letter templates"
        description="Configure letter text with merge fields such as {{employeeName}}, {{employeeCode}} and {{companyName}}."
      />

      <Card className="p-4 space-y-3" padded={false}>
        {formError && (
          <div role="alert" className="rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-red-800">
            {formError}
          </div>
        )}
        <form
          className="space-y-3"
          onSubmit={(event) => {
            event.preventDefault()
            if (!name.trim() || !subject.trim() || !bodyTemplate.trim()) {
              return
            }
            createMutation.mutate()
          }}
        >
          <div className="grid gap-3 sm:grid-cols-3">
            <TextField
              label="Template name *"
              name="letterTemplateName"
              value={name}
              onChange={(event) => setName(event.target.value)}
            />
            <SelectField
              label="Letter type"
              name="letterTemplateType"
              value={letterType}
              onChange={(value) => setLetterType(value as LetterType)}
              options={LETTER_TYPES.map((value) => ({ value, label: value }))}
            />
            <TextField
              label="Subject *"
              name="letterTemplateSubject"
              value={subject}
              onChange={(event) => setSubject(event.target.value)}
            />
          </div>
          <TextAreaField
            label="Body template *"
            name="letterTemplateBody"
            rows={6}
            value={bodyTemplate}
            onChange={setBodyTemplate}
          />
          <Button
            type="submit"
            loading={createMutation.isPending}
            disabled={!name.trim() || !subject.trim() || !bodyTemplate.trim()}
          >
            Create template
          </Button>
        </form>
      </Card>

      <Card className="p-4" padded={false}>
        {templatesQuery.isLoading ? (
          <p className="text-sm text-text-secondary">Loading letter templates...</p>
        ) : templatesQuery.isError ? (
          <div className="flex items-center gap-3">
            <p className="text-sm text-red-700">Unable to load letter templates.</p>
            <Button type="button" variant="secondary" onClick={() => templatesQuery.refetch()}>
              Retry
            </Button>
          </div>
        ) : templates.length === 0 ? (
          <p className="text-sm text-text-secondary">No letter templates yet.</p>
        ) : (
          <div className="overflow-x-auto">
            <table className="min-w-full text-sm">
              <thead>
                <tr className="border-b border-border-default text-left text-text-secondary">
                  <th className="py-2 pr-4 font-medium">Name</th>
                  <th className="py-2 pr-4 font-medium">Type</th>
                  <th className="py-2 pr-4 font-medium">Subject</th>
                  <th className="py-2 font-medium" />
                </tr>
              </thead>
              <tbody>
                {templates.map((template) => (
                  <tr key={template.templateId} className="border-b border-border-subtle">
                    <td className="py-2 pr-4 font-medium text-text-primary">{template.name}</td>
                    <td className="py-2 pr-4">{template.letterType}</td>
                    <td className="py-2 pr-4">{template.subject}</td>
                    <td className="py-2 text-right">
                      <button
                        type="button"
                        className="text-sm font-medium text-red-700 hover:underline"
                        onClick={() => deleteMutation.mutate(template.templateId)}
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
