import { useEffect, useState } from 'react'
import { PageHeader } from '../../components/ui/PageHeader'
import { useForm, useWatch } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'
import { api } from '../../services/api'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { useAuth } from '../../auth/AuthContext'
import { RequirePermission } from '../../components/RequirePermission'
import { SelectField, TextField } from '../../components/FormFields'
import { Combobox } from '../../components/ui/Combobox'
import {
  fetchCities,
  fetchCountries,
  fetchCurrencies,
  fetchDateFormats,
  fetchStates,
  fetchTimezones,
} from '../platform/api'
import type { OrganizationProfile, OrganizationProfileUpdate } from '../../types/org'
import { Card } from '../../components/ui/Card'
import { Button } from '../../components/ui/Button'
import { ErrorState } from '../../components/ui/ErrorState'
import { SkeletonText } from '../../components/ui/Skeleton'

const profileSchema = z.object({
  legalName: z.string().max(200, 'Legal name supports up to 200 characters'),
  logoUrl: z.string().max(500, 'Logo URL supports up to 500 characters'),
  website: z.string().max(200, 'Website supports up to 200 characters'),
  businessEmail: z.union([
    z.literal(''),
    z.string().email('Business email must be valid').max(255),
  ]),
  contactNumber: z.string().max(30, 'Contact number supports up to 30 characters'),
  addressLine1: z.string().max(200),
  addressLine2: z.string().max(200),
  city: z.string().max(100),
  state: z.string().max(100),
  pinCode: z.union([
    z.literal(''),
    z.string().regex(/^[1-9][0-9]{5}$/, 'PIN code must be 6 digits and cannot start with 0'),
  ]),
  country: z.union([z.literal(''), z.string().length(2, 'Country must be a two-letter code')]),
  currency: z.union([z.literal(''), z.string().length(3, 'Currency must be a three-letter code')]),
  timezone: z.string().min(1, 'Timezone is required').max(50),
  dateFormat: z.string().min(1, 'Date format is required').max(20),
  weekStart: z.number().min(1, 'Week start must be between 1 and 7').max(7),
  financialYearStartMonth: z
    .number()
    .min(1, 'Financial year start month must be between 1 and 12')
    .max(12),
  defaultWorkingDays: z
    .number()
    .min(1, 'Default working days must be between 1 and 7')
    .max(7),
  employeeCodePrefix: z
    .string()
    .min(1, 'Employee code prefix is required')
    .max(10, 'Employee code prefix supports up to 10 characters')
    .regex(/^[A-Za-z0-9-]+$/, 'Prefix may contain letters, digits and hyphens'),
})

type ProfileFormValues = z.infer<typeof profileSchema>

const emptyProfile: ProfileFormValues = {
  legalName: '',
  logoUrl: '',
  website: '',
  businessEmail: '',
  contactNumber: '',
  addressLine1: '',
  addressLine2: '',
  city: '',
  state: '',
  pinCode: '',
  country: '',
  currency: 'INR',
  timezone: 'Asia/Kolkata',
  dateFormat: 'DD-MM-YYYY',
  weekStart: 1,
  financialYearStartMonth: 4,
  defaultWorkingDays: 5,
  employeeCodePrefix: 'VRE',
}

function toFormValues(profile: OrganizationProfile): ProfileFormValues {
  return {
    legalName: profile.legalName ?? '',
    logoUrl: profile.logoUrl ?? '',
    website: profile.website ?? '',
    businessEmail: profile.businessEmail ?? '',
    contactNumber: profile.contactNumber ?? '',
    addressLine1: profile.addressLine1 ?? '',
    addressLine2: profile.addressLine2 ?? '',
    city: profile.city ?? '',
    state: profile.state ?? '',
    pinCode: profile.pinCode ?? '',
    country: profile.country ?? '',
    currency: profile.currency ?? '',
    timezone: profile.timezone,
    dateFormat: profile.dateFormat,
    weekStart: profile.weekStart,
    financialYearStartMonth: profile.financialYearStartMonth,
    defaultWorkingDays: profile.defaultWorkingDays,
    employeeCodePrefix: profile.employeeCodePrefix,
  }
}

