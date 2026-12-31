import { useMemo, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Plus } from 'lucide-react'
import { PageHeader } from '../../components/ui/PageHeader'
import { Card } from '../../components/ui/Card'
import { Button } from '../../components/ui/Button'
import { Modal } from '../../components/ui/Modal'
import { SelectField, TextAreaField, TextField } from '../../components/FormFields'
import { useToast } from '../../components/ui/toastContext'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import {
  createCustomFieldDefinition,
  deactivateCustomFieldDefinition,
  fetchCustomFieldDefinitions,
  updateCustomFieldDefinition,
  type CustomFieldDefinition,
  type CustomFieldType,
} from './customFieldsApi'

const EMPTY_FORM = {
  fieldKey: '',
  label: '',
  fieldType: 'TEXT' as CustomFieldType,
  optionsText: '',
  sectionName: '',
  required: false,
  sortOrder: '0',
  active: true,
}

export function CustomFieldsPage() {
  const { push } = useToast()
  const queryClient = useQueryClient()
  const [open, setOpen] = useState(false)
  const [editing, setEditing] = useState<CustomFieldDefinition | null>(null)
  const [form, setForm] = useState(EMPTY_FORM)
  const [formError, setFormError] = useState<string | null>(null)

  const definitionsQuery = useQuery({
    queryKey: ['org-custom-fields'],
    queryFn: fetchCustomFieldDefinitions,
  })

  const saveMutation = useMutation({
    mutationFn: async () => {
      const payload = {
        fieldKey: form.fieldKey.trim().toUpperCase(),
        label: form.label.trim(),
        fieldType: form.fieldType,
        options:
          form.fieldType === 'SELECT'
            ? form.optionsText
                .split('\n')
                .map((line) => line.trim())
                .filter(Boolean)
            : [],
        sectionName: form.sectionName.trim() || undefined,
        required: form.required,
        sortOrder: Number(form.sortOrder) || 0,
        active: form.active,
      }
      if (editing) {
        return updateCustomFieldDefinition(editing.customFieldId, payload)
      }
      return createCustomFieldDefinition(payload)
    },
    onSuccess: () => {
      push({ tone: 'success', title: 'Custom field saved.' })
      setOpen(false)
      queryClient.invalidateQueries({ queryKey: ['org-custom-fields'] })
    },
    onError: (error) => {
      setFormError(apiErrorMessage(error, 'Unable to save the custom field.'))
    },
  })

  const deactivateMutation = useMutation({
    mutationFn: (customFieldId: string) =>
      deactivateCustomFieldDefinition(customFieldId),
    onSuccess: () => {
      push({ tone: 'success', title: 'Custom field deactivated.' })
      queryClient.invalidateQueries({ queryKey: ['org-custom-fields'] })
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to deactivate the custom field.',
        description: apiErrorMessage(error, 'Try again.'),
      }),
  })

  const definitions = useMemo(
    () => definitionsQuery.data ?? [],
    [definitionsQuery.data]
  )

  const startCreate = () => {
    setEditing(null)
    setForm(EMPTY_FORM)
    setFormError(null)
    setOpen(true)
  }

  const startEdit = (definition: CustomFieldDefinition) => {
    setEditing(definition)
    setForm({
      fieldKey: definition.fieldKey,
      label: definition.label,
      fieldType: definition.fieldType,
      optionsText: definition.options.join('\n'),
      sectionName: definition.sectionName ?? '',
      required: definition.required,
      sortOrder: String(definition.sortOrder),
      active: definition.active,
    })
    setFormError(null)
    setOpen(true)
  }

  return (
    <div className="space-y-4">
      <PageHeader
        title="Custom fields"
        description="Define extra employee fields. Values appear on employee records and in the Headcount report."
        actions={
          <Button type="button" onClick={startCreate}>
            <Plus className="h-4 w-4" aria-hidden /> New field
          </Button>
        }
      />

      {formError && !open && (
        <div role="alert" className="rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-red-800">
          {formError}
        </div>
      )}

      <Card padded={false} className="p-4">
        {definitionsQuery.isLoading ? (
          <p className="text-sm text-text-secondary">Loading custom fields...</p>
        ) : definitionsQuery.isError ? (
          <div className="flex items-center gap-3">
            <p className="text-sm text-red-700">Unable to load custom fields.</p>
            <Button type="button" variant="secondary" onClick={() => definitionsQuery.refetch()}>
              Retry
            </Button>
          </div>
        ) : definitions.length === 0 ? (
          <p className="text-sm text-text-secondary">
            No custom fields yet. Create one to collect extra employee data.
          </p>
        ) : (
          <div className="overflow-x-auto">
            <table className="min-w-full text-sm">
              <thead>
                <tr className="border-b border-border-default text-left text-text-secondary">
                  <th className="py-2 pr-4 font-medium">Label</th>
                  <th className="py-2 pr-4 font-medium">Key</th>
                  <th className="py-2 pr-4 font-medium">Type</th>
                  <th className="py-2 pr-4 font-medium">Required</th>
                  <th className="py-2 pr-4 font-medium">Status</th>
                  <th className="py-2 font-medium" />
                </tr>
              </thead>
              <tbody>
                {definitions.map((definition) => (
                  <tr key={definition.customFieldId} className="border-b border-border-subtle">
                    <td className="py-2 pr-4 font-medium text-text-primary">{definition.label}</td>
                    <td className="py-2 pr-4 font-mono text-xs">{definition.fieldKey}</td>
                    <td className="py-2 pr-4">{definition.fieldType}</td>
                    <td className="py-2 pr-4">{definition.required ? 'Yes' : 'No'}</td>
                    <td className="py-2 pr-4">{definition.active ? 'Active' : 'Inactive'}</td>
                    <td className="py-2 text-right">
                      <div className="flex justify-end gap-3">
                        <button
                          type="button"
                          className="text-sm font-medium text-brand-navy hover:underline"
                          onClick={() => startEdit(definition)}
                        >
                          Edit
                        </button>
                        {definition.active && (
                          <button
                            type="button"
                            className="text-sm font-medium text-red-700 hover:underline"
                            onClick={() => deactivateMutation.mutate(definition.customFieldId)}
                          >
                            Deactivate
                          </button>
                        )}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>

      <Modal
        open={open}
        title={editing ? 'Edit custom field' : 'New custom field'}
        onClose={() => setOpen(false)}
        size="md"
        footer={
          <>
            <Button type="button" variant="secondary" onClick={() => setOpen(false)}>
              Cancel
            </Button>
            <Button
              type="button"
              loading={saveMutation.isPending}
              disabled={!form.fieldKey.trim() || !form.label.trim()}
              onClick={() => {
                setFormError(null)
                saveMutation.mutate()
              }}
            >
              Save field
            </Button>
          </>
        }
      >
        <div className="space-y-4">
          {formError && (
            <div role="alert" className="rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-red-800">
              {formError}
            </div>
          )}
          <TextField
            label="Field key *"
            name="customFieldKey"
            value={form.fieldKey}
            disabled={Boolean(editing)}
            hint="Uppercase letters, numbers and underscores. Use a letter first."
            onChange={(event) => setForm({ ...form, fieldKey: event.target.value })}
          />
          <TextField
            label="Label *"
            name="customFieldLabel"
            value={form.label}
            onChange={(event) => setForm({ ...form, label: event.target.value })}
          />
          <SelectField
            label="Type"
            name="customFieldType"
            value={form.fieldType}
            onChange={(value) =>
              setForm({ ...form, fieldType: value as CustomFieldType })
            }
            options={[
              { value: 'TEXT', label: 'Text' },
              { value: 'NUMBER', label: 'Number' },
              { value: 'DATE', label: 'Date' },
              { value: 'SELECT', label: 'Select' },
              { value: 'BOOLEAN', label: 'Yes / No' },
            ]}
          />
          {form.fieldType === 'SELECT' && (
            <TextAreaField
              label="Options"
              name="customFieldOptions"
              rows={4}
              value={form.optionsText}
              onChange={(value) => setForm({ ...form, optionsText: value })}
            />
          )}
          <TextField
            label="Section"
            name="customFieldSection"
            value={form.sectionName}
            onChange={(event) => setForm({ ...form, sectionName: event.target.value })}
          />
          <div className="flex flex-wrap items-center gap-4">
            <label className="flex items-center gap-2 text-sm text-text-secondary">
              <input
                type="checkbox"
                checked={form.required}
                onChange={(event) => setForm({ ...form, required: event.target.checked })}
              />
              Required
            </label>
            <label className="flex items-center gap-2 text-sm text-text-secondary">
              <input
                type="checkbox"
                checked={form.active}
                onChange={(event) => setForm({ ...form, active: event.target.checked })}
              />
              Active
            </label>
            <label className="flex items-center gap-2 text-sm text-text-secondary">
              Sort order
              <input
                type="number"
                className="w-20 rounded-lg border border-border-default px-2 py-1 text-sm"
                value={form.sortOrder}
                onChange={(event) => setForm({ ...form, sortOrder: event.target.value })}
              />
            </label>
          </div>
        </div>
      </Modal>
    </div>
  )
}
