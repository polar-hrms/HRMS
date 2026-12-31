import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Pencil, Plus } from 'lucide-react'
import { api } from '../../services/api'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { useAuth } from '../../auth/AuthContext'
import { stepUpPayload, stepUpPrompt } from './stepUp'
import { useToast } from '../../components/ui/toastContext'
import { Badge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { Modal } from '../../components/ui/Modal'
import { PageHeader } from '../../components/ui/PageHeader'
import { SearchInput } from '../../components/ui/SearchInput'
import { Tabs } from '../../components/ui/Tabs'
import { SelectField, TextAreaField, TextField } from '../../components/FormFields'
import {
  fetchAllCountries,
  fetchBroadcastCapabilities,
  fetchCities,
  fetchMasterRows,
  fetchStates,
  type CityRow,
  type Country,
  type MasterRow,
  type StateRow,
} from './api'
import { useTableState } from './useTableState'

type TabId =
  | 'countries'
  | 'states'
  | 'cities'
  | 'employment-types'
  | 'genders'
  | 'marital-statuses'
  | 'document-categories'
  | 'leave-categories'
  | 'punch-types'
  | 'attendance-statuses'

const TABS: Array<{ id: TabId; label: string }> = [
  { id: 'countries', label: 'Countries' },
  { id: 'states', label: 'States' },
  { id: 'cities', label: 'Cities' },
  { id: 'employment-types', label: 'Employment Types' },
  { id: 'genders', label: 'Genders' },
  { id: 'marital-statuses', label: 'Marital Statuses' },
  { id: 'document-categories', label: 'Document Categories' },
  { id: 'leave-categories', label: 'Leave Categories' },
  { id: 'punch-types', label: 'Punch Types' },
  { id: 'attendance-statuses', label: 'Attendance Statuses' },
]

/** Uniform shape shared by the coded global masters. */
const CODED_TABS: Record<string, { listPath: string; title: string; hint: string; noun: string }> = {
  'employment-types': {
    listPath: 'employment-types',
    title: 'Employment types',
    hint: 'Global employment types tenants can reference for employment records.',
    noun: 'employment type',
  },
  genders: {
    listPath: 'genders',
    title: 'Genders',
    hint: 'Gender values used on employee and family records.',
    noun: 'gender',
  },
  'marital-statuses': {
    listPath: 'marital-statuses',
    title: 'Marital statuses',
    hint: 'Marital status values used on employee records.',
    noun: 'marital status',
  },
  'document-categories': {
    listPath: 'document-categories',
    title: 'Document categories',
    hint: 'Employee document categories used by the document register.',
    noun: 'document category',
  },
  'leave-categories': {
    listPath: 'leave-categories',
    title: 'Leave categories',
    hint: 'Statutory and non-statutory leave categories.',
    noun: 'leave category',
  },
  'punch-types': {
    listPath: 'punch-types',
    title: 'Punch types',
    hint: 'Sources an attendance punch can originate from.',
    noun: 'punch type',
  },
  'attendance-statuses': {
    listPath: 'attendance-statuses',
    title: 'Attendance statuses',
    hint: 'Global attendance status catalog.',
    noun: 'attendance status',
  },
}

const COUNTRY_STATE_TYPES = [
  { value: 'STATE', label: 'State' },
  { value: 'UNION_TERRITORY', label: 'Union territory' },
]

function MasterPanel({
  title,
  description,
  addLabel,
  onAdd,
  addDisabled = false,
  searchValue,
  onSearch,
  searchPlaceholder,
  children,
}: {
  title: string
  description: string
  addLabel: string
  onAdd: () => void
  addDisabled?: boolean
  searchValue: string
  onSearch: (value: string) => void
  searchPlaceholder: string
  children: React.ReactNode
}) {
  return (
    <Card className="space-y-4" padded={false}>
      <div className="flex flex-col gap-2 border-b border-border-subtle px-5 py-3 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h2 className="text-base font-semibold text-text-primary">{title}</h2>
          <p className="mt-0.5 text-sm text-text-secondary">{description}</p>
        </div>
        <Button size="sm" onClick={onAdd} disabled={addDisabled}>
          <Plus className="h-4 w-4" aria-hidden="true" />
          {addLabel}
        </Button>
      </div>
      <div className="space-y-4 px-5 pb-5">
        <div className="max-w-sm">
          <SearchInput
            label={searchPlaceholder}
            placeholder={searchPlaceholder}
            value={searchValue}
            onChange={onSearch}
            delay={150}
          />
        </div>
        {children}
      </div>
    </Card>
  )
}

function useInvalidate(keys: string[]) {
  const queryClient = useQueryClient()
  return () => {
    for (const key of keys) {
      void queryClient.invalidateQueries({ queryKey: [key] })
    }
  }
}

function RequiredError({ message }: { message: string | null }) {
  if (!message) {
    return null
  }
  return (
    <p role="alert" className="rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-red-800">
      {message}
    </p>
  )
}

// ---------------------------------------------------------------------------
// Countries
// ---------------------------------------------------------------------------

function CountryModal({
  country,
  onClose,
}: {
  country: Country | null | 'new'
  onClose: () => void
}) {
  const isCreate = country === 'new'
  const initial = isCreate ? null : country
  const [isoCode, setIsoCode] = useState(initial?.isoCode ?? '')
  const [iso3Code, setIso3Code] = useState(initial?.iso3Code ?? '')
  const [name, setName] = useState(initial?.name ?? '')
  const [isDefault, setIsDefault] = useState(initial?.isDefault ?? false)
  const [error, setError] = useState<string | null>(null)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const invalidate = useInvalidate(['platform-countries', 'reference-countries'])
  const { push } = useToast()

  const saveMutation = useMutation({
    mutationFn: async () => {
      const payload = {
        isoCode: isoCode.trim().toUpperCase(),
        iso3Code: iso3Code.trim().toUpperCase(),
        name: name.trim(),
        isDefault,
      }
      const response = isCreate
        ? await api.post<Country>('/platform/countries', payload)
        : await api.put<Country>(`/platform/countries/${(country as Country).countryId}`, payload)
      return response.data
    },
    onSuccess: () => {
      invalidate()
      push({
        tone: 'success',
        title: isCreate ? 'Country created' : 'Country updated',
        description: `${name.trim()} is now available to every tenant.`,
      })
      onClose()
    },
    onError: (mutationError) => {
      setError(apiErrorMessage(mutationError, 'Unable to save the country.'))
    },
  })

  const submit = () => {
    const nextErrors: Record<string, string> = {}
    if (!/^[A-Za-z]{2}$/.test(isoCode.trim())) {
      nextErrors.isoCode = 'Enter the two-letter ISO 3166-1 alpha-2 code.'
    }
    if (!/^[A-Za-z]{3}$/.test(iso3Code.trim())) {
      nextErrors.iso3Code = 'Enter the three-letter ISO 3166-1 alpha-3 code.'
    }
    if (!name.trim()) {
      nextErrors.name = 'Enter the country name.'
    }
    setFieldErrors(nextErrors)
    setError(null)
    if (Object.keys(nextErrors).length === 0) {
      saveMutation.mutate()
    }
  }

  return (
    <Modal
      open={country !== null}
      title={isCreate ? 'Add country' : `Edit ${initial?.name ?? 'country'}`}
      description="Countries are platform reference data shared by every tenant."
      onClose={onClose}
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Cancel
          </Button>
          <Button onClick={submit} loading={saveMutation.isPending}>
            {isCreate ? 'Create country' : 'Save changes'}
          </Button>
        </>
      }
    >
      <div className="space-y-4">
        <RequiredError message={error} />
        <div className="grid gap-4 sm:grid-cols-2">
          <TextField
            label="ISO code (alpha-2)"
            name="countryIsoCode"
            maxLength={2}
            value={isoCode}
            error={fieldErrors.isoCode}
            disabled={!isCreate}
            hint={!isCreate ? 'The ISO code identifies the country and cannot change.' : undefined}
            onChange={(event) => setIsoCode(event.target.value.toUpperCase())}
          />
          <TextField
            label="ISO3 code"
            name="countryIso3Code"
            maxLength={3}
            value={iso3Code}
            error={fieldErrors.iso3Code}
            onChange={(event) => setIso3Code(event.target.value.toUpperCase())}
          />
          <div className="sm:col-span-2">
            <TextField
              label="Name"
              name="countryName"
              value={name}
              error={fieldErrors.name}
              onChange={(event) => setName(event.target.value)}
            />
          </div>
        </div>
        <label className="flex items-center gap-2 text-sm text-text-secondary">
          <input
            type="checkbox"
            checked={isDefault}
            onChange={(event) => setIsDefault(event.target.checked)}
            className="h-4 w-4 rounded border-border-default text-brand-navy focus:ring-brand-navy"
          />
          Use as the platform default country
        </label>
      </div>
    </Modal>
  )
}

