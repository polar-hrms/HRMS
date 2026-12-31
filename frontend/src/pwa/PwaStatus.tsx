import { useEffect, useState } from 'react'

interface InstallPromptEvent extends Event {
  prompt: () => Promise<void>
  userChoice: Promise<{ outcome: string }>
}

export function OfflineBanner() {
  const [online, setOnline] = useState(() =>
    typeof navigator === 'undefined' ? true : navigator.onLine
  )

  useEffect(() => {
    const handleOnline = () => setOnline(true)
    const handleOffline = () => setOnline(false)
    window.addEventListener('online', handleOnline)
    window.addEventListener('offline', handleOffline)
    return () => {
      window.removeEventListener('online', handleOnline)
      window.removeEventListener('offline', handleOffline)
    }
  }, [])

  if (online) {
    return null
  }
  return (
    <div
      role="status"
      aria-live="polite"
      className="bg-amber-100 px-4 py-2 text-center text-sm font-medium text-amber-900"
    >
      You are offline. The app shell is available, but live HR data needs a network connection.
    </div>
  )
}

export function InstallPrompt() {
  const [promptEvent, setPromptEvent] = useState<InstallPromptEvent | null>(null)
  const [dismissed, setDismissed] = useState(false)

  useEffect(() => {
    const handler = (event: Event) => {
      event.preventDefault()
      setPromptEvent(event as InstallPromptEvent)
    }
    window.addEventListener('beforeinstallprompt', handler)
    return () => window.removeEventListener('beforeinstallprompt', handler)
  }, [])

  if (!promptEvent || dismissed) {
    return null
  }
  return (
    <div className="flex flex-wrap items-center justify-center gap-3 border-b border-border-subtle bg-surface-subtle px-4 py-2 text-sm text-text-secondary">
      <span>Install POLAR HRMS on this device for faster access.</span>
      <button
        type="button"
        className="font-medium text-brand-navy hover:underline"
        onClick={() => {
          void promptEvent.prompt()
          setDismissed(true)
        }}
      >
        Install app
      </button>
      <button
        type="button"
        className="font-medium text-text-secondary hover:underline"
        onClick={() => setDismissed(true)}
      >
        Not now
      </button>
    </div>
  )
}
