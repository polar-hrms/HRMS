import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { EmployeeDocumentsSection } from './EmployeeSubresources'
import * as api from './api'
import type { EmployeeDocument } from '../../types/employee'

vi.mock('./api', () => ({
  fetchDocuments: vi.fn(),
  createDocument: vi.fn(),
  updateDocument: vi.fn(),
  deleteDocument: vi.fn(),
  uploadDocumentFile: vi.fn(),
  downloadDocumentFile: vi.fn(),
  deleteDocumentFile: vi.fn(),
  fetchAddresses: vi.fn(),
  createAddress: vi.fn(),
  updateAddress: vi.fn(),
  deleteAddress: vi.fn(),
  fetchContacts: vi.fn(),
  createContact: vi.fn(),
  updateContact: vi.fn(),
  deleteContact: vi.fn(),
}))

vi.mock('../platform/api', () => ({
  fetchDocumentCategories: vi.fn().mockResolvedValue([]),
}))

const documentWithFile: EmployeeDocument = {
  employeeDocumentId: 'doc-1',
  employeeId: 'emp-1',
  documentType: 'CONTRACT',
  documentCategoryId: null,
  documentCategoryCode: null,
  documentCategoryName: null,
  documentName: 'Employment Contract',
  documentUrl: 'https://files.example.com/contract.pdf',
  issuedDate: '2026-01-01',
  expiryDate: '2026-12-31',
  createdAt: '2026-01-01T00:00:00Z',
  updatedAt: '2026-01-01T00:00:00Z',
  file: {
    fileId: 'file-1',
    fileName: 'contract.pdf',
    contentType: 'application/pdf',
    sizeBytes: 2048,
    sha256: 'a'.repeat(64),
    uploadedAt: '2026-01-02T00:00:00Z',
    downloadUrl: '/api/v1/employees/emp-1/documents/doc-1/file',
  },
}

function renderSection(canWrite = true) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, gcTime: 0 }, mutations: { retry: false } },
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <EmployeeDocumentsSection employeeId="emp-1" canWrite={canWrite} />
    </QueryClientProvider>
  )
}

describe('EmployeeDocumentsSection file controls', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.mocked(api.fetchDocuments).mockResolvedValue([documentWithFile])
  })

  it('shows file metadata and uploads a replacement file', async () => {
    vi.mocked(api.uploadDocumentFile).mockResolvedValue(documentWithFile.file!)
    const actor = userEvent.setup()
    renderSection()

    expect(await screen.findByText(/File: contract\.pdf/)).toBeInTheDocument()
    const file = new File(['%PDF-1.4 test'], 'renewal.pdf', { type: 'application/pdf' })
    const input = screen.getByLabelText('Upload file for Employment Contract')
    await actor.upload(input, file)

    await waitFor(() => {
      expect(api.uploadDocumentFile).toHaveBeenCalledWith('emp-1', 'doc-1', file)
    })
  })

  it('downloads and deletes the attached file', async () => {
    vi.mocked(api.downloadDocumentFile).mockResolvedValue(new Blob(['%PDF-1.4 test']))
    vi.mocked(api.deleteDocumentFile).mockResolvedValue()
    const createObjectUrl = vi.fn().mockReturnValue('blob:document')
    const revokeObjectUrl = vi.fn()
    Object.assign(URL, {
      createObjectURL: createObjectUrl,
      revokeObjectURL: revokeObjectUrl,
    })
    const actor = userEvent.setup()
    renderSection()

    await actor.click(await screen.findByRole('button', { name: 'Download file' }))
    await waitFor(() => {
      expect(api.downloadDocumentFile).toHaveBeenCalledWith('emp-1', 'doc-1')
    })

    await actor.click(screen.getByRole('button', { name: 'Remove file' }))
    await waitFor(() => {
      expect(api.deleteDocumentFile).toHaveBeenCalledWith('emp-1', 'doc-1')
    })
  })
})