function CountriesPanel() {
  const [editing, setEditing] = useState<Country | 'new' | null>(null)
  const countriesQuery = useQuery({ queryKey: ['platform-countries'], queryFn: fetchAllCountries })
  const table = useTableState(countriesQuery.data, {
    searchText: (row) => `${row.isoCode} ${row.iso3Code} ${row.name}`,
    sortValue: (row, field) => {
      switch (field) {
        case 'iso':
          return row.isoCode
        case 'iso3':
          return row.iso3Code
        case 'status':
          return row.active ? 1 : 0
        default:
          return row.name
      }
    },
  })

  const columns: Column<Country>[] = [
    { key: 'iso', header: 'ISO', sortable: true, render: (row) => <span className="font-mono">{row.isoCode}</span> },
    {
      key: 'iso3',
      header: 'ISO3',
      sortable: true,
      render: (row) => <span className="font-mono text-text-secondary">{row.iso3Code}</span>,
    },
    { key: 'name', header: 'Name', sortable: true, render: (row) => row.name },
    {
      key: 'default',
      header: 'Default',
      render: (row) =>
        row.isDefault ? <Badge tone="info">Default</Badge> : <span className="text-text-muted">—</span>,
    },
    {
      key: 'status',
      header: 'Status',
      sortable: true,
      render: (row) => (
        <Badge tone={row.active ? 'success' : 'neutral'}>{row.active ? 'Active' : 'Inactive'}</Badge>
      ),
    },
    {
      key: 'actions',
      header: 'Actions',
      align: 'right',
      render: (row) => (
        <Button variant="ghost" size="sm" onClick={() => setEditing(row)} aria-label={`Edit ${row.name}`}>
          <Pencil className="h-4 w-4" aria-hidden="true" />
          Edit
        </Button>
      ),
    },
  ]

  return (
    <>
      <MasterPanel
        title="Countries"
        description="ISO 3166-1 country master shared by every tenant."
        addLabel="Add country"
        onAdd={() => setEditing('new')}
        searchValue={table.query}
        onSearch={table.setQuery}
        searchPlaceholder="Search by name or ISO code"
      >
        <DataTable
          data={countriesQuery.isLoading ? undefined : table.rows}
          columns={columns}
          rowKey={(row) => row.countryId}
          loading={countriesQuery.isLoading}
          error={countriesQuery.isError ? countriesQuery.error : undefined}
          onRetry={() => countriesQuery.refetch()}
          caption="Countries"
          sort={table.sort}
          pagination={table.pagination}
          empty={{
            title: table.query ? 'No countries match your search.' : 'No countries found.',
          }}
        />
      </MasterPanel>
      <CountryModal
        key={editing === 'new' ? 'new' : (editing?.countryId ?? 'closed')}
        country={editing}
        onClose={() => setEditing(null)}
      />
    </>
  )
}

