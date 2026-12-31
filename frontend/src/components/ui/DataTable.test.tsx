import { fireEvent, render, screen } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { DataTable, type Column } from './DataTable'

interface Row {
  id: string
  name: string
}

const columns: Column<Row>[] = [
  { key: 'name', header: 'Name', render: (row) => row.name, sortable: true },
]

describe('DataTable', () => {
  it('renders a busy skeleton while loading', () => {
    const { container } = render(
      <DataTable data={undefined} columns={columns} rowKey={(row) => row.id} loading />
    )
    expect(container.querySelector('[aria-busy="true"]')).not.toBeNull()
    expect(screen.queryByRole('columnheader', { name: 'Name' })).not.toBeInTheDocument()
  })

  it('renders the empty state with the caller copy', () => {
    render(
      <DataTable
        data={[]}
        columns={columns}
        rowKey={(row) => row.id}
        empty={{ title: 'No employees yet', description: 'Invite your first colleague.' }}
      />
    )
    expect(screen.getByText('No employees yet')).toBeInTheDocument()
    expect(screen.getByText('Invite your first colleague.')).toBeInTheDocument()
  })

  it('renders rows and calls back when a sortable header is used', () => {
    const onChange = vi.fn()
    render(
      <DataTable
        data={[
          { id: '1', name: 'Ama' },
          { id: '2', name: 'Bo' },
        ]}
        columns={columns}
        rowKey={(row) => row.id}
        sort={{ field: 'name', direction: 'asc', onChange }}
      />
    )
    expect(screen.getAllByRole('row')).toHaveLength(3)
    expect(screen.getByRole('columnheader')).toHaveAttribute('aria-sort', 'ascending')

    fireEvent.click(screen.getByRole('button', { name: 'Name' }))
    expect(onChange).toHaveBeenCalledWith('name')
  })

  it('surfaces the error state instead of data', () => {
    render(
      <DataTable
        data={[{ id: '1', name: 'Ama' }]}
        columns={columns}
        rowKey={(row) => row.id}
        error={new Error('boom')}
        onRetry={vi.fn()}
      />
    )
    expect(screen.getByRole('alert')).toBeInTheDocument()
    expect(screen.queryByText('Ama')).not.toBeInTheDocument()
  })
})
