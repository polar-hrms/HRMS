import { useState, type ReactNode } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { useAuth } from '../../auth/AuthContext'
import { useConfirm } from '../../components/ui/useConfirm'
import { Badge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { Modal } from '../../components/ui/Modal'
import { SelectField, TextField } from '../../components/FormFields'
import { useToast } from '../../components/ui/toastContext'
import { fetchMasterRows } from '../platform/api'
import type {
  BankAccount,
  BankAccountRequest,
  Education,
  EducationRequest,
  FamilyMember,
  FamilyMemberRequest,
  StatutoryId,
  StatutoryIdRequest,
} from '../../types/employee'
import {
  createBankAccount,
  createEducation,
  createFamilyMember,
  createStatutoryId,
  deleteBankAccount,
  deleteEducation,
  deleteFamilyMember,
  deleteStatutoryId,
  fetchBankAccounts,
  fetchEducation,
  fetchFamily,
  fetchStatutoryIds,
  updateBankAccount,
  updateEducation,
  updateFamilyMember,
  updateStatutoryId,
  verifyBankAccount,
  verifyStatutoryId,
} from './api'

const YES_NO = [
  { value: 'true', label: 'Yes' },
  { value: 'false', label: 'No' },
]

const ACCOUNT_TYPES = [
  { value: 'SAVINGS', label: 'Savings' },
  { value: 'CURRENT', label: 'Current' },
]

const ID_TYPES = [
  { value: 'PAN', label: 'PAN' },
  { value: 'AADHAAR', label: 'Aadhaar' },
  { value: 'PASSPORT', label: 'Passport' },
  { value: 'UAN', label: 'UAN' },
  { value: 'ESIC', label: 'ESIC' },
]

const RELATIONS = [
  { value: 'SPOUSE', label: 'Spouse' },
  { value: 'CHILD', label: 'Child' },
  { value: 'FATHER', label: 'Father' },
  { value: 'MOTHER', label: 'Mother' },
  { value: 'SIBLING', label: 'Sibling' },
  { value: 'OTHER', label: 'Other' },
]

function SectionShell({
  title,
  description,
  canWrite,
  addLabel,
  onAdd,
  children,
}: {
  title: string
  description: string
  canWrite: boolean
  addLabel: string
  onAdd: () => void
  children: ReactNode
}) {
  return (
    <Card className="space-y-4 p-4" padded={false}>
      <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h2 className="text-lg font-semibold text-text-primary">{title}</h2>
          <p className="text-sm text-text-secondary">{description}</p>
        </div>
        {canWrite && <Button onClick={onAdd}>{addLabel}</Button>}
      </div>
      {children}
    </Card>
  )
}

function useInvalidate(employeeId: string, key: string) {
  const queryClient = useQueryClient()
  return () => {
    void queryClient.invalidateQueries({ queryKey: [key, employeeId] })
    void queryClient.invalidateQueries({ queryKey: ['employee', employeeId] })
  }
}

/* ---------------------------------- Education --------------------------------- */

export function EmployeeEducationSection({
  employeeId,
  canWrite,
}: {
  employeeId: string
  canWrite: boolean
}) {
  const { push } = useToast()
  const { confirm, dialog } = useConfirm()
  const invalidate = useInvalidate(employeeId, 'employee-education')
  const [open, setOpen] = useState(false)
  const [editing, setEditing] = useState<Education | null>(null)
  const [values, setValues] = useState<Record<string, string>>({})

  const query = useQuery({
    queryKey: ['employee-education', employeeId],
    queryFn: () => fetchEducation(employeeId),
  })

  const saveMutation = useMutation({
    mutationFn: async (payload: EducationRequest) => {
      if (editing) {
        await updateEducation(employeeId, editing.educationId, payload)
      } else {
        await createEducation(employeeId, payload)
      }
    },
    onSuccess: () => {
      push({ tone: 'success', title: 'Education record saved.' })
      setOpen(false)
      setEditing(null)
      invalidate()
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to save education',
        description: apiErrorMessage(error, 'Check the qualification details.'),
      }),
  })

  const deleteMutation = useMutation({
    mutationFn: (educationId: string) => deleteEducation(employeeId, educationId),
    onSuccess: () => {
      push({ tone: 'success', title: 'Education record deleted.' })
      invalidate()
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to delete education',
        description: apiErrorMessage(error, 'The record could not be deleted.'),
      }),
  })

  const openCreate = () => {
    setEditing(null)
    setValues({ highest: 'false' })
    setOpen(true)
  }
  const openEdit = (record: Education) => {
    setEditing(record)
    setValues({
      degree: record.degree,
      institution: record.institution ?? '',
      fieldOfStudy: record.fieldOfStudy ?? '',
      startDate: record.startDate ?? '',
      endDate: record.endDate ?? '',
      gradeOrCgpa: record.gradeOrCgpa ?? '',
      highest: String(record.highest),
    })
    setOpen(true)
  }

  const submit = () => {
    if (!values.degree?.trim()) {
      push({ tone: 'error', title: 'Degree is required.' })
      return
    }
    saveMutation.mutate({
      degree: values.degree.trim(),
      institution: values.institution?.trim() || undefined,
      fieldOfStudy: values.fieldOfStudy?.trim() || undefined,
      startDate: values.startDate || undefined,
      endDate: values.endDate || undefined,
      gradeOrCgpa: values.gradeOrCgpa?.trim() || undefined,
      highest: values.highest === 'true',
    })
  }

  const columns: Column<Education>[] = [
    { key: 'degree', header: 'Qualification', render: (row) => row.degree },
    { key: 'institution', header: 'Institution', render: (row) => row.institution ?? '—' },
    {
      key: 'period',
      header: 'Period',
      render: (row) =>
        row.startDate || row.endDate
          ? `${row.startDate ?? '—'} → ${row.endDate ?? '—'}`
          : '—',
    },
    {
      key: 'highest',
      header: 'Highest',
      render: (row) => (row.highest ? <Badge tone="success">Highest</Badge> : '—'),
    },
    ...(canWrite
      ? [
          {
            key: 'actions',
            header: 'Actions',
            align: 'right' as const,
            render: (row: Education) => (
              <div className="flex justify-end gap-1">
                <Button variant="ghost" size="sm" onClick={() => openEdit(row)}>
                  Edit
                </Button>
                <Button
                  variant="destructive"
                  size="sm"
                  onClick={async () => {
                    if (
                      await confirm({
                        title: 'Delete education record?',
                        description: 'This cannot be undone.',
                        confirmLabel: 'Delete',
                        tone: 'destructive',
                      })
                    ) {
                      deleteMutation.mutate(row.educationId)
                    }
                  }}
                >
                  Delete
                </Button>
              </div>
            ),
          },
        ]
      : []),
  ]

  return (
    <SectionShell
      title="Education"
      description="Academic qualifications used for role fit and compliance."
      canWrite={canWrite}
      addLabel="Add qualification"
      onAdd={openCreate}
    >
      <DataTable
        data={query.data}
        columns={columns}
        rowKey={(row) => row.educationId}
        loading={query.isLoading}
        error={query.isError ? query.error : undefined}
        onRetry={() => query.refetch()}
        caption="Education records"
        empty={{ title: 'No qualifications recorded.' }}
      />

      <Modal
        open={open}
        title={editing ? 'Edit qualification' : 'Add qualification'}
        onClose={() => setOpen(false)}
        footer={
          <>
            <Button variant="secondary" onClick={() => setOpen(false)}>
              Cancel
            </Button>
            <Button onClick={submit} loading={saveMutation.isPending}>
              Save qualification
            </Button>
          </>
        }
      >
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
          <TextField
            label="Degree / qualification *"
            name="education-degree"
            value={values.degree ?? ''}
            maxLength={200}
            onChange={(event) => setValues((v) => ({ ...v, degree: event.target.value }))}
          />
          <TextField
            label="Institution"
            name="education-institution"
            value={values.institution ?? ''}
            maxLength={200}
            onChange={(event) => setValues((v) => ({ ...v, institution: event.target.value }))}
          />
          <TextField
            label="Field of study"
            name="education-field"
            value={values.fieldOfStudy ?? ''}
            maxLength={150}
            onChange={(event) => setValues((v) => ({ ...v, fieldOfStudy: event.target.value }))}
          />
          <TextField
            label="Grade / CGPA"
            name="education-grade"
            value={values.gradeOrCgpa ?? ''}
            maxLength={40}
            onChange={(event) => setValues((v) => ({ ...v, gradeOrCgpa: event.target.value }))}
          />
          <TextField
            label="Start date"
            name="education-start"
            type="date"
            value={values.startDate ?? ''}
            onChange={(event) => setValues((v) => ({ ...v, startDate: event.target.value }))}
          />
          <TextField
            label="End date"
            name="education-end"
            type="date"
            value={values.endDate ?? ''}
            onChange={(event) => setValues((v) => ({ ...v, endDate: event.target.value }))}
          />
          <SelectField
            label="Highest qualification"
            name="education-highest"
            value={values.highest ?? 'false'}
            options={YES_NO}
            onChange={(value) => setValues((v) => ({ ...v, highest: value }))}
          />
        </div>
      </Modal>
      {dialog}
    </SectionShell>
  )
}