// ---------------------------------------------------------------------------
// States
// ---------------------------------------------------------------------------

function StateModal({
  state,
  countries,
  countryCode,
  onClose,
}: {
  state: StateRow | 'new' | null
  countries: Country[]
  countryCode: string
  onClose: () => void
}) {
  const isCreate = state === 'new'
  const initial = isCreate ? null : state
  const [code, setCode] = useState(initial?.code ?? '')
  const [name, setName] = useState(initial?.name ?? '')
  const [stateType, setStateType] = useState(initial?.stateType ?? 'STATE')
  const [country, setCountry] = useState(initial?.countryCode ?? countryCode)
  const [error, setError] = useState<string | null>(null)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const queryClient = useQueryClient()
  const { push } = useToast()

  const saveMutation = useMutation({
    mutationFn: async () => {
      const payload = {
        countryCode: country,
        code: code.trim().toUpperCase(),
        name: name.trim(),
        stateType,
      }
      const response = isCreate
        ? await api.post<StateRow>('/platform/states', payload)
        : await api.put<StateRow>(`/platform/states/${(state as StateRow).stateId}`, payload)
      return response.data
    },
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['platform-states'] })
      void queryClient.invalidateQueries({ queryKey: ['platform-countries'] })
      void queryClient.invalidateQueries({ queryKey: ['reference-states'] })
      push({
        tone: 'success',
        title: isCreate ? 'State created' : 'State updated',
        description: 'Tenants see the change immediately.',
      })
      onClose()
    },
    onError: (mutationError) => {
      setError(apiErrorMessage(mutationError, 'Unable to save the state.'))
    },
  })

  const submit = () => {
    const nextErrors: Record<string, string> = {}
    if (!code.trim()) {
      nextErrors.code = 'Enter the state code.'
    }
    if (!name.trim()) {
      nextErrors.name = 'Enter the state name.'
    }
    setFieldErrors(nextErrors)
    setError(null)
    if (Object.keys(nextErrors).length === 0) {
      saveMutation.mutate()
    }
  }

  return (
    <Modal
      open={state !== null}
      title={isCreate ? 'Add state' : `Edit ${initial?.name ?? 'state'}`}
      description="States and union territories belong to one country."
      onClose={onClose}
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Cancel
          </Button>
          <Button onClick={submit} loading={saveMutation.isPending}>
            {isCreate ? 'Create state' : 'Save changes'}
          </Button>
        </>
      }
    >
      <div className="space-y-4">
        <RequiredError message={error} />
        <div className="grid gap-4 sm:grid-cols-2">
          <SelectField
            label="Country"
            name="stateCountry"
            value={country}
            options={countries.map((item) => ({ value: item.isoCode, label: item.name }))}
            disabled={!isCreate}
            onChange={setCountry}
          />
          <TextField
            label="Code"
            name="stateCode"
            maxLength={10}
            value={code}
            error={fieldErrors.code}
            onChange={(event) => setCode(event.target.value.toUpperCase())}
          />
          <TextField
            label="Name"
            name="stateName"
            value={name}
            error={fieldErrors.name}
            onChange={(event) => setName(event.target.value)}
          />
          <SelectField
            label="Type"
            name="stateType"
            value={stateType}
            options={COUNTRY_STATE_TYPES}
            onChange={setStateType}
          />
        </div>
      </div>
    </Modal>
  )
}

