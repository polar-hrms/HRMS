import { useEffect, useRef, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { useForm, useWatch } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'
import { api } from '../../services/api'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { RequirePermission } from '../../components/RequirePermission'
import { SelectField, TextField } from '../../components/FormFields'
import type { PageResponse } from '../../types/auth'
import type { Department, Designation, EmployeeCategory, EmploymentType, WorkLocation } from '../../types/org'
import type { EmployeeDetail, EmployeeRequest, EmployeeSummary } from '../../types/employee'
import { fetchMasterRows } from '../platform/api'
import { createEmployee, fetchEmployee, updateEmployee } from './api'
import {
  fetchCustomFieldDefinitions,
  type CustomFieldDefinition,
} from '../org/customFieldsApi'
import { Card } from '../../components/ui/Card'
import { Button } from '../../components/ui/Button'
import { ErrorState } from '../../components/ui/ErrorState'
import { PageHeader } from '../../components/ui/PageHeader'
import { SkeletonText } from '../../components/ui/Skeleton'

const optionalEmail = z.union([
  z.literal(''),
  z.string().email('Enter a valid email address').max(255),
])

const employeeSchema = z.object({
  employeeCode: z.string().max(40, 'Employee code supports up to 40 characters'),
  firstName: z.string().min(1, 'First name is required').max(100),
  middleName: z.string().max(100),
  lastName: z.string().min(1, 'Last name is required').max(100),
  dateOfBirth: z
    .string()
    .refine(
      (value) => value === '' || new Date(value).getTime() < Date.now(),
      'Date of birth must be in the past'
    ),
  genderId: z.string(),
  maritalStatusId: z.string(),
  personalEmail: optionalEmail,
  officialEmail: z
    .string()
    .min(1, 'Official email is required')
    .email('Official email must be valid')
    .max(255),
  contactNumber: z.string().max(30),
  dateOfJoining: z.string().min(1, 'Date of joining is required'),
  departmentId: z.string(),
  designationId: z.string(),
  reportingManagerId: z.string(),
  employmentTypeId: z.string(),
  workLocationId: z.string(),
  employeeCategoryId: z.string(),
  qualification: z.string().max(200),
  workExperienceYears: z
    .string()
    .refine(
      (value) => value === '' || /^\d{1,3}(\.\d)?$/.test(value),
      'Use up to 3 digits and one decimal place'
    ),
  profilePhotoUrl: z.string().max(500),
})

type EmployeeFormValues = z.infer<typeof employeeSchema>

const emptyEmployee: EmployeeFormValues = {
  employeeCode: '',
  firstName: '',
  middleName: '',
  lastName: '',
  dateOfBirth: '',
  genderId: '',
  maritalStatusId: '',
  personalEmail: '',
  officialEmail: '',
  contactNumber: '',
  dateOfJoining: new Date().toISOString().slice(0, 10),
  departmentId: '',
  designationId: '',
  reportingManagerId: '',
  employmentTypeId: '',
  workLocationId: '',
  employeeCategoryId: '',
  qualification: '',
  workExperienceYears: '',
  profilePhotoUrl: '',
}

function toFormValues(
  employee: EmployeeDetail,
  fallbackGenderId = ''
): EmployeeFormValues {
  return {
    employeeCode: employee.employeeCode,
    firstName: employee.firstName,
    middleName: employee.middleName ?? '',
    lastName: employee.lastName,
    dateOfBirth: employee.dateOfBirth ?? '',
    genderId: employee.genderId ?? fallbackGenderId,
    maritalStatusId: employee.maritalStatusId ?? '',
    personalEmail: employee.personalEmail ?? '',
    officialEmail: employee.officialEmail,
    contactNumber: employee.contactNumber ?? '',
    dateOfJoining: employee.dateOfJoining,
    departmentId: employee.departmentId ?? '',
    designationId: employee.designationId ?? '',
    reportingManagerId: employee.reportingManagerId ?? '',
    employmentTypeId: employee.employmentTypeId ?? '',
    workLocationId: employee.workLocationId ?? '',
    employeeCategoryId: employee.employeeCategoryId ?? '',
    qualification: employee.qualification ?? '',
    workExperienceYears:
      employee.workExperienceYears === null ? '' : String(employee.workExperienceYears),
    profilePhotoUrl: employee.profilePhotoUrl ?? '',
  }
}

function employeePayload(
  values: EmployeeFormValues,
  customFields?: Record<string, string>
): EmployeeRequest {
  return {
    employeeCode: values.employeeCode.trim() || undefined,
    firstName: values.firstName.trim(),
    middleName: values.middleName.trim() || undefined,
    lastName: values.lastName.trim(),
    dateOfBirth: values.dateOfBirth || undefined,
    genderId: values.genderId || undefined,
    maritalStatusId: values.maritalStatusId || undefined,
    personalEmail: values.personalEmail.trim() || undefined,
    officialEmail: values.officialEmail.trim(),
    contactNumber: values.contactNumber.trim() || undefined,
    dateOfJoining: values.dateOfJoining,
    departmentId: values.departmentId || undefined,
    designationId: values.designationId || undefined,
    reportingManagerId: values.reportingManagerId || undefined,
    employmentTypeId: values.employmentTypeId || undefined,
    workLocationId: values.workLocationId || undefined,
    employeeCategoryId: values.employeeCategoryId || undefined,
    qualification: values.qualification.trim() || undefined,
    workExperienceYears:
      values.workExperienceYears === '' ? undefined : Number(values.workExperienceYears),
    profilePhotoUrl: values.profilePhotoUrl.trim() || undefined,
    customFields,
  }
}

function useLookupOptions<T>(
  queryKey: string,
  path: string,
  label: (item: T) => string,
  toValue: (item: T) => string
) {
  const query = useQuery({
    queryKey: [queryKey, 'options'],
    queryFn: async () => {
      const response = await api.get<PageResponse<T>>(path, {
        params: { page: 0, size: 100 },
      })
      return response.data
    },
  })
  return (
    query.data?.content.map((item) => ({ value: toValue(item), label: label(item) })) ?? []
  )
}

export function EmployeeFormPage() {
  const { employeeId } = useParams<{ employeeId: string }>()
  const isEdit = Boolean(employeeId)
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const [submitError, setSubmitError] = useState<string | null>(null)
  const [customFieldDrafts, setCustomFieldDrafts] = useState<{
    employeeId: string
    values: Record<string, string>
  } | null>(null)

  const employeeQuery = useQuery({
    queryKey: ['employee', employeeId],
    queryFn: () => fetchEmployee(employeeId as string),
    enabled: isEdit,
  })
  const employeeKey = employeeQuery.data?.employeeId ?? employeeId ?? 'new'
  const customFieldValues =
    customFieldDrafts?.employeeId === employeeKey
      ? customFieldDrafts.values
      : (employeeQuery.data?.customFields ?? {})

  const departments =
    useLookupOptions<Department>(
      'org-departments',
      '/org/departments',
      (department) => `${department.departmentCode} · ${department.departmentName}`,
      (department) => department.departmentId
    )

  const designations =
    useLookupOptions<Designation>(
      'org-designations',
      '/org/designations',
      (designation) => designation.designationName,
      (designation) => designation.designationId
    )

  const employmentTypes =
    useLookupOptions<EmploymentType>(
      'org-employment-types',
      '/org/employment-types',
      (employmentType) => employmentType.employmentTypeName,
      (employmentType) => employmentType.employmentTypeId
    )

  const workLocations =
    useLookupOptions<WorkLocation>(
      'org-work-locations',
      '/org/work-locations',
      (location) => `${location.workLocationName}${location.branchName ? ` · ${location.branchName}` : ''}`,
      (location) => location.workLocationId
    )

  const managers =
    useLookupOptions<EmployeeSummary>(
      'employees',
      '/employees',
      (employee) => `${employee.firstName} ${employee.lastName} (${employee.employeeCode})`,
      (employee) => employee.employeeId
    ).filter((option) => option.value !== employeeId)


  const employeeCategoriesQuery = useQuery({
    queryKey: ['org-employee-categories', 'options'],
    queryFn: async () => {
      const response = await api.get<EmployeeCategory[]>('/org/employee-categories')
      return response.data
    },
  })
  const employeeCategoryOptions = (employeeCategoriesQuery.data ?? [])
    .filter((category) => category.active)
    .map((category) => ({
      value: category.employeeCategoryId,
      label: `${category.categoryCode} · ${category.categoryName}`,
    }))

  const gendersQuery = useQuery({
    queryKey: ['platform-genders'],
    queryFn: () => fetchMasterRows('genders'),
  })
  const maritalStatusesQuery = useQuery({
    queryKey: ['platform-marital-statuses'],
    queryFn: () => fetchMasterRows('marital-statuses'),
  })

  const customFieldDefinitionsQuery = useQuery({
    queryKey: ['org-custom-fields'],
    queryFn: fetchCustomFieldDefinitions,
    retry: false,
  })
  const activeCustomFields: CustomFieldDefinition[] = (
    customFieldDefinitionsQuery.data ?? []
  ).filter((definition) => definition.active)

  const genderRows = gendersQuery.data
  const genders = (genderRows ?? [])
    .filter((row) => row.active)
    .map((row) => ({ value: row.id, label: row.name }))
  const maritalStatuses = (maritalStatusesQuery.data ?? [])
    .filter((row) => row.active)
    .map((row) => ({ value: row.id, label: row.name }))

  const {
    register,
    handleSubmit,
    reset,
    control,
    setValue,
    formState: { errors },
  } = useForm<EmployeeFormValues>({
    resolver: zodResolver(employeeSchema),
    defaultValues: emptyEmployee,
  })

  const genderId = useWatch({ control, name: 'genderId' })
  const maritalStatusId = useWatch({ control, name: 'maritalStatusId' })
  const departmentId = useWatch({ control, name: 'departmentId' })
  const designationId = useWatch({ control, name: 'designationId' })
  const reportingManagerId = useWatch({ control, name: 'reportingManagerId' })
  const employmentTypeId = useWatch({ control, name: 'employmentTypeId' })
  const workLocationId = useWatch({ control, name: 'workLocationId' })
  const employeeCategoryId = useWatch({ control, name: 'employeeCategoryId' })

  // Reset the form once per employee. The gender lookup loads separately; if it
  // arrived later and re-ran this effect, an in-progress edit would be wiped.
  const initializedEmployeeId = useRef<string | null>(null)
  useEffect(() => {
    const employee = employeeQuery.data
    if (!employee || initializedEmployeeId.current === employee.employeeId) {
      return
    }
    // A legacy string gender needs the lookup rows before it can be mapped.
    if (employee.genderId == null && employee.gender != null && genderRows === undefined) {
      return
    }
    const legacyGenderId = (genderRows ?? []).find(
      (row) => row.code === employee.gender
    )?.id
    reset(toFormValues(employee, legacyGenderId ?? ''))
    initializedEmployeeId.current = employee.employeeId
  }, [employeeQuery.data, genderRows, reset])

  const saveMutation = useMutation({
    mutationFn: async (values: EmployeeFormValues) => {
      const customPayload: Record<string, string> = {}
      for (const definition of activeCustomFields) {
        const value = (customFieldValues[definition.fieldKey] ?? '').trim()
        if (value !== '') {
          customPayload[definition.fieldKey] = value
        } else if (definition.required || isEdit) {
          customPayload[definition.fieldKey] = ''
        }
      }
      const payload = employeePayload(values, customPayload)
      if (isEdit && employeeId) {
        return updateEmployee(employeeId, payload)
      }
      return createEmployee(payload)
    },
    onSuccess: async (saved) => {
      await queryClient.invalidateQueries({ queryKey: ['employees'] })
      await queryClient.invalidateQueries({ queryKey: ['employee', saved.employeeId] })
      navigate(`/dashboard/employees/${saved.employeeId}`)
    },
    onError: (error) => {
      setSubmitError(apiErrorMessage(error, 'Unable to save the employee.'))
    },
  })

  const onSubmit = handleSubmit((values) => {
    setSubmitError(null)
    saveMutation.mutate(values)
  })

  if (isEdit && employeeQuery.isLoading) {
    return (
      <Card className="p-4" padded={false}>
        <div role="status" aria-busy="true">
          <SkeletonText lines={8} />
          <span className="sr-only">Loading employee…</span>
        </div>
      </Card>
    )
  }

  if (isEdit && employeeQuery.isError) {
    return (
      <div className="space-y-4">
        <ErrorState
          error={employeeQuery.error}
          fallback="Unable to load this employee."
          fallbackForUnknownError
          onRetry={() => employeeQuery.refetch()}
        />
        <Link
          to="/dashboard/employees"
          className="inline-block text-sm font-medium text-brand-navy hover:underline"
        >
          ← Back to employees
        </Link>
      </div>
    )
  }

  return (
    <RequirePermission permission="EMPLOYEE_WRITE">
      <div className="space-y-4">
        <div>
          <Link to="/dashboard/employees" className="text-sm text-brand-navy hover:underline">
            ← Back to employees
          </Link>
        </div>
        <PageHeader
          title={isEdit ? 'Edit employee' : 'New employee'}
          description="Personal details are restricted to authorized employee readers."
        />

        {submitError && (
          <div role="alert" className="p-3 bg-red-50 border border-red-200 rounded-lg">
            <p className="text-red-800 text-sm">{submitError}</p>
          </div>
        )}

        <Card as="form"
          onSubmit={onSubmit}
          aria-label={isEdit ? 'Edit employee' : 'New employee'}
          className="p-4 space-y-4" padded={false}
        >
          <section className="space-y-4">
            <h2 className="text-lg font-semibold text-text-primary">Personal</h2>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <TextField
                label="First name *"
                maxLength={100}
                error={errors.firstName?.message}
                {...register('firstName')}
              />
              <TextField
                label="Middle name"
                maxLength={100}
                error={errors.middleName?.message}
                {...register('middleName')}
              />
              <TextField
                label="Last name *"
                maxLength={100}
                error={errors.lastName?.message}
                {...register('lastName')}
              />
              <TextField
                label="Date of birth"
                type="date"
                error={errors.dateOfBirth?.message}
                {...register('dateOfBirth')}
              />
              <SelectField
                label="Gender"
                name="genderId"
                value={genderId ?? ''}
                options={genders}
                placeholder="Not specified"
                onChange={(value) => setValue('genderId', value)}
              />
              <SelectField
                label="Marital status"
                name="maritalStatusId"
                value={maritalStatusId ?? ''}
                options={maritalStatuses}
                placeholder="Not specified"
                onChange={(value) => setValue('maritalStatusId', value)}
              />
              <TextField
                label="Personal email"
                type="email"
                maxLength={255}
                error={errors.personalEmail?.message}
                {...register('personalEmail')}
              />
              <TextField
                label="Official email *"
                type="email"
                maxLength={255}
                error={errors.officialEmail?.message}
                {...register('officialEmail')}
              />
              <TextField
                label="Contact number"
                maxLength={30}
                error={errors.contactNumber?.message}
                {...register('contactNumber')}
              />
            </div>
          </section>

          <section className="space-y-4">
            <h2 className="text-lg font-semibold text-text-primary">Employment</h2>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <TextField
                label="Employee code"
                maxLength={40}
                hint={
                  isEdit
                    ? 'Leave blank to keep the current code.'
                    : 'Leave blank to auto-generate using the organization prefix.'
                }
                error={errors.employeeCode?.message}
                {...register('employeeCode')}
              />
              <TextField
                label="Date of joining *"
                type="date"
                error={errors.dateOfJoining?.message}
                {...register('dateOfJoining')}
              />
              <SelectField
                label="Department"
                name="departmentId"
                value={departmentId}
                options={departments}
                placeholder="No department"
                onChange={(value) => setValue('departmentId', value)}
              />
              <SelectField
                label="Designation"
                name="designationId"
                value={designationId}
                options={designations}
                placeholder="No designation"
                onChange={(value) => setValue('designationId', value)}
              />
              <SelectField
                label="Reporting manager"
                name="reportingManagerId"
                value={reportingManagerId}
                options={managers}
                placeholder="No manager"
                onChange={(value) => setValue('reportingManagerId', value)}
              />
              <SelectField
                label="Employment type"
                name="employmentTypeId"
                value={employmentTypeId}
                options={employmentTypes}
                placeholder="No employment type"
                onChange={(value) => setValue('employmentTypeId', value)}
              />
              <SelectField
                label="Work location"
                name="workLocationId"
                value={workLocationId}
                options={workLocations}
                placeholder="No work location"
                onChange={(value) => setValue('workLocationId', value)}
              />
              <SelectField
                label="Employee category"
                name="employeeCategoryId"
                value={employeeCategoryId}
                options={employeeCategoryOptions}
                placeholder="Default category"
                onChange={(value) => setValue('employeeCategoryId', value)}
              />
              <TextField
                label="Qualification"
                maxLength={200}
                error={errors.qualification?.message}
                {...register('qualification')}
              />
              <TextField
                label="Work experience (years)"
                maxLength={5}
                error={errors.workExperienceYears?.message}
                {...register('workExperienceYears')}
              />
              <TextField
                label="Profile photo URL"
                maxLength={500}
                error={errors.profilePhotoUrl?.message}
                {...register('profilePhotoUrl')}
              />
            </div>
          </section>

          {activeCustomFields.length > 0 && (
            <section className="space-y-4">
              <h2 className="text-lg font-semibold text-text-primary">Additional fields</h2>
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                {activeCustomFields.map((definition) => {
                  const value = customFieldValues[definition.fieldKey] ?? ''
                  const setValueForKey = (next: string) =>
                    setCustomFieldDrafts({
                      employeeId: employeeKey,
                      values: {
                        ...customFieldValues,
                        [definition.fieldKey]: next,
                      },
                    })
                  const label = `${definition.label}${definition.required ? ' *' : ''}`
                  if (definition.fieldType === 'SELECT') {
                    return (
                      <SelectField
                        key={definition.customFieldId}
                        label={label}
                        name={`customField_${definition.fieldKey}`}
                        value={value}
                        placeholder="Select an option"
                        options={definition.options.map((option) => ({
                          value: option,
                          label: option,
                        }))}
                        onChange={setValueForKey}
                      />
                    )
                  }
                  if (definition.fieldType === 'BOOLEAN') {
                    return (
                      <SelectField
                        key={definition.customFieldId}
                        label={label}
                        name={`customField_${definition.fieldKey}`}
                        value={value}
                        placeholder="Not set"
                        options={[
                          { value: 'true', label: 'Yes' },
                          { value: 'false', label: 'No' },
                        ]}
                        onChange={setValueForKey}
                      />
                    )
                  }
                  return (
                    <TextField
                      key={definition.customFieldId}
                      label={label}
                      name={`customField_${definition.fieldKey}`}
                      type={
                        definition.fieldType === 'DATE'
                          ? 'date'
                          : definition.fieldType === 'NUMBER'
                            ? 'number'
                            : 'text'
                      }
                      value={value}
                      onChange={(event) => setValueForKey(event.target.value)}
                    />
                  )
                })}
              </div>
            </section>
          )}

          <div className="flex justify-end gap-2 border-t border-border-default pt-4">
            <Button
              type="button"
              variant="secondary"
              onClick={() =>
                navigate(isEdit && employeeId ? `/dashboard/employees/${employeeId}` : '/dashboard/employees')
              }
            >
              Cancel
            </Button>
            <Button type="submit" loading={saveMutation.isPending}>
              {isEdit ? 'Save employee' : 'Create employee'}
            </Button>
          </div>
        </Card>
      </div>
    </RequirePermission>
  )
}
