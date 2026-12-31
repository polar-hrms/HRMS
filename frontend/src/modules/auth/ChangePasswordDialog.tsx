import { useState } from 'react'
import { useMutation } from '@tanstack/react-query'
import { api } from '../../services/api'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { Modal } from '../../components/ui/Modal'
import { TextField } from '../../components/FormFields'
import { Button } from '../../components/ui/Button'

export function ChangePasswordDialog({
  open,
  onClose,
}: {
  open: boolean
  onClose: () => void
}) {
  const [currentPassword, setCurrentPassword] = useState('')
  const [newPassword, setNewPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [done, setDone] = useState(false)

  const mutation = useMutation({
    mutationFn: async () => {
      await api.post('/auth/change-password', { currentPassword, newPassword })
    },
    onSuccess: () => {
      setDone(true)
      setCurrentPassword('')
      setNewPassword('')
      setConfirmPassword('')
    },
    onError: (err) => {
      setError(apiErrorMessage(err, 'Unable to change the password.'))
    },
  })

  const close = () => {
    setError(null)
    setDone(false)
    onClose()
  }

  const submit = () => {
    setError(null)
    if (newPassword.length < 12) {
      setError('Password must be at least 12 characters.')
      return
    }
    if (newPassword.length > 72) {
      setError('Password supports up to 72 characters.')
      return
    }
    if (newPassword !== confirmPassword) {
      setError('New password and confirmation do not match.')
      return
    }
    mutation.mutate()
  }

  return (
    <Modal
      open={open}
      title="Change password"
      description="Other active sessions will be signed out."
      onClose={close}
      size="md"
      footer={
        done ? (
          <Button type="button" onClick={close}>
            Close
          </Button>
        ) : (
          <>
            <Button type="button" variant="secondary" onClick={close}>
              Cancel
            </Button>
            <Button
              type="button"
              loading={mutation.isPending}
              disabled={!currentPassword || !newPassword || !confirmPassword}
              onClick={submit}
            >
              Change password
            </Button>
          </>
        )
      }
    >
      {done ? (
        <p role="status" className="text-sm text-emerald-700">
          Password changed. Your other sessions were signed out.
        </p>
      ) : (
        <div className="space-y-4">
          {error && (
            <div role="alert" className="rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-red-800">
              {error}
            </div>
          )}
          <TextField
            label="Current password"
            name="currentPassword"
            type="password"
            autoComplete="current-password"
            value={currentPassword}
            onChange={(event) => setCurrentPassword(event.target.value)}
          />
          <TextField
            label="New password"
            name="newPassword"
            type="password"
            autoComplete="new-password"
            hint="Use 12 to 72 characters with letters, numbers and a symbol."
            value={newPassword}
            onChange={(event) => setNewPassword(event.target.value)}
          />
          <TextField
            label="Confirm new password"
            name="confirmPassword"
            type="password"
            autoComplete="new-password"
            value={confirmPassword}
            onChange={(event) => setConfirmPassword(event.target.value)}
          />
        </div>
      )}
    </Modal>
  )
}
