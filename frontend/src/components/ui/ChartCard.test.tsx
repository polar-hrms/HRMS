import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { ChartCard } from './ChartCard'

describe('ChartCard', () => {
  it('renders the chart with a screen-reader summary', () => {
    render(
      <ChartCard title="Headcount" summary="Headcount grew from 10 to 12.">
        <div data-testid="chart" />
      </ChartCard>
    )
    expect(screen.getByRole('heading', { name: 'Headcount' })).toBeInTheDocument()
    expect(screen.getByTestId('chart')).toBeInTheDocument()
    expect(screen.getByText('Headcount grew from 10 to 12.')).toHaveClass('sr-only')
  })

  it('swaps the chart for the empty state', () => {
    render(
      <ChartCard title="Headcount" summary="No data." empty emptyMessage="Nothing recorded.">
        <div data-testid="chart" />
      </ChartCard>
    )
    expect(screen.queryByTestId('chart')).not.toBeInTheDocument()
    expect(screen.getByText('Nothing recorded.')).toBeInTheDocument()
  })
})