function StatesPanel() {
  const [countryCode, setCountryCode] = useState('IN')
  const [editing, setEditing] = useState<StateRow | 'new' | null>(null)
  const countriesQuery = useQuery({ queryKey: ['platform-countries'], queryFn: fetchAllCountries })
  const statesQuery = useQuery({
    queryKey: ['platform-states', countryCode],
    queryFn: () => fetchStates(countryCode),
    enabled: Boolean(countryCode),
  })
  const table = useTableState(statesQuery.data, {
    searchText: (row) => `${row.code} ${row.name}`,
    sortValue: (row, field) => (field === 'code' ? row.code : row.name),
  })

  const columns: Column<StateRow>[] = [
    { key: 'code', header: 'Code', sortable: true, render: (row) => <span className="font-mono">{row.code}</span> },
    { key: 'name', header: 'Name', sortable: true, render: (row) => row.name },
    {
      key: 'type',
      header: 'Type',
      render: (row) => (
        <Badge tone={row.stateType === 'UNION_TERRITORY' ? 'warning' : 'neutral'}>
          {row.stateType === 'UNION_TERRITORY' ? 'Union territory' : 'State'}
        </Badge>
      ),
    },
    {
      key: 'status',
      header: 'Status',
      render: (row) => (
        <Badge tone={row.active ? 'success' : 'neutral'}>{row.active ? 'Active' : 'Inactive'}</Badge>
      ),
    },
    {
      key: 'actions',
      header: 'Actions',
      align: 'right',
      render: (row) => (
        <Button variant="ghost" size="sm" onClick={() => setEditing(row)} aria-label={`Edit ${row.name}`}>
          <Pencil className="h-4 w-4" aria-hidden="true" />
          Edit
        </Button>
      ),
    },
  ]

  return (
    <>
      <MasterPanel
        title="States and union territories"
        description="States belong to one country and are used in tenant addresses."
        addLabel="Add state"
        onAdd={() => setEditing('new')}
        searchValue={table.query}
        onSearch={table.setQuery}
        searchPlaceholder="Search states by name or code"
      >
        <div className="max-w-xs">
          <SelectField
            label="Country"
            name="statesCountryFilter"
            value={countryCode}
            options={(countriesQuery.data ?? []).map((country) => ({
              value: country.isoCode,
              label: country.name,
            }))}
            onChange={(value) => {
              setCountryCode(value)
              table.setQuery('')
            }}
          />
        </div>
        <DataTable
          data={statesQuery.isLoading ? undefined : table.rows}
          columns={columns}
          rowKey={(row) => row.stateId}
          loading={statesQuery.isLoading}
          error={statesQuery.isError ? statesQuery.error : undefined}
          onRetry={() => statesQuery.refetch()}
          caption="States"
          sort={table.sort}
          pagination={table.pagination}
          empty={{
            title: table.query ? 'No states match your search.' : 'No states configured for this country.',
            description: 'Add a state to make it available to tenants.',
          }}
        />
      </MasterPanel>
      <StateModal
        key={editing === 'new' ? 'new' : (editing?.stateId ?? 'closed')}
        state={editing}
        countries={countriesQuery.data ?? []}
        countryCode={countryCode}
        onClose={() => setEditing(null)}
      />
    </>
  )
}

// ---------------------------------------------------------------------------
// Cities
// ---------------------------------------------------------------------------