function emptyToUndefined(value: string): string | undefined {
  const trimmed = value.trim()
  return trimmed === '' ? undefined : trimmed
}

/** Map a platform-reference rejection to the field the user can correct. */
function serverErrorField(message: string):
  | 'country'
  | 'state'
  | 'city'
  | 'currency'
  | 'timezone'
  | 'dateFormat'
  | null {
  const normalized = message.toLowerCase()
  if (normalized.includes('a state is required')) return 'state'
  if (normalized.includes('country')) return 'country'
  if (normalized.includes('city')) return 'city'
  if (normalized.includes('state')) return 'state'
  if (normalized.includes('currency')) return 'currency'
  if (normalized.includes('timezone')) return 'timezone'
  if (normalized.includes('date format')) return 'dateFormat'
  return null
}

export function OrgProfilePage() {
  const { user } = useAuth()
  const queryClient = useQueryClient()
  const canWrite = user?.permissions.includes('ORG_PROFILE_WRITE') ?? false
  const [saved, setSaved] = useState(false)
  const [saveError, setSaveError] = useState<string | null>(null)
  const [logoPreview, setLogoPreview] = useState<string | null>(null)
  const [logoError, setLogoError] = useState<string | null>(null)
  const [logoUploading, setLogoUploading] = useState(false)

  const profileQuery = useQuery({
    queryKey: ['org-profile'],
    queryFn: async () => {
      const response = await api.get<OrganizationProfile>('/org/profile')
      return response.data
    },
  })

  const {
    register,
    handleSubmit,
    reset,
    setValue,
    setError,
    clearErrors,
    control,
    formState: { errors },
  } = useForm<ProfileFormValues>({
    resolver: zodResolver(profileSchema),
    defaultValues: emptyProfile,
  })

  const countryValue = useWatch({ control, name: 'country' }) ?? ''
  const stateValue = useWatch({ control, name: 'state' }) ?? ''
  const cityValue = useWatch({ control, name: 'city' }) ?? ''
  const timezoneValue = useWatch({ control, name: 'timezone' }) ?? ''
  const currencyValue = useWatch({ control, name: 'currency' }) ?? ''
  const dateFormatValue = useWatch({ control, name: 'dateFormat' }) ?? ''
  const weekStartValue = useWatch({ control, name: 'weekStart' })

  useEffect(() => {
    if (profileQuery.data) {
      reset(toFormValues(profileQuery.data))
    }
  }, [profileQuery.data, reset])

  // Phase 11.5: the address and HR-default fields come from the global
  // reference endpoints instead of free-text or hardcoded option lists.
  const selectedCountry = countryValue
  const selectedStateName = stateValue

  const countriesQuery = useQuery({ queryKey: ['reference-countries'], queryFn: fetchCountries })
  const statesQuery = useQuery({
    queryKey: ['reference-states', selectedCountry],
    queryFn: () => fetchStates(selectedCountry),
    enabled: Boolean(selectedCountry),
  })
  const selectedStateId = statesQuery.data?.find((state) => state.name === selectedStateName)?.stateId
  const citiesQuery = useQuery({
    queryKey: ['reference-cities', selectedStateId],
    queryFn: () => fetchCities(selectedStateId ?? ''),
    enabled: Boolean(selectedStateId),
  })
  const currenciesQuery = useQuery({ queryKey: ['reference-currencies'], queryFn: fetchCurrencies })
  const timezonesQuery = useQuery({ queryKey: ['reference-timezones'], queryFn: fetchTimezones })
  const dateFormatsQuery = useQuery({
    queryKey: ['reference-date-formats'],
    queryFn: fetchDateFormats,
  })


  const saveMutation = useMutation({
    mutationFn: async (values: ProfileFormValues) => {
      const payload: OrganizationProfileUpdate = {
        legalName: emptyToUndefined(values.legalName),
        logoUrl: emptyToUndefined(values.logoUrl),
        website: emptyToUndefined(values.website),
        businessEmail: emptyToUndefined(values.businessEmail),
        contactNumber: emptyToUndefined(values.contactNumber),
        addressLine1: emptyToUndefined(values.addressLine1),
        addressLine2: emptyToUndefined(values.addressLine2),
        city: emptyToUndefined(values.city),
        state: emptyToUndefined(values.state),
        pinCode: emptyToUndefined(values.pinCode),
        country: emptyToUndefined(values.country),
        currency: emptyToUndefined(values.currency),
        timezone: values.timezone.trim(),
        dateFormat: values.dateFormat,
        weekStart: values.weekStart,
        financialYearStartMonth: values.financialYearStartMonth,
        defaultWorkingDays: values.defaultWorkingDays,
        employeeCodePrefix: values.employeeCodePrefix.trim(),
      }
      const response = await api.put<OrganizationProfile>('/org/profile', payload)
      return response.data
    },
    onSuccess: (updated) => {
      queryClient.setQueryData(['org-profile'], updated)
      reset(toFormValues(updated))
      setSaveError(null)
      setSaved(true)
    },
    onError: (error) => {
      const message = apiErrorMessage(error, 'Unable to save the organization profile.')
      setSaved(false)
      setSaveError(message)
      const field = serverErrorField(message)
      if (field) {
        setError(field, { type: 'server', message })
      }
    },
  })

  async function onLogoSelected(file: File | undefined) {
    setLogoError(null)
    setSaved(false)
    if (!file) return
    if (file.size > 2 * 1024 * 1024) {
      setLogoError('Logo must be 2 MB or smaller.')
      return
    }
    if (!['image/png', 'image/jpeg', 'image/webp'].includes(file.type)) {
      setLogoError('Logo must be a PNG, JPEG or WebP image.')
      return
    }
    const preview = URL.createObjectURL(file)
    setLogoPreview(preview)
    setLogoUploading(true)
    try {
      const form = new FormData()
      form.append('file', file)
      const response = await api.post<OrganizationProfile>('/org/profile/logo', form)
      const updated = response.data
      queryClient.setQueryData(['org-profile'], updated)
      reset(toFormValues(updated))
      setSaved(true)
    } catch (error) {
      setLogoPreview(null)
      setLogoError(apiErrorMessage(error, 'Unable to upload the logo.'))
    } finally {
      setLogoUploading(false)
    }
  }

  const onSubmit = handleSubmit((values) => {
    setSaved(false)
    setSaveError(null)
    clearErrors()
    saveMutation.mutate(values)
  })

  return (
    <RequirePermission permission="ORG_PROFILE_READ">
      <div className="space-y-4">
        <PageHeader title="Organization Profile" description="Company identity, contact details, and HR defaults for this tenant." />

        {!canWrite && (
          <div className="p-3 bg-surface-bg border border-border-default rounded-lg">
            <p className="text-sm text-text-secondary">
              You have read-only access to the organization profile.
            </p>
          </div>
        )}

        {profileQuery.isLoading && (
          <Card className="p-4" padded={false}>
            <div role="status" aria-busy="true">
              <SkeletonText lines={10} />
              <span className="sr-only">Loading organization profile…</span>
            </div>
          </Card>
        )}

        {profileQuery.isError && (
          <ErrorState
            error={profileQuery.error}
            fallback="Unable to load the organization profile."
            fallbackForUnknownError
            onRetry={() => profileQuery.refetch()}
          />
        )}

        {profileQuery.data && (
          <Card as="form"
            onSubmit={onSubmit}
            aria-label="Organization profile"
            className="p-4 space-y-4" padded={false}
          >
            {saved && (
              <div role="status" className="p-3 bg-green-50 border border-green-200 rounded-lg">
                <p className="text-green-800 text-sm">Organization profile saved.</p>
              </div>
            )}
            {saveError && (
              <div role="alert" className="p-3 bg-red-50 border border-red-200 rounded-lg">
                <p className="text-red-800 text-sm">{saveError}</p>
              </div>
            )}

            <section className="space-y-4">
              <h2 className="text-lg font-semibold text-text-primary">Company</h2>
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                <TextField
                  label="Legal name"
                  maxLength={200}
                  disabled={!canWrite}
                  error={errors.legalName?.message}
                  {...register('legalName')}
                />
                <TextField
                  label="Website"
                  maxLength={200}
                  disabled={!canWrite}
                  error={errors.website?.message}
                  {...register('website')}
                />
                <TextField
                  label="Business email"
                  type="email"
                  maxLength={255}
                  disabled={!canWrite}
                  error={errors.businessEmail?.message}
                  {...register('businessEmail')}
                />
                <TextField
                  label="Contact number"
                  maxLength={30}
                  disabled={!canWrite}
                  error={errors.contactNumber?.message}
                  {...register('contactNumber')}
                />
                <TextField
                  label="Logo URL"
                  maxLength={500}
                  disabled={!canWrite}
                  error={errors.logoUrl?.message}
                  {...register('logoUrl')}
                />
                <div className="min-w-0 space-y-2">
                  <label htmlFor="org-logo-upload" className="block text-sm font-medium text-text-primary">
                    Upload logo
                  </label>
                  <input
                    id="org-logo-upload"
                    type="file"
                    accept="image/png,image/jpeg,image/webp"
                    disabled={!canWrite || logoUploading}
                    aria-describedby="org-logo-help"
                    onChange={(event) => void onLogoSelected(event.target.files?.[0])}
                    className="block w-full min-w-0 max-w-full text-sm text-text-secondary"
                  />
                  <p id="org-logo-help" className="text-xs text-text-secondary">
                    PNG, JPEG or WebP, up to 2 MB.
                  </p>
                  {logoUploading && <p className="text-xs text-text-secondary">Uploading logo...</p>}
                  {logoError && <p role="alert" className="text-xs text-danger-600">{logoError}</p>}
                  {logoPreview && (
                    <img
                      src={logoPreview}
                      alt="Organization logo preview"
                      className="h-16 w-16 rounded border border-border-default object-contain"
                    />
                  )}
                </div>
              </div>
            </section>

            <section className="space-y-4">
              <h2 className="text-lg font-semibold text-text-primary">Address</h2>
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                <TextField
                  label="Address line 1"
                  maxLength={200}
                  disabled={!canWrite}
                  error={errors.addressLine1?.message}
                  {...register('addressLine1')}
                />
                <TextField
                  label="Address line 2"
                  maxLength={200}
                  disabled={!canWrite}
                  error={errors.addressLine2?.message}
                  {...register('addressLine2')}
                />
                <Combobox
                  label="Country"
                  name="country"
                  value={countryValue ?? ''}
                  placeholder="Select a country"
                  disabled={!canWrite}
                  loading={countriesQuery.isLoading}
                  error={errors.country?.message}
                  options={(countriesQuery.data ?? []).map((country) => ({
                    value: country.isoCode,
                    label: country.name,
                    hint: country.isoCode,
                  }))}
                  onChange={(value) => {
                    setValue('country', value, { shouldDirty: true })
                    setValue('state', '')
                    setValue('city', '')
                  }}
                />
                <Combobox
                  label="State"
                  name="state"
                  value={stateValue ?? ''}
                  placeholder="Select a state"
                  disabled={!canWrite || !selectedCountry}
                  loading={statesQuery.isLoading}
                  error={errors.state?.message}
                  options={(statesQuery.data ?? []).map((state) => ({
                    value: state.name,
                    label: state.name,
                    hint: state.code,
                  }))}
                  onChange={(value) => {
                    setValue('state', value, { shouldDirty: true })
                    setValue('city', '')
                  }}
                />
                <Combobox
                  label="City"
                  name="city"
                  value={cityValue ?? ''}
                  placeholder="Select a city"
                  disabled={!canWrite || !selectedStateId}
                  loading={citiesQuery.isLoading}
                  error={errors.city?.message}
                  options={(citiesQuery.data ?? []).map((city) => ({
                    value: city.name,
                    label: city.name,
                    hint: city.pinCode ?? undefined,
                  }))}
                  onChange={(value) => setValue('city', value, { shouldDirty: true })}
                />
                <TextField
                  label="PIN code"
                  maxLength={6}
                  disabled={!canWrite}
                  error={errors.pinCode?.message}
                  {...register('pinCode')}
                />
              </div>
            </section>

            <section className="space-y-4">
              <h2 className="text-lg font-semibold text-text-primary">HR Defaults</h2>
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                <Combobox
                  label="Timezone"
                  name="timezone"
                  value={timezoneValue ?? ''}
                  disabled={!canWrite}
                  loading={timezonesQuery.isLoading}
                  error={errors.timezone?.message}
                  options={(timezonesQuery.data ?? []).map((zone) => ({
                    value: zone.zoneName,
                    label: zone.displayName,
                    hint: zone.utcOffset,
                  }))}
                  onChange={(value) => setValue('timezone', value, { shouldDirty: true })}
                />
                <Combobox
                  label="Currency"
                  name="currency"
                  value={currencyValue ?? ''}
                  disabled={!canWrite}
                  loading={currenciesQuery.isLoading}
                  error={errors.currency?.message}
                  options={(currenciesQuery.data ?? []).map((currency) => ({
                    value: currency.isoCode,
                    label: currency.name,
                    hint: currency.isoCode,
                  }))}
                  onChange={(value) => setValue('currency', value, { shouldDirty: true })}
                />
                <Combobox
                  label="Date format"
                  name="dateFormat"
                  value={dateFormatValue ?? ''}
                  disabled={!canWrite}
                  loading={dateFormatsQuery.isLoading}
                  error={errors.dateFormat?.message}
                  options={(dateFormatsQuery.data ?? []).map((format) => ({
                    value: format.code,
                    label: format.code,
                    hint: format.example,
                  }))}
                  onChange={(value) => setValue('dateFormat', value, { shouldDirty: true })}
                />
                <SelectField
                  label="Week starts on"
                  name="weekStart"
                  value={String(weekStartValue ?? 1)}
                  disabled={!canWrite}
                  error={errors.weekStart?.message}
                  options={[
                    { value: '1', label: 'Monday' },
                    { value: '2', label: 'Tuesday' },
                    { value: '3', label: 'Wednesday' },
                    { value: '4', label: 'Thursday' },
                    { value: '5', label: 'Friday' },
                    { value: '6', label: 'Saturday' },
                    { value: '7', label: 'Sunday' },
                  ]}
                  onChange={(value) => setValue('weekStart', Number(value), { shouldDirty: true })}
                />
                <TextField
                  label="Financial year start month"
                  type="number"
                  min={1}
                  max={12}
                  disabled={!canWrite}
                  error={errors.financialYearStartMonth?.message}
                  {...register('financialYearStartMonth', { valueAsNumber: true })}
                />
                <TextField
                  label="Default working days per week"
                  type="number"
                  min={1}
                  max={7}
                  disabled={!canWrite}
                  error={errors.defaultWorkingDays?.message}
                  {...register('defaultWorkingDays', { valueAsNumber: true })}
                />
                <TextField
                  label="Employee code prefix"
                  maxLength={10}
                  hint="Used for generated codes, for example VRE-0001"
                  disabled={!canWrite}
                  error={errors.employeeCodePrefix?.message}
                  {...register('employeeCodePrefix')}
                />
              </div>
            </section>

            <dl className="grid grid-cols-1 sm:grid-cols-2 gap-3 text-xs text-text-muted border-t border-border-default pt-4">
              <div>
                <dt>Profile ID</dt>
                <dd className="font-mono break-all">
                  {profileQuery.data.organizationProfileId}
                </dd>
              </div>
              <div>
                <dt>Tenant ID</dt>
                <dd className="font-mono break-all">{profileQuery.data.tenantId}</dd>
              </div>
            </dl>

            {canWrite && (
              <div className="flex justify-end border-t border-border-default pt-4">
                <Button type="submit" loading={saveMutation.isPending}>
                  Save profile
                </Button>
              </div>
            )}
          </Card>
        )}
      </div>
    </RequirePermission>
  )
}
