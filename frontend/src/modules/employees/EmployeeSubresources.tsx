import { useState, type FormEvent, type ReactNode } from 'react'
import { cardClassName } from '../../components/ui/Card'
import { Button } from '../../components/ui/Button'
import { EmptyState } from '../../components/ui/EmptyState'
import { ErrorState } from '../../components/ui/ErrorState'
import { SkeletonText } from '../../components/ui/Skeleton'
import { useConfirm } from '../../components/ui/useConfirm'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { SelectField, TextField } from '../../components/FormFields'
import { Combobox } from '../../components/ui/Combobox'
import { fetchDocumentCategories } from '../platform/api'
import type {
  Address,
  AddressRequest,
  Contact,
  ContactRequest,
  EmployeeDocument,
  EmployeeDocumentRequest,
} from '../../types/employee'
import {
  createAddress,
  createContact,
  createDocument,
  deleteAddress,
  deleteContact,
  deleteDocument,
  deleteDocumentFile,
  downloadDocumentFile,
  fetchAddresses,
  fetchContacts,
  fetchDocuments,
  updateAddress,
  updateContact,
  updateDocument,
  uploadDocumentFile,
} from './api'

const cardClasses = `${cardClassName} p-4 space-y-4`

function SectionHeader({
  title,
  description,
  canWrite,
  onAdd,
}: {
  title: string
  description: string
  canWrite: boolean
  onAdd: () => void
}) {
  return (
    <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between">
      <div>
        <h2 className="text-lg font-semibold text-text-primary">{title}</h2>
        <p className="text-sm text-text-secondary">{description}</p>
      </div>
      {canWrite && (
        <Button type="button" size="sm" onClick={onAdd}>
          Add
        </Button>
      )}
    </div>
  )
}

function ErrorAlert({ message }: { message: string }) {
  return (
    <div role="alert" className="p-3 bg-red-50 border border-red-200 rounded-lg">
      <p className="text-red-800 text-sm">{message}</p>
    </div>
  )
}

function FormActions({
  pending,
  onCancel,
  label,
}: {
  pending: boolean
  onCancel: () => void
  label: string
}) {
  return (
    <div className="flex justify-end gap-2">
      <Button type="button" variant="secondary" onClick={onCancel}>
        Cancel
      </Button>
      <Button type="submit" loading={pending}>
        {label}
      </Button>
    </div>
  )
}

const emptyAddress: AddressRequest & Record<string, string> = {
  addressType: 'CURRENT',
  addressLine1: '',
  addressLine2: '',
  city: '',
  state: '',
  pinCode: '',
  country: 'IN',
}