function CityModal({
  city,
  stateId,
  onClose,
}: {
  city: CityRow | 'new' | null
  stateId: string
  onClose: () => void
}) {
  const isCreate = city === 'new'
  const initial = isCreate ? null : city
  const [name, setName] = useState(initial?.name ?? '')
  const [pinCode, setPinCode] = useState(initial?.pinCode ?? '')
  const [error, setError] = useState<string | null>(null)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const queryClient = useQueryClient()
  const { push } = useToast()

  const saveMutation = useMutation({
    mutationFn: async () => {
      const payload = { stateId, name: name.trim(), pinCode: pinCode.trim() }
      const response = isCreate
        ? await api.post<CityRow>('/platform/cities', payload)
        : await api.put<CityRow>(`/platform/cities/${(city as CityRow).cityId}`, payload)
      return response.data
    },
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['platform-cities'] })
      void queryClient.invalidateQueries({ queryKey: ['reference-cities'] })
      push({
        tone: 'success',
        title: isCreate ? 'City created' : 'City updated',
        description: `${name.trim()} is now available to tenants.`,
      })
      onClose()
    },
    onError: (mutationError) => {
      setError(apiErrorMessage(mutationError, 'Unable to save the city.'))
    },
  })

  const submit = () => {
    const nextErrors: Record<string, string> = {}
    if (!name.trim()) {
      nextErrors.name = 'Enter the city name.'
    }
    if (pinCode.trim() && !/^[1-9][0-9]{5}$/.test(pinCode.trim())) {
      nextErrors.pinCode = 'PIN code must be 6 digits and cannot start with 0.'
    }
    setFieldErrors(nextErrors)
    setError(null)
    if (Object.keys(nextErrors).length === 0) {
      saveMutation.mutate()
    }
  }

  return (
    <Modal
      open={city !== null}
      title={isCreate ? 'Add city' : `Edit ${initial?.name ?? 'city'}`}
      description="Cities are listed under the selected state."
      onClose={onClose}
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Cancel
          </Button>
          <Button onClick={submit} loading={saveMutation.isPending}>
            {isCreate ? 'Create city' : 'Save changes'}
          </Button>
        </>
      }
    >
      <div className="space-y-4">
        <RequiredError message={error} />
        <TextField
          label="City name"
          name="cityName"
          value={name}
          error={fieldErrors.name}
          onChange={(event) => setName(event.target.value)}
        />
        <TextField
          label="PIN code"
          name="cityPinCode"
          maxLength={6}
          inputMode="numeric"
          hint="Optional. Six digits, for example 500001."
          value={pinCode}
          error={fieldErrors.pinCode}
          onChange={(event) => setPinCode(event.target.value)}
        />
      </div>
    </Modal>
  )
}

function CitiesPanel() {
  const [countryCode, setCountryCode] = useState('IN')
  const [stateId, setStateId] = useState('')
  const [editing, setEditing] = useState<CityRow | 'new' | null>(null)
  const countriesQuery = useQuery({ queryKey: ['platform-countries'], queryFn: fetchAllCountries })
  const statesQuery = useQuery({
    queryKey: ['platform-states', countryCode],
    queryFn: () => fetchStates(countryCode),
    enabled: Boolean(countryCode),
  })
  const citiesQuery = useQuery({
    queryKey: ['platform-cities', stateId],
    queryFn: () => fetchCities(stateId),
    enabled: Boolean(stateId),
  })
  const table = useTableState(citiesQuery.data, {
    searchText: (row) => `${row.name} ${row.pinCode ?? ''}`,
    sortValue: (row, field) => (field === 'pin' ? row.pinCode ?? '' : row.name),
  })

  const columns: Column<CityRow>[] = [
    { key: 'name', header: 'City', sortable: true, render: (row) => row.name },
    {
      key: 'pin',
      header: 'PIN code',
      sortable: true,
      render: (row) => <span className="font-mono">{row.pinCode ?? '—'}</span>,
    },
    {
      key: 'status',
      header: 'Status',
      render: (row) => (
        <Badge tone={row.active ? 'success' : 'neutral'}>{row.active ? 'Active' : 'Inactive'}</Badge>
      ),
    },
    {
      key: 'actions',
      header: 'Actions',
      align: 'right',
      render: (row) => (
        <Button variant="ghost" size="sm" onClick={() => setEditing(row)} aria-label={`Edit ${row.name}`}>
          <Pencil className="h-4 w-4" aria-hidden="true" />
          Edit
        </Button>
      ),
    },
  ]

  return (
    <>
      <MasterPanel
        title="Cities"
        description="City master with optional PIN code mapping."
        addLabel="Add city"
        addDisabled={!stateId}
        onAdd={() => setEditing('new')}
        searchValue={table.query}
        onSearch={table.setQuery}
        searchPlaceholder="Search cities or PIN codes"
      >
        <div className="grid max-w-xl gap-3 sm:grid-cols-2">
          <SelectField
            label="Country"
            name="citiesCountryFilter"
            value={countryCode}
            options={(countriesQuery.data ?? []).map((country) => ({
              value: country.isoCode,
              label: country.name,
            }))}
            onChange={(value) => {
              setCountryCode(value)
              setStateId('')
              table.setQuery('')
            }}
          />
          <SelectField
            label="State"
            name="citiesStateFilter"
            value={stateId}
            placeholder="Select a state"
            options={(statesQuery.data ?? []).map((state) => ({
              value: state.stateId,
              label: state.name,
            }))}
            onChange={(value) => {
              setStateId(value)
              table.setQuery('')
            }}
          />
        </div>
        <DataTable
          data={stateId ? (citiesQuery.isLoading ? undefined : table.rows) : []}
          columns={columns}
          rowKey={(row) => row.cityId}
          loading={Boolean(stateId) && citiesQuery.isLoading}
          error={citiesQuery.isError ? citiesQuery.error : undefined}
          onRetry={() => citiesQuery.refetch()}
          caption="Cities"
          sort={table.sort}
          pagination={table.pagination}
          empty={{
            title: stateId
              ? table.query
                ? 'No cities match your search.'
                : 'No cities for this state yet.'
              : 'Select a state to list its cities.',
            description: stateId ? 'Add a city to make it available to tenants.' : undefined,
          }}
        />
      </MasterPanel>
      <CityModal
        key={editing === 'new' ? 'new' : (editing?.cityId ?? 'closed')}
        city={editing}
        stateId={stateId}
        onClose={() => setEditing(null)}
      />
    </>
  )
}