/* ----------------------------------- Family ---------------------------------- */

export function EmployeeFamilySection({
  employeeId,
  canWrite,
}: {
  employeeId: string
  canWrite: boolean
}) {
  const { push } = useToast()
  const { confirm, dialog } = useConfirm()
  const invalidate = useInvalidate(employeeId, 'employee-family')
  const [open, setOpen] = useState(false)
  const [editing, setEditing] = useState<FamilyMember | null>(null)
  const [values, setValues] = useState<Record<string, string>>({})

  const query = useQuery({
    queryKey: ['employee-family', employeeId],
    queryFn: () => fetchFamily(employeeId),
  })

  const gendersQuery = useQuery({
    queryKey: ['platform-genders'],
    queryFn: () => fetchMasterRows('genders'),
  })
  const maritalStatusesQuery = useQuery({
    queryKey: ['platform-marital-statuses'],
    queryFn: () => fetchMasterRows('marital-statuses'),
  })
  const genderOptions = (gendersQuery.data ?? [])
    .filter((row) => row.active)
    .map((row) => ({ value: row.id, label: row.name }))
  const maritalStatusOptions = (maritalStatusesQuery.data ?? [])
    .filter((row) => row.active)
    .map((row) => ({ value: row.id, label: row.name }))

  const saveMutation = useMutation({
    mutationFn: async (payload: FamilyMemberRequest) => {
      if (editing) {
        await updateFamilyMember(employeeId, editing.familyMemberId, payload)
      } else {
        await createFamilyMember(employeeId, payload)
      }
    },
    onSuccess: () => {
      push({ tone: 'success', title: 'Family member saved.' })
      setOpen(false)
      setEditing(null)
      invalidate()
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to save the family member',
        description: apiErrorMessage(error, 'Check the family details.'),
      }),
  })

  const deleteMutation = useMutation({
    mutationFn: (familyMemberId: string) => deleteFamilyMember(employeeId, familyMemberId),
    onSuccess: () => {
      push({ tone: 'success', title: 'Family member deleted.' })
      invalidate()
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to delete the family member',
        description: apiErrorMessage(error, 'The record could not be deleted.'),
      }),
  })

  const openCreate = () => {
    setEditing(null)
    setValues({
      relation: 'SPOUSE',
      nominee: 'false',
      dependent: 'true',
      genderId: '',
      maritalStatusId: '',
    })
    setOpen(true)
  }
  const openEdit = (record: FamilyMember) => {
    setEditing(record)
    setValues({
      relation: record.relation,
      fullName: record.fullName,
      dateOfBirth: record.dateOfBirth ?? '',
      genderId: record.genderId ?? '',
      maritalStatusId: record.maritalStatusId ?? '',
      contactNumber: record.contactNumber ?? '',
      nominee: String(record.nominee),
      dependent: String(record.dependent),
      idType: record.idType ?? '',
      idValue: '',
      pfShare: String(record.nominationDetails?.pf ?? ''),
      gratuityShare: String(record.nominationDetails?.gratuity ?? ''),
    })
    setOpen(true)
  }

  const submit = () => {
    if (!values.fullName?.trim()) {
      push({ tone: 'error', title: 'Full name is required.' })
      return
    }
    const nominationDetails: Record<string, number> = {}
    if (values.pfShare) {
      nominationDetails.pf = Number(values.pfShare)
    }
    if (values.gratuityShare) {
      nominationDetails.gratuity = Number(values.gratuityShare)
    }
    saveMutation.mutate({
      relation: values.relation ?? '',
      fullName: values.fullName?.trim() ?? '',
      dateOfBirth: values.dateOfBirth || undefined,
      genderId: values.genderId || undefined,
      maritalStatusId: values.maritalStatusId || undefined,
      contactNumber: values.contactNumber?.trim() || undefined,
      nominee: values.nominee === 'true',
      dependent: values.dependent === 'true',
      idType: values.idType || undefined,
      idValue: values.idValue?.trim() || undefined,
      nominationDetails:
        Object.keys(nominationDetails).length > 0 ? nominationDetails : undefined,
    })
  }

  const columns: Column<FamilyMember>[] = [
    { key: 'name', header: 'Name', render: (row) => row.fullName },
    {
      key: 'relation',
      header: 'Relation',
      render: (row) => row.relation.replaceAll('_', ' '),
    },
    {
      key: 'flags',
      header: 'Flags',
      render: (row) => (
        <div className="flex gap-1">
          {row.dependent && <Badge tone="info">Dependent</Badge>}
          {row.nominee && <Badge tone="success">Nominee</Badge>}
        </div>
      ),
    },
    {
      key: 'id',
      header: 'ID',
      render: (row) => (row.idType ? `${row.idType} · ${row.maskedIdValue ?? '—'}` : '—'),
    },
    ...(canWrite
      ? [
          {
            key: 'actions',
            header: 'Actions',
            align: 'right' as const,
            render: (row: FamilyMember) => (
              <div className="flex justify-end gap-1">
                <Button variant="ghost" size="sm" onClick={() => openEdit(row)}>
                  Edit
                </Button>
                <Button
                  variant="destructive"
                  size="sm"
                  onClick={async () => {
                    if (
                      await confirm({
                        title: 'Delete family member?',
                        description: 'Nomination shares will be removed with the record.',
                        confirmLabel: 'Delete',
                        tone: 'destructive',
                      })
                    ) {
                      deleteMutation.mutate(row.familyMemberId)
                    }
                  }}
                >
                  Delete
                </Button>
              </div>
            ),
          },
        ]
      : []),
  ]

  return (
    <SectionShell
      title="Family"
      description="Dependents, emergency contacts and PF/gratuity nominations."
      canWrite={canWrite}
      addLabel="Add family member"
      onAdd={openCreate}
    >
      <DataTable
        data={query.data}
        columns={columns}
        rowKey={(row) => row.familyMemberId}
        loading={query.isLoading}
        error={query.isError ? query.error : undefined}
        onRetry={() => query.refetch()}
        caption="Family members"
        empty={{ title: 'No family members recorded.' }}
      />

      <Modal
        open={open}
        title={editing ? 'Edit family member' : 'Add family member'}
        onClose={() => setOpen(false)}
        footer={
          <>
            <Button variant="secondary" onClick={() => setOpen(false)}>
              Cancel
            </Button>
            <Button onClick={submit} loading={saveMutation.isPending}>
              Save family member
            </Button>
          </>
        }
      >
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
          <SelectField
            label="Relation *"
            name="family-relation"
            value={values.relation ?? 'SPOUSE'}
            options={RELATIONS}
            onChange={(value) => setValues((v) => ({ ...v, relation: value }))}
          />
          <TextField
            label="Full name *"
            name="family-name"
            value={values.fullName ?? ''}
            maxLength={200}
            onChange={(event) => setValues((v) => ({ ...v, fullName: event.target.value }))}
          />
          <TextField
            label="Date of birth"
            name="family-dob"
            type="date"
            value={values.dateOfBirth ?? ''}
            onChange={(event) => setValues((v) => ({ ...v, dateOfBirth: event.target.value }))}
          />
          <SelectField
            label="Gender"
            name="family-gender"
            value={values.genderId ?? ''}
            options={genderOptions}
            placeholder="Not specified"
            onChange={(value) => setValues((v) => ({ ...v, genderId: value }))}
          />
          <SelectField
            label="Marital status"
            name="family-marital"
            value={values.maritalStatusId ?? ''}
            options={maritalStatusOptions}
            placeholder="Not specified"
            onChange={(value) => setValues((v) => ({ ...v, maritalStatusId: value }))}
          />
          <TextField
            label="Contact number"
            name="family-contact"
            value={values.contactNumber ?? ''}
            maxLength={30}
            onChange={(event) => setValues((v) => ({ ...v, contactNumber: event.target.value }))}
          />
          <SelectField
            label="Dependent"
            name="family-dependent"
            value={values.dependent ?? 'true'}
            options={YES_NO}
            onChange={(value) => setValues((v) => ({ ...v, dependent: value }))}
          />
          <SelectField
            label="Nominee"
            name="family-nominee"
            value={values.nominee ?? 'false'}
            options={YES_NO}
            onChange={(value) => setValues((v) => ({ ...v, nominee: value }))}
          />
          <SelectField
            label="ID type"
            name="family-id-type"
            value={values.idType ?? ''}
            options={ID_TYPES}
            placeholder="None"
            onChange={(value) => setValues((v) => ({ ...v, idType: value }))}
          />
          <TextField
            label={editing ? 'ID value (leave blank to keep)' : 'ID value'}
            name="family-id-value"
            value={values.idValue ?? ''}
            maxLength={40}
            onChange={(event) => setValues((v) => ({ ...v, idValue: event.target.value }))}
          />
          <TextField
            label="PF nomination %"
            name="family-pf"
            type="number"
            min={0}
            step="1"
            value={values.pfShare ?? ''}
            onChange={(event) => setValues((v) => ({ ...v, pfShare: event.target.value }))}
          />
          <TextField
            label="Gratuity nomination %"
            name="family-gratuity"
            type="number"
            min={0}
            step="1"
            value={values.gratuityShare ?? ''}
            onChange={(event) => setValues((v) => ({ ...v, gratuityShare: event.target.value }))}
          />
        </div>
      </Modal>
      {dialog}
    </SectionShell>
  )
}

