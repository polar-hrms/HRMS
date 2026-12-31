import { useState } from 'react'
import { useMutation } from '@tanstack/react-query'
import { Button } from '../../components/ui/Button'
import { Modal } from '../../components/ui/Modal'
import { SelectField, TextAreaField, TextField } from '../../components/FormFields'
import { useToast } from '../../components/ui/toastContext'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { submitChangeRequest } from './changeRequestsApi'

const FIELDS = [
  { value: 'personalEmail', label: 'Personal email' },
  { value: 'contactNumber', label: 'Contact number' },
  { value: 'qualification', label: 'Qualification' },
  { value: 'dateOfBirth', label: 'Date of birth' },
  { value: 'profilePhotoUrl', label: 'Profile photo URL' },
]

export function ChangeRequestDialog({
  employeeId,
  open,
  onClose,
}: {
  employeeId: string
  open: boolean
  onClose: () => void
}) {
  const { push } = useToast()
  const [fieldName, setFieldName] = useState('personalEmail')
  const [newValue, setNewValue] = useState('')
  const [reason, setReason] = useState('')
  const [formError, setFormError] = useState<string | null>(null)

  const mutation = useMutation({
    mutationFn: () =>
      submitChangeRequest(employeeId, {
        fieldName,
        newValue: newValue.trim(),
        reason: reason.trim() || undefined,
      }),
    onSuccess: () => {
      push({ tone: 'success', title: 'Change request submitted for HR review.' })
      setNewValue('')
      setReason('')
      setFormError(null)
      onClose()
    },
    onError: (error) =>
      setFormError(apiErrorMessage(error, 'Unable to submit the change request.')),
  })

  return (
    <Modal
      open={open}
      title="Request a profile change"
      onClose={onClose}
      size="md"
      footer={
        <>
          <Button type="button" variant="secondary" onClick={onClose}>
            Cancel
          </Button>
          <Button
            type="button"
            loading={mutation.isPending}
            disabled={!newValue.trim()}
            onClick={() => mutation.mutate()}
          >
            Submit request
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
        <SelectField
          label="Field to change"
          name="changeRequestField"
          value={fieldName}
          onChange={setFieldName}
          options={FIELDS}
        />
        <TextField
          label="New value *"
          name="changeRequestValue"
          value={newValue}
          onChange={(event) => setNewValue(event.target.value)}
        />
        <TextAreaField
          label="Reason"
          name="changeRequestReason"
          value={reason}
          rows={3}
          onChange={setReason}
        />
      </div>
    </Modal>
  )
}