// ---------------------------------------------------------------------------
// Coded masters
// ---------------------------------------------------------------------------

function CodedMasterModal({
  tabId,
  row,
  onClose,
}: {
  tabId: string
  row: MasterRow | 'new' | null
  onClose: () => void
}) {
  const config = CODED_TABS[tabId]!
  const isCreate = row === 'new'
  const initial = isCreate ? null : row
  const [code, setCode] = useState(initial?.code ?? '')
  const [name, setName] = useState(initial?.name ?? '')
  const [description, setDescription] = useState(initial?.description ?? '')
  const [active, setActive] = useState(initial?.active ?? true)
  const [error, setError] = useState<string | null>(null)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const queryClient = useQueryClient()
  const { push } = useToast()

  const saveMutation = useMutation({
    mutationFn: async () => {
      const payload = {
        code: code.trim().toUpperCase(),
        name: name.trim(),
        description: description.trim() || null,
        active,
      }
      const response = isCreate
        ? await api.post<MasterRow>(`/platform/${config.listPath}`, payload)
        : await api.put<MasterRow>(`/platform/${config.listPath}/${(row as MasterRow).id}`, payload)
      return response.data
    },
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['platform-master', config.listPath] })
      push({
        tone: 'success',
        title: isCreate ? `${config.noun} created` : `${config.noun} updated`,
        description: `${name.trim()} is now available to tenants.`,
      })
      onClose()
    },
    onError: (mutationError) => {
      setError(apiErrorMessage(mutationError, `Unable to save this ${config.noun}.`))
    },
  })

  const submit = () => {
    const nextErrors: Record<string, string> = {}
    if (!/^[A-Za-z0-9_]+$/.test(code.trim())) {
      nextErrors.code = 'Code may contain letters, digits and underscores.'
    }
    if (!name.trim()) {
      nextErrors.name = 'Enter a name.'
    }
    setFieldErrors(nextErrors)
    setError(null)
    if (Object.keys(nextErrors).length === 0) {
      saveMutation.mutate()
    }
  }

  return (
    <Modal
      open={row !== null}
      title={isCreate ? `Add ${config.noun}` : `Edit ${initial?.name ?? config.noun}`}
      description={config.hint}
      onClose={onClose}
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Cancel
          </Button>
          <Button onClick={submit} loading={saveMutation.isPending}>
            {isCreate ? `Create ${config.noun}` : 'Save changes'}
          </Button>
        </>
      }
    >
      <div className="space-y-4">
        <RequiredError message={error} />
        <div className="grid gap-4 sm:grid-cols-2">
          <TextField
            label="Code"
            name={`${config.listPath}-modal-code`}
            maxLength={40}
            value={code}
            error={fieldErrors.code}
            disabled={!isCreate}
            hint={!isCreate ? 'Codes are stable identifiers and cannot change.' : undefined}
            onChange={(event) => setCode(event.target.value.toUpperCase())}
          />
          <TextField
            label="Name"
            name={`${config.listPath}-modal-name`}
            value={name}
            error={fieldErrors.name}
            onChange={(event) => setName(event.target.value)}
          />
        </div>
        <TextAreaField
          label="Description"
          name={`${config.listPath}-modal-description`}
          value={description}
          maxLength={255}
          onChange={setDescription}
        />
        <label className="flex items-center gap-2 text-sm text-text-secondary">
          <input
            type="checkbox"
            checked={active}
            onChange={(event) => setActive(event.target.checked)}
            className="h-4 w-4 rounded border-border-default text-brand-navy focus:ring-brand-navy"
          />
          Active — available to tenants
        </label>
      </div>
    </Modal>
  )
}

