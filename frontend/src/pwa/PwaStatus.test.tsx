import { act, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { InstallPrompt, OfflineBanner } from './PwaStatus'

describe('PWA status UI', () => {
  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('shows the offline banner when the connection is lost', async () => {
    vi.spyOn(navigator, 'onLine', 'get').mockReturnValue(false)
    render(<OfflineBanner />)
    expect(
      screen.getByText(
        'You are offline. The app shell is available, but live HR data needs a network connection.'
      )
    ).toBeInTheDocument()
  })

  it('shows the install prompt and dismisses it', async () => {
    const user = userEvent.setup()
    const prompt = vi.fn().mockResolvedValue(undefined)
    render(<InstallPrompt />)
    const event = new Event('beforeinstallprompt') as Event & {
      prompt: () => Promise<void>
      userChoice: Promise<{ outcome: string }>
    }
    event.prompt = prompt
    event.userChoice = Promise.resolve({ outcome: 'accepted' })
    act(() => {
      window.dispatchEvent(event)
    })
    const install = await screen.findByRole('button', { name: 'Install app' })
    await user.click(install)
    expect(prompt).toHaveBeenCalled()
  })
})