/* --------------------------------- Bank accounts ------------------------------ */

export function EmployeeBankSection({
  employeeId,
  canWrite,
}: {
  employeeId: string
  canWrite: boolean
}) {
  const { push } = useToast()
  const { confirm, dialog } = useConfirm()
  const { user } = useAuth()
  const canVerify = user?.permissions.includes('EMPLOYEE_BANK_READ') ?? false
  const invalidate = useInvalidate(employeeId, 'employee-bank-accounts')
  const [open, setOpen] = useState(false)
  const [editing, setEditing] = useState<BankAccount | null>(null)
  const [values, setValues] = useState<Record<string, string>>({})

  const query = useQuery({
    queryKey: ['employee-bank-accounts', employeeId],
    queryFn: () => fetchBankAccounts(employeeId),
  })

  const saveMutation = useMutation({
    mutationFn: async (payload: BankAccountRequest) => {
      if (editing) {
        await updateBankAccount(employeeId, editing.bankAccountId, payload)
      } else {
        await createBankAccount(employeeId, payload)
      }
    },
    onSuccess: () => {
      push({ tone: 'success', title: 'Bank account saved.' })
      setOpen(false)
      setEditing(null)
      invalidate()
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to save the bank account',
        description: apiErrorMessage(error, 'Check the account number and IFSC.'),
      }),
  })

  const verifyMutation = useMutation({
    mutationFn: (bankAccountId: string) => verifyBankAccount(employeeId, bankAccountId),
    onSuccess: () => {
      push({ tone: 'success', title: 'Bank account verified.' })
      invalidate()
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to verify the bank account',
        description: apiErrorMessage(error, 'Verification could not be completed.'),
      }),
  })

  const deleteMutation = useMutation({
    mutationFn: (bankAccountId: string) => deleteBankAccount(employeeId, bankAccountId),
    onSuccess: () => {
      push({ tone: 'success', title: 'Bank account deleted.' })
      invalidate()
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to delete the bank account',
        description: apiErrorMessage(error, 'The account could not be deleted.'),
      }),
  })

  const openCreate = () => {
    setEditing(null)
    setValues({ accountType: 'SAVINGS', primary: 'false' })
    setOpen(true)
  }
  const openEdit = (record: BankAccount) => {
    setEditing(record)
    setValues({
      accountHolderName: record.accountHolderName,
      accountNumber: '',
      ifsc: record.ifsc,
      bankName: record.bankName,
      branch: record.branch ?? '',
      accountType: record.accountType,
      primary: String(record.primary),
    })
    setOpen(true)
  }

  const submit = () => {
    const accountNumber = values.accountNumber?.trim() ?? ''
    if (
      !values.accountHolderName?.trim() ||
      (!editing && !accountNumber) ||
      !values.ifsc?.trim() ||
      !values.bankName?.trim()
    ) {
      push({
        tone: 'error',
        title: editing
          ? 'Holder, IFSC and bank are required.'
          : 'Holder, account number, IFSC and bank are required.',
      })
      return
    }
    saveMutation.mutate({
      accountHolderName: values.accountHolderName.trim(),
      accountNumber: accountNumber || undefined,
      ifsc: values.ifsc?.trim().toUpperCase() ?? '',
      bankName: values.bankName?.trim() ?? '',
      branch: values.branch?.trim() || undefined,
      accountType: values.accountType ?? '',
      primary: values.primary === 'true',
    })
  }

  const columns: Column<BankAccount>[] = [
    { key: 'bank', header: 'Bank', render: (row) => row.bankName },
    {
      key: 'account',
      header: 'Account',
      render: (row) => <span className="font-mono text-xs">{row.maskedAccountNumber}</span>,
    },
    { key: 'ifsc', header: 'IFSC', render: (row) => row.ifsc },
    { key: 'type', header: 'Type', render: (row) => row.accountType },
    {
      key: 'flags',
      header: 'Flags',
      render: (row) => (
        <div className="flex gap-1">
          {row.primary && <Badge tone="info">Primary</Badge>}
          <Badge tone={row.verified ? 'success' : 'neutral'}>
            {row.verified ? 'Verified' : 'Unverified'}
          </Badge>
        </div>
      ),
    },
    ...(canWrite || canVerify
      ? [
          {
            key: 'actions',
            header: 'Actions',
            align: 'right' as const,
            render: (row: BankAccount) => (
              <div className="flex justify-end gap-1">
                {canVerify && !row.verified && (
                  <Button
                    variant="secondary"
                    size="sm"
                    onClick={() => verifyMutation.mutate(row.bankAccountId)}
                    loading={verifyMutation.isPending}
                  >
                    Verify
                  </Button>
                )}
                {canWrite && (
                  <>
                    <Button variant="ghost" size="sm" onClick={() => openEdit(row)}>
                      Edit
                    </Button>
                    <Button
                      variant="destructive"
                      size="sm"
                      onClick={async () => {
                        if (
                          await confirm({
                            title: 'Delete bank account?',
                            description: 'Payroll will no longer use this account.',
                            confirmLabel: 'Delete',
                            tone: 'destructive',
                          })
                        ) {
                          deleteMutation.mutate(row.bankAccountId)
                        }
                      }}
                    >
                      Delete
                    </Button>
                  </>
                )}
              </div>
            ),
          },
        ]
      : []),
  ]

  return (
    <SectionShell
      title="Bank Accounts"
      description="Account numbers are encrypted at rest and only ever shown masked."
      canWrite={canWrite}
      addLabel="Add bank account"
      onAdd={openCreate}
    >
      <DataTable
        data={query.data}
        columns={columns}
        rowKey={(row) => row.bankAccountId}
        loading={query.isLoading}
        error={query.isError ? query.error : undefined}
        onRetry={() => query.refetch()}
        caption="Bank accounts"
        empty={{ title: 'No bank account on file.' }}
      />

      <Modal
        open={open}
        title={editing ? 'Edit bank account' : 'Add bank account'}
        onClose={() => setOpen(false)}
        footer={
          <>
            <Button variant="secondary" onClick={() => setOpen(false)}>
              Cancel
            </Button>
            <Button onClick={submit} loading={saveMutation.isPending}>
              Save bank account
            </Button>
          </>
        }
      >
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
          <TextField
            label="Account holder *"
            name="bank-holder"
            value={values.accountHolderName ?? ''}
            maxLength={200}
            onChange={(event) =>
              setValues((v) => ({ ...v, accountHolderName: event.target.value }))
            }
          />
          <TextField
            label={editing ? 'Account number' : 'Account number *'}
            name="bank-account-number"
            value={values.accountNumber ?? ''}
            maxLength={20}
            inputMode="numeric"
            placeholder={editing ? undefined : '6–20 digits'}
            hint={
              editing
                ? 'Enter new account number to change. Leave blank to keep existing.'
                : '6–20 digits. Stored encrypted; only the last four digits are shown afterwards.'
            }
            onChange={(event) => setValues((v) => ({ ...v, accountNumber: event.target.value }))}
          />
          <TextField
            label="IFSC *"
            name="bank-ifsc"
            value={values.ifsc ?? ''}
            maxLength={11}
            placeholder="HDFC0001234"
            onChange={(event) => setValues((v) => ({ ...v, ifsc: event.target.value }))}
          />
          <TextField
            label="Bank name *"
            name="bank-name"
            value={values.bankName ?? ''}
            maxLength={150}
            onChange={(event) => setValues((v) => ({ ...v, bankName: event.target.value }))}
          />
          <TextField
            label="Branch"
            name="bank-branch"
            value={values.branch ?? ''}
            maxLength={150}
            onChange={(event) => setValues((v) => ({ ...v, branch: event.target.value }))}
          />
          <SelectField
            label="Account type *"
            name="bank-account-type"
            value={values.accountType ?? 'SAVINGS'}
            options={ACCOUNT_TYPES}
            onChange={(value) => setValues((v) => ({ ...v, accountType: value }))}
          />
          <SelectField
            label="Primary account"
            name="bank-primary"
            value={values.primary ?? 'false'}
            options={YES_NO}
            onChange={(value) => setValues((v) => ({ ...v, primary: value }))}
          />
        </div>
      </Modal>
      {dialog}
    </SectionShell>
  )
}

