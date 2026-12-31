import { act, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { SearchInput } from './SearchInput'

describe('SearchInput', () => {
  afterEach(() => {
    vi.useRealTimers()
  })

  it('debounces typing and exposes an accessible label', () => {
    vi.useFakeTimers()
    const onChange = vi.fn()
    render(<SearchInput value="" onChange={onChange} label="Search employees" delay={300} />)

    const input = screen.getByRole('searchbox', { name: 'Search employees' })
    fireEvent.change(input, { target: { value: 'ama' } })
    expect(onChange).not.toHaveBeenCalled()

    act(() => {
      vi.advanceTimersByTime(300)
    })
    expect(onChange).toHaveBeenCalledWith('ama')
  })

  it('calls onChange immediately when delay is zero', () => {
    const onChange = vi.fn()
    render(<SearchInput value="" onChange={onChange} label="Search" delay={0} />)
    fireEvent.change(screen.getByRole('searchbox', { name: 'Search' }), {
      target: { value: 'bo' },
    })
    expect(onChange).toHaveBeenCalledWith('bo')
  })

  it('clears the field and the term', () => {
    const onChange = vi.fn()
    render(<SearchInput value="ama" onChange={onChange} label="Search" delay={0} />)
    fireEvent.click(screen.getByRole('button', { name: 'Clear search' }))
    expect(onChange).toHaveBeenCalledWith('')
    expect(screen.getByRole('searchbox', { name: 'Search' })).toHaveValue('')
  })

  it('centres the search icon and clear button in the input wrapper', () => {
    const { container } = render(
      <SearchInput value="ama" onChange={vi.fn()} label="Search" />,
    )
    const wrapper = container.firstElementChild
    expect(wrapper).toHaveClass('relative')
    const icon = container.querySelector('svg')
    expect(icon).toHaveClass('absolute', 'left-3', 'top-1/2', '-translate-y-1/2')
    const clear = screen.getByRole('button', { name: 'Clear search' })
    expect(clear).toHaveClass('absolute', 'right-2', 'top-1/2', '-translate-y-1/2')
  })
})
