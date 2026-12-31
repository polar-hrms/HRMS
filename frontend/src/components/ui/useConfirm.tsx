import { useCallback, useState, type ReactNode } from 'react'
import { ConfirmDialog } from './ConfirmDialog'

export interface ConfirmOptions {
  title: string
  description: ReactNode
  confirmLabel?: string
  tone?: 'default' | 'destructive'
}

interface PendingConfirm {
  options: ConfirmOptions
  resolve: (value: boolean) => void
}

/**
 * Promise-based replacement for `window.confirm` (FE-002):
 *
 *   const { confirm, dialog } = useConfirm()
 *   if (await confirm({ title: 'Delete?', description: '...' })) doIt()
 *   ...
 *   {dialog}
 *
 * The dialog is the shared accessible `ConfirmDialog`, so focus, Escape and the
 * safe default (Cancel) are identical everywhere.
 */
export function useConfirm() {
  const [pending, setPending] = useState<PendingConfirm | null>(null)

  const confirm = useCallback(
    (options: ConfirmOptions) =>
      new Promise<boolean>((resolve) => {
        setPending({ options, resolve })
      }),
    []
  )

  const settle = (value: boolean) => {
    pending?.resolve(value)
    setPending(null)
  }

  const dialog = pending ? (
    <ConfirmDialog
      open
      title={pending.options.title}
      description={pending.options.description}
      confirmLabel={pending.options.confirmLabel ?? 'Confirm'}
      tone={pending.options.tone}
      onConfirm={() => settle(true)}
      onCancel={() => settle(false)}
    />
  ) : null

  return { confirm, dialog }
}