/* -------------------------------- Statutory IDs ------------------------------- */

export function EmployeeStatutorySection({
  employeeId,
  canWrite,
}: {
  employeeId: string
  canWrite: boolean
}) {
  const { push } = useToast()
  const { confirm, dialog } = useConfirm()
  const { user } = useAuth()
  const canReveal = user?.permissions.includes('EMPLOYEE_STATUTORY_READ') ?? false
  const invalidate = useInvalidate(employeeId, 'employee-statutory-ids')
  const [open, setOpen] = useState(false)
  const [editing, setEditing] = useState<StatutoryId | null>(null)
  const [values, setValues] = useState<Record<string, string>>({})

  const query = useQuery({
    queryKey: ['employee-statutory-ids', employeeId],
    queryFn: () => fetchStatutoryIds(employeeId),
  })

  const saveMutation = useMutation({
    mutationFn: async (payload: StatutoryIdRequest) => {
      if (editing) {
        await updateStatutoryId(employeeId, editing.statutoryIdId, payload)
      } else {
        await createStatutoryId(employeeId, payload)
      }
    },
    onSuccess: () => {
      push({ tone: 'success', title: 'Statutory ID saved.' })
      setOpen(false)
      setEditing(null)
      invalidate()
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to save the statutory ID',
        description: apiErrorMessage(error, 'Check the ID type and value.'),
      }),
  })

  const verifyMutation = useMutation({
    mutationFn: (statutoryIdId: string) => verifyStatutoryId(employeeId, statutoryIdId),
    onSuccess: () => {
      push({ tone: 'success', title: 'Statutory ID verified.' })
      invalidate()
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to verify the statutory ID',
        description: apiErrorMessage(error, 'Verification could not be completed.'),
      }),
  })

  const deleteMutation = useMutation({
    mutationFn: (statutoryIdId: string) => deleteStatutoryId(employeeId, statutoryIdId),
    onSuccess: () => {
      push({ tone: 'success', title: 'Statutory ID deleted.' })
      invalidate()
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to delete the statutory ID',
        description: apiErrorMessage(error, 'The record could not be deleted.'),
      }),
  })

  const openCreate = () => {
    setEditing(null)
    setValues({ idType: 'PAN' })
    setOpen(true)
  }
  const openEdit = (record: StatutoryId) => {
    setEditing(record)
    setValues({ idType: record.idType, idValue: '', source: record.source ?? '' })
    setOpen(true)
  }

  const submit = () => {
    if (!values.idValue?.trim()) {
      push({ tone: 'error', title: 'ID value is required.' })
      return
    }
    saveMutation.mutate({
      idType: values.idType ?? '',
      idValue: values.idValue.trim(),
      source: values.source?.trim() || undefined,
    })
  }

  const columns: Column<StatutoryId>[] = [
    { key: 'type', header: 'Type', render: (row) => row.idType },
    {
      key: 'value',
      header: 'Value',
      render: (row) => <span className="font-mono text-xs">{row.maskedValue}</span>,
    },
    {
      key: 'status',
      header: 'Status',
      render: (row) => (
        <Badge tone={row.verificationStatus === 'VERIFIED' ? 'success' : 'neutral'}>
          {row.verificationStatus.replaceAll('_', ' ')}
        </Badge>
      ),
    },
    ...(canWrite || canReveal
      ? [
          {
            key: 'actions',
            header: 'Actions',
            align: 'right' as const,
            render: (row: StatutoryId) => (
              <div className="flex justify-end gap-1">
                {canReveal && row.verificationStatus !== 'VERIFIED' && (
                  <Button
                    variant="secondary"
                    size="sm"
                    onClick={() => verifyMutation.mutate(row.statutoryIdId)}
                    loading={verifyMutation.isPending}
                  >
                    Verify
                  </Button>
                )}
                {canWrite && (
                  <>
                    <Button variant="ghost" size="sm" onClick={() => openEdit(row)}>
                      Edit
                    </Button>
                    <Button
                      variant="destructive"
                      size="sm"
                      onClick={async () => {
                        if (
                          await confirm({
                            title: 'Delete statutory ID?',
                            description: 'The encrypted value is removed permanently.',
                            confirmLabel: 'Delete',
                            tone: 'destructive',
                          })
                        ) {
                          deleteMutation.mutate(row.statutoryIdId)
                        }
                      }}
                    >
                      Delete
                    </Button>
                  </>
                )}
              </div>
            ),
          },
        ]
      : []),
  ]

  return (
    <SectionShell
      title="Statutory IDs"
      description="PAN, Aadhaar and other identifiers are encrypted at rest. Only masked values are ever returned to the browser."
      canWrite={canWrite}
      addLabel="Add statutory ID"
      onAdd={openCreate}
    >
      <DataTable
        data={query.data}
        columns={columns}
        rowKey={(row) => row.statutoryIdId}
        loading={query.isLoading}
        error={query.isError ? query.error : undefined}
        onRetry={() => query.refetch()}
        caption="Statutory identifiers"
        empty={{ title: 'No statutory IDs recorded.' }}
      />

      <Modal
        open={open}
        title={editing ? 'Edit statutory ID' : 'Add statutory ID'}
        onClose={() => setOpen(false)}
        footer={
          <>
            <Button variant="secondary" onClick={() => setOpen(false)}>
              Cancel
            </Button>
            <Button onClick={submit} loading={saveMutation.isPending}>
              Save statutory ID
            </Button>
          </>
        }
      >
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
          <SelectField
            label="ID type *"
            name="statutory-type"
            value={values.idType ?? 'PAN'}
            options={ID_TYPES}
            onChange={(value) => setValues((v) => ({ ...v, idType: value }))}
          />
          <TextField
            label="ID value *"
            name="statutory-value"
            value={values.idValue ?? ''}
            maxLength={40}
            hint={
              editing
                ? 'Re-enter the value to save changes. Stored encrypted.'
                : 'Stored encrypted; only masked values are shown afterwards.'
            }
            onChange={(event) => setValues((v) => ({ ...v, idValue: event.target.value }))}
          />
          <TextField
            label="Source"
            name="statutory-source"
            value={values.source ?? ''}
            maxLength={20}
            placeholder="EMPLOYEE / HR"
            onChange={(event) => setValues((v) => ({ ...v, source: event.target.value }))}
          />
        </div>
      </Modal>
      {dialog}
    </SectionShell>
  )
}
