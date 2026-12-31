import { render } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { Avatar } from './Avatar'

describe('Avatar', () => {
  it('shows the first initial and stays decorative', () => {
    const { container } = render(<Avatar name="asha rao" />)
    const avatar = container.firstElementChild
    expect(avatar).toHaveTextContent('A')
    expect(avatar).toHaveAttribute('aria-hidden', 'true')
  })

  it('falls back to a placeholder for an empty name', () => {
    const { container } = render(<Avatar name="   " />)
    expect(container.firstElementChild).toHaveTextContent('?')
  })
})