function CodedMasterPanel({ tabId }: { tabId: string }) {
  const config = CODED_TABS[tabId]!
  const [editing, setEditing] = useState<MasterRow | 'new' | null>(null)
  const listQuery = useQuery({
    queryKey: ['platform-master', config.listPath],
    queryFn: () => fetchMasterRows(config.listPath),
  })
  const table = useTableState(listQuery.data, {
    searchText: (row) => `${row.code} ${row.name} ${row.description ?? ''}`,
    sortValue: (row, field) => {
      switch (field) {
        case 'code':
          return row.code
        case 'status':
          return row.active ? 1 : 0
        default:
          return row.name
      }
    },
  })

  const columns: Column<MasterRow>[] = [
    { key: 'code', header: 'Code', sortable: true, render: (row) => <span className="font-mono">{row.code}</span> },
    { key: 'name', header: 'Name', sortable: true, render: (row) => row.name },
    {
      key: 'description',
      header: 'Description',
      render: (row) => <span className="text-text-secondary">{row.description ?? '—'}</span>,
    },
    {
      key: 'status',
      header: 'Status',
      sortable: true,
      render: (row) => (
        <Badge tone={row.active ? 'success' : 'neutral'}>{row.active ? 'Active' : 'Inactive'}</Badge>
      ),
    },
    {
      key: 'actions',
      header: 'Actions',
      align: 'right',
      render: (row) => (
        <Button variant="ghost" size="sm" onClick={() => setEditing(row)} aria-label={`Edit ${row.name}`}>
          <Pencil className="h-4 w-4" aria-hidden="true" />
          Edit
        </Button>
      ),
    },
  ]

  return (
    <>
      <MasterPanel
        title={config.title}
        description={config.hint}
        addLabel={`Add ${config.noun}`}
        onAdd={() => setEditing('new')}
        searchValue={table.query}
        onSearch={table.setQuery}
        searchPlaceholder={`Search ${config.title.toLowerCase()}`}
      >
        <DataTable
          data={listQuery.isLoading ? undefined : table.rows}
          columns={columns}
          rowKey={(row) => row.id}
          loading={listQuery.isLoading}
          error={listQuery.isError ? listQuery.error : undefined}
          onRetry={() => listQuery.refetch()}
          caption={config.title}
          sort={table.sort}
          pagination={table.pagination}
          empty={{
            title: table.query ? 'No values match your search.' : 'No values configured yet.',
            description: 'Add a value to make it available to tenants.',
          }}
        />
      </MasterPanel>
      <CodedMasterModal
        key={editing === 'new' ? 'new' : (editing?.id ?? 'closed')}
        tabId={tabId}
        row={editing}
        onClose={() => setEditing(null)}
      />
    </>
  )
}

function BroadcastCapabilities() {
  const capabilities = useQuery({
    queryKey: ['platform-broadcast-capabilities'],
    queryFn: fetchBroadcastCapabilities,
    retry: false,
  })
  if (!capabilities.data || capabilities.data.length === 0) {
    return null
  }
  return (
    <Card>
      <h2 className="text-sm font-semibold text-text-primary">Broadcast coverage</h2>
      <p className="mt-1 text-xs text-text-secondary">
        Broadcast copies missing rows into existing tenants. Masters that tenants reference live
        have no per-tenant copy, so they cannot be broadcast.
      </p>
      <ul className="mt-3 space-y-2 text-sm">
        {capabilities.data.map((capability) => (
          <li
            key={capability.master}
            className="flex flex-col gap-1 border-b border-border-subtle pb-2 last:border-b-0 last:pb-0 sm:flex-row sm:items-start sm:justify-between"
          >
            <span className="font-medium text-text-primary">{capability.label}</span>
            <div className="sm:text-right">
              <Badge tone={capability.supported ? 'success' : 'neutral'}>
                {capability.supported ? 'Supported' : 'Not supported'}
              </Badge>
              {capability.reason && (
                <p className="mt-1 max-w-xl text-xs text-text-secondary">{capability.reason}</p>
              )}
            </div>
          </li>
        ))}
      </ul>
    </Card>
  )
}