export function EmployeeAddressesSection({
  employeeId,
  canWrite,
}: {
  employeeId: string
  canWrite: boolean
}) {
  const queryClient = useQueryClient()
  const [formOpen, setFormOpen] = useState(false)
  const [editingId, setEditingId] = useState<string | null>(null)
  const [values, setValues] = useState<Record<string, string>>({ ...emptyAddress })
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [actionError, setActionError] = useState<string | null>(null)
  const { confirm, dialog } = useConfirm()

  const query = useQuery({
    queryKey: ['employee-addresses', employeeId],
    queryFn: () => fetchAddresses(employeeId),
  })

  const saveMutation = useMutation({
    mutationFn: async (payload: AddressRequest) => {
      if (editingId) {
        await updateAddress(employeeId, editingId, payload)
      } else {
        await createAddress(employeeId, payload)
      }
    },
    onSuccess: async () => {
      setFormOpen(false)
      setEditingId(null)
      setActionError(null)
      await queryClient.invalidateQueries({ queryKey: ['employee-addresses', employeeId] })
    },
    onError: (error) => {
      setActionError(apiErrorMessage(error, 'Unable to save the address.'))
    },
  })

  const deleteMutation = useMutation({
    mutationFn: (addressId: string) => deleteAddress(employeeId, addressId),
    onSuccess: async () => {
      setActionError(null)
      await queryClient.invalidateQueries({ queryKey: ['employee-addresses', employeeId] })
    },
    onError: (error) => {
      setActionError(apiErrorMessage(error, 'Unable to delete the address.'))
    },
  })

  const openCreate = () => {
    setEditingId(null)
    setValues({ ...emptyAddress })
    setErrors({})
    setActionError(null)
    setFormOpen(true)
  }

  const openEdit = (address: Address) => {
    setEditingId(address.employeeAddressId)
    setValues({
      addressType: address.addressType,
      addressLine1: address.addressLine1,
      addressLine2: address.addressLine2 ?? '',
      city: address.city,
      state: address.state,
      pinCode: address.pinCode ?? '',
      country: address.country ?? '',
    })
    setErrors({})
    setActionError(null)
    setFormOpen(true)
  }

  const handleSubmit = (event: FormEvent) => {
    event.preventDefault()
    const nextErrors: Record<string, string> = {}
    if (!values.addressLine1?.trim()) nextErrors.addressLine1 = 'Address line 1 is required'
    if (!values.city?.trim()) nextErrors.city = 'City is required'
    if (!values.state?.trim()) nextErrors.state = 'State is required'
    if (values.pinCode && !/^[1-9][0-9]{5}$/.test(values.pinCode)) {
      nextErrors.pinCode = 'PIN code must be 6 digits and cannot start with 0'
    }
    setErrors(nextErrors)
    if (Object.keys(nextErrors).length > 0) return
    saveMutation.mutate({
      addressType: values.addressType === 'PERMANENT' ? 'PERMANENT' : 'CURRENT',
      addressLine1: values.addressLine1?.trim() ?? '',
      addressLine2: values.addressLine2?.trim() || undefined,
      city: values.city?.trim() ?? '',
      state: values.state?.trim() ?? '',
      pinCode: values.pinCode?.trim() || undefined,
      country: values.country?.trim() || undefined,
    })
  }

  return (
    <section className={cardClasses} aria-label="Employee addresses">
      {dialog}
      <SectionHeader
        title="Addresses"
        description="Current and permanent address records."
        canWrite={canWrite}
        onAdd={openCreate}
      />
      {actionError && <ErrorAlert message={actionError} />}

      {formOpen && (
        <form
          onSubmit={handleSubmit}
          aria-label={editingId ? 'Edit address' : 'Add address'}
          className="border border-border-default rounded-lg p-4 space-y-4"
        >
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <SelectField
              label="Address type *"
              name="addressType"
              value={values.addressType ?? 'CURRENT'}
              options={[
                { value: 'CURRENT', label: 'Current' },
                { value: 'PERMANENT', label: 'Permanent' },
              ]}
              onChange={(value) => setValues((current) => ({ ...current, addressType: value }))}
            />
            <TextField
              label="Address line 1 *"
              name="addressLine1"
              value={values.addressLine1 ?? ''}
              maxLength={200}
              error={errors.addressLine1}
              onChange={(event) =>
                setValues((current) => ({ ...current, addressLine1: event.target.value }))
              }
            />
            <TextField
              label="Address line 2"
              name="addressLine2"
              value={values.addressLine2 ?? ''}
              maxLength={200}
              onChange={(event) =>
                setValues((current) => ({ ...current, addressLine2: event.target.value }))
              }
            />
            <TextField
              label="City *"
              name="city"
              value={values.city ?? ''}
              maxLength={100}
              error={errors.city}
              onChange={(event) =>
                setValues((current) => ({ ...current, city: event.target.value }))
              }
            />
            <TextField
              label="State *"
              name="state"
              value={values.state ?? ''}
              maxLength={100}
              error={errors.state}
              onChange={(event) =>
                setValues((current) => ({ ...current, state: event.target.value }))
              }
            />
            <TextField
              label="PIN code"
              name="pinCode"
              value={values.pinCode ?? ''}
              maxLength={6}
              error={errors.pinCode}
              onChange={(event) =>
                setValues((current) => ({ ...current, pinCode: event.target.value }))
              }
            />
            <TextField
              label="Country code"
              name="country"
              value={values.country ?? ''}
              maxLength={2}
              hint="Two-letter ISO code, for example IN"
              onChange={(event) =>
                setValues((current) => ({ ...current, country: event.target.value }))
              }
            />
          </div>
          <FormActions
            pending={saveMutation.isPending}
            onCancel={() => setFormOpen(false)}
            label={editingId ? 'Save address' : 'Add address'}
          />
        </form>
      )}

      {query.isLoading && <SkeletonText lines={2} />}
      {query.isError && (
        <ErrorState
          compact
          error={query.error}
          fallback="Unable to load addresses."
          onRetry={() => query.refetch()}
        />
      )}
      {query.data && query.data.length === 0 && !formOpen && (
        <p className="text-sm text-text-muted">No addresses recorded.</p>
      )}
      {query.data && query.data.length > 0 && (
        <ul className="divide-y divide-border-subtle">
          {query.data.map((address) => (
            <li key={address.employeeAddressId} className="py-3 flex justify-between gap-4">
              <div className="text-sm">
                <p className="font-medium text-text-primary">
                  {address.addressType === 'CURRENT' ? 'Current' : 'Permanent'}
                </p>
                <p className="text-text-secondary">
                  {[address.addressLine1, address.addressLine2, address.city, address.state]
                    .filter(Boolean)
                    .join(', ')}
                  {address.pinCode ? ` · ${address.pinCode}` : ''}
                </p>
                {address.country && <p className="text-text-muted">{address.country}</p>}
              </div>
              {canWrite && (
                <div className="flex items-start gap-1 whitespace-nowrap">
                  <Button variant="ghost" size="sm" onClick={() => openEdit(address)}>
                    Edit
                  </Button>
                  <Button
                    variant="destructive"
                    size="sm"
                    onClick={async () => {
                      const confirmed = await confirm({
                        title: 'Delete address?',
                        description: 'This removes the address from the employee record.',
                        confirmLabel: 'Delete',
                        tone: 'destructive',
                      })
                      if (confirmed) {
                        deleteMutation.mutate(address.employeeAddressId)
                      }
                    }}
                  >
                    Delete
                  </Button>
                </div>
              )}
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}

const emptyContact: Record<string, string> = {
  contactType: 'PERSONAL_PHONE',
  contactValue: '',
  contactName: '',
  relationship: '',
}

const CONTACT_LABELS: Record<string, string> = {
  PERSONAL_EMAIL: 'Personal email',
  PERSONAL_PHONE: 'Personal phone',
  EMERGENCY: 'Emergency contact',
}

export function EmployeeContactsSection({
  employeeId,
  canWrite,
}: {
  employeeId: string
  canWrite: boolean
}) {
  const queryClient = useQueryClient()
  const [formOpen, setFormOpen] = useState(false)
  const [editingId, setEditingId] = useState<string | null>(null)
  const [values, setValues] = useState<Record<string, string>>({ ...emptyContact })
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [actionError, setActionError] = useState<string | null>(null)
  const { confirm, dialog } = useConfirm()

  const query = useQuery({
    queryKey: ['employee-contacts', employeeId],
    queryFn: () => fetchContacts(employeeId),
  })

  const saveMutation = useMutation({
    mutationFn: async (payload: ContactRequest) => {
      if (editingId) {
        await updateContact(employeeId, editingId, payload)
      } else {
        await createContact(employeeId, payload)
      }
    },
    onSuccess: async () => {
      setFormOpen(false)
      setEditingId(null)
      setActionError(null)
      await queryClient.invalidateQueries({ queryKey: ['employee-contacts', employeeId] })
    },
    onError: (error) => {
      setActionError(apiErrorMessage(error, 'Unable to save the contact.'))
    },
  })

  const deleteMutation = useMutation({
    mutationFn: (contactId: string) => deleteContact(employeeId, contactId),
    onSuccess: async () => {
      setActionError(null)
      await queryClient.invalidateQueries({ queryKey: ['employee-contacts', employeeId] })
    },
    onError: (error) => {
      setActionError(apiErrorMessage(error, 'Unable to delete the contact.'))
    },
  })

  const openCreate = () => {
    setEditingId(null)
    setValues({ ...emptyContact })
    setErrors({})
    setActionError(null)
    setFormOpen(true)
  }

  const openEdit = (contact: Contact) => {
    setEditingId(contact.employeeContactId)
    setValues({
      contactType: contact.contactType,
      contactValue: contact.contactValue,
      contactName: contact.contactName ?? '',
      relationship: contact.relationship ?? '',
    })
    setErrors({})
    setActionError(null)
    setFormOpen(true)
  }

  const handleSubmit = (event: FormEvent) => {
    event.preventDefault()
    const nextErrors: Record<string, string> = {}
    const contactValue = values.contactValue?.trim() ?? ''
    if (!contactValue) {
      nextErrors.contactValue = 'Contact value is required'
    } else if (
      values.contactType === 'PERSONAL_EMAIL' &&
      !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(contactValue)
    ) {
      nextErrors.contactValue = 'A personal email contact must contain a valid email address'
    }
    if (values.contactType === 'EMERGENCY' && !values.contactName?.trim()) {
      nextErrors.contactName = 'An emergency contact requires a contact name'
    }
    setErrors(nextErrors)
    if (Object.keys(nextErrors).length > 0) return
    saveMutation.mutate({
      contactType:
        values.contactType === 'PERSONAL_EMAIL' || values.contactType === 'EMERGENCY'
          ? values.contactType
          : 'PERSONAL_PHONE',
      contactValue,
      contactName: values.contactName?.trim() || undefined,
      relationship: values.relationship?.trim() || undefined,
    })
  }

  return (
    <section className={cardClasses} aria-label="Employee contacts">
      {dialog}
      <SectionHeader
        title="Contacts"
        description="Personal email, phone, and emergency contacts."
        canWrite={canWrite}
        onAdd={openCreate}
      />
      {actionError && <ErrorAlert message={actionError} />}

      {formOpen && (
        <form
          onSubmit={handleSubmit}
          aria-label={editingId ? 'Edit contact' : 'Add contact'}
          className="border border-border-default rounded-lg p-4 space-y-4"
        >
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <SelectField
              label="Contact type *"
              name="contactType"
              value={values.contactType ?? 'PERSONAL_PHONE'}
              options={[
                { value: 'PERSONAL_EMAIL', label: 'Personal email' },
                { value: 'PERSONAL_PHONE', label: 'Personal phone' },
                { value: 'EMERGENCY', label: 'Emergency contact' },
              ]}
              onChange={(value) => setValues((current) => ({ ...current, contactType: value }))}
            />
            <TextField
              label="Contact value *"
              name="contactValue"
              value={values.contactValue ?? ''}
              maxLength={255}
              error={errors.contactValue}
              hint="Email address or phone number"
              onChange={(event) =>
                setValues((current) => ({ ...current, contactValue: event.target.value }))
              }
            />
            <TextField
              label="Contact name"
              name="contactName"
              value={values.contactName ?? ''}
              maxLength={150}
              error={errors.contactName}
              onChange={(event) =>
                setValues((current) => ({ ...current, contactName: event.target.value }))
              }
            />
            <TextField
              label="Relationship"
              name="relationship"
              value={values.relationship ?? ''}
              maxLength={50}
              onChange={(event) =>
                setValues((current) => ({ ...current, relationship: event.target.value }))
              }
            />
          </div>
          <FormActions
            pending={saveMutation.isPending}
            onCancel={() => setFormOpen(false)}
            label={editingId ? 'Save contact' : 'Add contact'}
          />
        </form>
      )}

      {query.isLoading && <SkeletonText lines={2} />}
      {query.isError && (
        <ErrorState
          compact
          error={query.error}
          fallback="Unable to load contacts."
          onRetry={() => query.refetch()}
        />
      )}
      {query.data && query.data.length === 0 && !formOpen && (
        <p className="text-sm text-text-muted">No contacts recorded.</p>
      )}
      {query.data && query.data.length > 0 && (
        <ul className="divide-y divide-border-subtle">
          {query.data.map((contact) => (
            <li key={contact.employeeContactId} className="py-3 flex justify-between gap-4">
              <div className="text-sm">
                <p className="font-medium text-text-primary">
                  {CONTACT_LABELS[contact.contactType] ?? contact.contactType}
                </p>
                <p className="text-text-secondary">{contact.contactValue}</p>
                {(contact.contactName || contact.relationship) && (
                  <p className="text-text-muted">
                    {[contact.contactName, contact.relationship].filter(Boolean).join(' · ')}
                  </p>
                )}
              </div>
              {canWrite && (
                <div className="flex items-start gap-1 whitespace-nowrap">
                  <Button variant="ghost" size="sm" onClick={() => openEdit(contact)}>
                    Edit
                  </Button>
                  <Button
                    variant="destructive"
                    size="sm"
                    onClick={async () => {
                      const confirmed = await confirm({
                        title: 'Delete contact?',
                        description: 'This removes the emergency contact from the employee record.',
                        confirmLabel: 'Delete',
                        tone: 'destructive',
                      })
                      if (confirmed) {
                        deleteMutation.mutate(contact.employeeContactId)
                      }
                    }}
                  >
                    Delete
                  </Button>
                </div>
              )}
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}

const emptyDocument: Record<string, string> = {
  documentCategoryId: '',
  documentName: '',
  documentUrl: '',
  issuedDate: '',
  expiryDate: '',
}

export function EmployeeDocumentsSection({
  employeeId,
  canWrite,
}: {
  employeeId: string
  canWrite: boolean
}) {
  const queryClient = useQueryClient()
  const [formOpen, setFormOpen] = useState(false)
  const [editingId, setEditingId] = useState<string | null>(null)
  const [values, setValues] = useState<Record<string, string>>({ ...emptyDocument })
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [actionError, setActionError] = useState<string | null>(null)
  const { confirm, dialog } = useConfirm()

  const query = useQuery({
    queryKey: ['employee-documents', employeeId],
    queryFn: () => fetchDocuments(employeeId),
  })

  const categoriesQuery = useQuery({
    queryKey: ['platform-document-categories'],
    queryFn: fetchDocumentCategories,
  })
  const categoryOptions = (categoriesQuery.data ?? [])
    .filter((category) => category.active)
    .map((category) => ({ value: category.id, label: category.name }))

  const saveMutation = useMutation({
    mutationFn: async (payload: EmployeeDocumentRequest) => {
      if (editingId) {
        await updateDocument(employeeId, editingId, payload)
      } else {
        await createDocument(employeeId, payload)
      }
    },
    onSuccess: async () => {
      setFormOpen(false)
      setEditingId(null)
      setActionError(null)
      await queryClient.invalidateQueries({ queryKey: ['employee-documents', employeeId] })
    },
    onError: (error) => {
      setActionError(apiErrorMessage(error, 'Unable to save the document.'))
    },
  })

  const deleteMutation = useMutation({
    mutationFn: (documentId: string) => deleteDocument(employeeId, documentId),
    onSuccess: async () => {
      setActionError(null)
      await queryClient.invalidateQueries({ queryKey: ['employee-documents', employeeId] })
    },
    onError: (error) => {
      setActionError(apiErrorMessage(error, 'Unable to delete the document.'))
    },
  })

  const uploadFileMutation = useMutation({
    mutationFn: ({ documentId, file }: { documentId: string; file: File }) =>
      uploadDocumentFile(employeeId, documentId, file),
    onSuccess: async () => {
      setActionError(null)
      await queryClient.invalidateQueries({ queryKey: ['employee-documents', employeeId] })
    },
    onError: (error) => {
      setActionError(apiErrorMessage(error, 'Unable to upload the document file.'))
    },
  })

  const deleteFileMutation = useMutation({
    mutationFn: (documentId: string) => deleteDocumentFile(employeeId, documentId),
    onSuccess: async () => {
      setActionError(null)
      await queryClient.invalidateQueries({ queryKey: ['employee-documents', employeeId] })
    },
    onError: (error) => {
      setActionError(apiErrorMessage(error, 'Unable to remove the document file.'))
    },
  })

  const downloadFileMutation = useMutation({
    mutationFn: async (document: EmployeeDocument) => {
      const blob = await downloadDocumentFile(employeeId, document.employeeDocumentId)
      return { blob, filename: document.file?.fileName ?? 'document' }
    },
    onSuccess: ({ blob, filename }) => {
      const objectUrl = URL.createObjectURL(blob)
      const anchor = document.createElement('a')
      anchor.href = objectUrl
      anchor.download = filename
      document.body.appendChild(anchor)
      anchor.click()
      anchor.remove()
      URL.revokeObjectURL(objectUrl)
    },
    onError: (error) => {
      setActionError(apiErrorMessage(error, 'Unable to download the document file.'))
    },
  })

  const openCreate = () => {
    setEditingId(null)
    setValues({ ...emptyDocument })
    setErrors({})
    setActionError(null)
    setFormOpen(true)
  }

  const openEdit = (document: EmployeeDocument) => {
    setEditingId(document.employeeDocumentId)
    setValues({
      documentCategoryId: document.documentCategoryId ?? '',
      documentName: document.documentName,
      documentUrl: document.documentUrl,
      issuedDate: document.issuedDate ?? '',
      expiryDate: document.expiryDate ?? '',
    })
    setErrors({})
    setActionError(null)
    setFormOpen(true)
  }

  const handleSubmit = (event: FormEvent) => {
    event.preventDefault()
    const nextErrors: Record<string, string> = {}
    if (!values.documentCategoryId) {
      nextErrors.documentCategoryId = 'Document category is required'
    }
    if (!values.documentName?.trim()) nextErrors.documentName = 'Document name is required'
    if (!values.documentUrl?.trim()) nextErrors.documentUrl = 'Document URL is required'
    if (
      values.issuedDate &&
      values.expiryDate &&
      new Date(values.expiryDate) < new Date(values.issuedDate)
    ) {
      nextErrors.expiryDate = 'Expiry date cannot be before the issued date'
    }
    setErrors(nextErrors)
    if (Object.keys(nextErrors).length > 0) return
    saveMutation.mutate({
      documentCategoryId: values.documentCategoryId || undefined,
      documentName: values.documentName?.trim() ?? '',
      documentUrl: values.documentUrl?.trim() ?? '',
      issuedDate: values.issuedDate || undefined,
      expiryDate: values.expiryDate || undefined,
    })
  }

  return (
    <section className={cardClasses} aria-label="Employee documents">
      {dialog}
      <SectionHeader
        title="Documents"
        description="Employee document metadata with optional tenant-scoped file upload (PDF, PNG or JPEG up to 5 MB)."
        canWrite={canWrite}
        onAdd={openCreate}
      />
      {actionError && <ErrorAlert message={actionError} />}

      {formOpen && (
        <form
          onSubmit={handleSubmit}
          aria-label={editingId ? 'Edit document' : 'Add document'}
          className="border border-border-default rounded-lg p-4 space-y-4"
        >
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <Combobox
              label="Document category *"
              name="documentCategoryId"
              value={values.documentCategoryId ?? ''}
              options={categoryOptions}
              placeholder="Select a category"
              loading={categoriesQuery.isLoading}
              error={errors.documentCategoryId}
              onChange={(value) =>
                setValues((current) => ({ ...current, documentCategoryId: value }))
              }
            />
            <TextField
              label="Document name *"
              name="documentName"
              value={values.documentName ?? ''}
              maxLength={200}
              error={errors.documentName}
              onChange={(event) =>
                setValues((current) => ({ ...current, documentName: event.target.value }))
              }
            />
            <TextField
              label="Document URL *"
              name="documentUrl"
              value={values.documentUrl ?? ''}
              maxLength={500}
              placeholder="https://files.example.com/document.pdf"
              error={errors.documentUrl}
              onChange={(event) =>
                setValues((current) => ({ ...current, documentUrl: event.target.value }))
              }
            />
            <TextField
              label="Issued date"
              name="issuedDate"
              type="date"
              value={values.issuedDate ?? ''}
              onChange={(event) =>
                setValues((current) => ({ ...current, issuedDate: event.target.value }))
              }
            />
            <TextField
              label="Expiry date"
              name="expiryDate"
              type="date"
              value={values.expiryDate ?? ''}
              error={errors.expiryDate}
              onChange={(event) =>
                setValues((current) => ({ ...current, expiryDate: event.target.value }))
              }
            />
          </div>
          <FormActions
            pending={saveMutation.isPending}
            onCancel={() => setFormOpen(false)}
            label={editingId ? 'Save document' : 'Add document'}
          />
        </form>
      )}

      {query.isLoading && <SkeletonText lines={2} />}
      {query.isError && (
        <ErrorState
          compact
          error={query.error}
          fallback="Unable to load documents."
          onRetry={() => query.refetch()}
        />
      )}
      {query.data && query.data.length === 0 && !formOpen && (
        <EmptyState
          title="No documents recorded."
          description="Link a document category and URL to start the employee document register."
          action={canWrite ? { label: 'Add document', onClick: openCreate } : undefined}
        />
      )}
      {query.data && query.data.length > 0 && (
        <ul className="divide-y divide-border-subtle">
          {query.data.map((document) => (
            <li key={document.employeeDocumentId} className="py-3 flex justify-between gap-4">
              <div className="text-sm">
                <p className="font-medium text-text-primary">
                  {document.documentName}{' '}
                  <span className="text-xs font-mono text-text-muted">
                    {document.documentCategoryName ?? document.documentType}
                  </span>
                </p>
                <a
                  href={document.documentUrl}
                  target="_blank"
                  rel="noreferrer"
                  className="text-brand-blue underline break-all"
                >
                  {document.documentUrl}
                </a>
                {(document.issuedDate || document.expiryDate) && (
                  <p className="text-text-muted">
                    {document.issuedDate ? `Issued ${document.issuedDate}` : 'No issue date'}
                    {' · '}
                    {document.expiryDate ? `Expires ${document.expiryDate}` : 'No expiry'}
                  </p>
                )}
                {document.file && (
                  <p className="text-text-muted">
                    File: {document.file.fileName} ({Math.max(1, Math.ceil(document.file.sizeBytes / 1024))} KB)
                  </p>
                )}
              </div>
              <div className="flex flex-wrap items-start gap-1 whitespace-nowrap">
                {document.file && (
                  <>
                    <Button
                      variant="secondary"
                      size="sm"
                      loading={downloadFileMutation.isPending}
                      onClick={() => downloadFileMutation.mutate(document)}
                    >
                      Download file
                    </Button>
                    {canWrite && (
                      <Button
                        variant="ghost"
                        size="sm"
                        loading={deleteFileMutation.isPending}
                        onClick={() => deleteFileMutation.mutate(document.employeeDocumentId)}
                      >
                        Remove file
                      </Button>
                    )}
                  </>
                )}
                {canWrite && (
                  <label className="inline-flex cursor-pointer items-center rounded-md border border-border-default px-2 py-1 text-xs font-medium text-text-primary hover:bg-surface-muted">
                    {document.file ? 'Replace file' : 'Upload file'}
                    <input
                      type="file"
                      accept=".pdf,.png,.jpg,.jpeg"
                      className="sr-only"
                      aria-label={`Upload file for ${document.documentName}`}
                      onChange={(event) => {
                        const file = event.target.files?.[0]
                        if (file) {
                          uploadFileMutation.mutate({
                            documentId: document.employeeDocumentId,
                            file,
                          })
                        }
                        event.target.value = ''
                      }}
                    />
                  </label>
                )}
                {canWrite && (
                <>
                  <Button variant="ghost" size="sm" onClick={() => openEdit(document)}>
                    Edit
                  </Button>
                  <Button
                    variant="destructive"
                    size="sm"
                    onClick={async () => {
                      const confirmed = await confirm({
                        title: 'Delete document?',
                        description: 'This permanently removes the document from the employee record.',
                        confirmLabel: 'Delete',
                        tone: 'destructive',
                      })
                      if (confirmed) {
                        deleteMutation.mutate(document.employeeDocumentId)
                      }
                    }}
                  >
                    Delete
                  </Button>
                </>
              )}
              </div>
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}

export function EmployeeSubresources({
  employeeId,
  canWrite,
}: {
  employeeId: string
  canWrite: boolean
}): ReactNode {
  return (
    <div className="space-y-4">
      <EmployeeAddressesSection employeeId={employeeId} canWrite={canWrite} />
      <EmployeeContactsSection employeeId={employeeId} canWrite={canWrite} />
      <EmployeeDocumentsSection employeeId={employeeId} canWrite={canWrite} />
    </div>
  )
}