function BroadcastPanel({ master }: { master: 'EMPLOYMENT_TYPES' | 'LEAVE_TYPES' }) {
  const { user } = useAuth()
  const [preview, setPreview] = useState<Record<string, unknown> | null>(null)
  const [result, setResult] = useState<Record<string, unknown> | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [confirmName, setConfirmName] = useState('')
  const [busy, setBusy] = useState(false)

  const run = async (dryRun: boolean) => {
    setError(null)
    setBusy(true)
    try {
      if (dryRun) {
        const response = await api.post<Record<string, unknown>>(
          `/platform/masters/${master}/broadcast`,
          null,
          { params: { dryRun: true } },
        )
        setPreview(response.data)
        setResult(null)
        return
      }
      const credential = window.prompt(stepUpPrompt(user, 'broadcast this master'))
      if (!credential) {
        setError('Step-up credential is required.')
        return
      }
      const step = await api.post<{ stepUpToken: string }>(
        '/auth/step-up',
        stepUpPayload(user, credential),
      )
      const response = await api.post<Record<string, unknown>>(
        `/platform/masters/${master}/broadcast`,
        null,
        {
          params: { dryRun: false },
          headers: { 'X-Step-Up-Token': step.data.stepUpToken },
        },
      )
      setResult(response.data)
      setPreview(null)
      setConfirmName('')
    } catch (err) {
      setError(apiErrorMessage(err, 'Unable to broadcast this master.'))
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="space-y-3 rounded-lg border border-border-default bg-surface-muted p-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h2 className="text-sm font-semibold text-text-primary">Broadcast to tenants</h2>
          <p className="text-xs text-text-secondary">
            Adds missing seed rows to existing tenants. Never overwrites or deletes tenant edits.
          </p>
        </div>
        <Button size="sm" variant="secondary" loading={busy} onClick={() => run(true)}>
          Preview broadcast
        </Button>
      </div>
      {error && (
        <p role="alert" className="text-sm text-red-700">
          {error}
        </p>
      )}
      {preview && (
        <div className="rounded-lg border border-border-default bg-white p-3 text-sm">
          <p className="font-medium text-text-primary">Preview (dry run)</p>
          <pre className="mt-2 overflow-x-auto text-xs text-text-secondary">
            {JSON.stringify(preview, null, 2)}
          </pre>
          <label className="mt-2 block text-sm text-text-secondary">
            Type BROADCAST to confirm
            <input
              aria-label="Broadcast confirmation"
              value={confirmName}
              onChange={(event) => setConfirmName(event.target.value)}
              className="mt-1 block w-56 rounded-lg border border-border-default px-3 py-2 text-sm"
            />
          </label>
          <Button
            className="mt-2"
            size="sm"
            loading={busy}
            disabled={confirmName !== 'BROADCAST'}
            onClick={() => run(false)}
          >
            Confirm broadcast
          </Button>
        </div>
      )}
      {result && (
        <div className="rounded-lg border border-green-200 bg-green-50 p-3 text-sm text-green-900">
          <p className="font-medium">Broadcast result</p>
          <p className="mt-1">
            Scanned {String(result.tenantsScanned ?? 0)} · Updated{' '}
            {String(result.tenantsUpdated ?? 0)} · Inserted rows {String(result.rowsInserted ?? 0)} ·
            Failures {Array.isArray(result.failures) ? result.failures.length : 0}
          </p>
          {Array.isArray(result.failures) && result.failures.length > 0 && (
            <pre className="mt-2 overflow-x-auto text-xs">
              {JSON.stringify(result.failures, null, 2)}
            </pre>
          )}
        </div>
      )}
    </div>
  )
}

export function GlobalMastersPage() {
  const [activeTab, setActiveTab] = useState<TabId>('countries')
  const broadcastMaster =
    activeTab === 'employment-types'
      ? 'EMPLOYMENT_TYPES'
      : activeTab === 'leave-categories'
        ? 'LEAVE_TYPES'
        : null

  return (
    <div className="space-y-4">
      <PageHeader
        title="Global Masters"
        description="Platform-owned reference data shared by every tenant. Writes here affect the whole platform."
      />
      <BroadcastCapabilities />
      {broadcastMaster && <BroadcastPanel master={broadcastMaster} />}
      <Tabs
        tabs={TABS}
        value={activeTab}
        onChange={(id) => setActiveTab(id as TabId)}
        ariaLabel="Global master categories"
      />
      <div role="tabpanel" id={`panel-${activeTab}`} aria-labelledby={`tab-${activeTab}`}>
        {activeTab === 'countries' && <CountriesPanel />}
        {activeTab === 'states' && <StatesPanel />}
        {activeTab === 'cities' && <CitiesPanel />}
        {CODED_TABS[activeTab] && <CodedMasterPanel tabId={activeTab} />}
      </div>
    </div>
  )
}
