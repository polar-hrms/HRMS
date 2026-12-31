import { useQuery } from '@tanstack/react-query'
import { SelectField, TextField } from '../../components/FormFields'
import { api } from '../../services/api'
import type { Branch, EstablishmentType } from '../../types/org'
import { GeographyFields } from './GeographyFields'
import { OrgMasterDataPage } from './OrgMasterDataPage'

const pinCodeValidation = (value: string) =>
  /^[1-9][0-9]{5}$/.test(value)
    ? null
    : 'PIN code must be 6 digits and cannot start with 0'

const countryValidation = (value: string) =>
  value.length === 2 ? null : 'Country must be a two-letter code'

function BranchLabourCodeFields({
  values,
  setValue,
  disabled,
}: {
  values: Record<string, string>
  setValue: (name: string, value: string) => void
  disabled: boolean
}) {
  const typesQuery = useQuery({
    queryKey: ['org-establishment-types', 'options'],
    queryFn: async () => {
      const response = await api.get<EstablishmentType[]>('/org/establishment-types')
      return response.data
    },
  })
  const options = (typesQuery.data ?? [])
    .filter((type) => type.active)
    .map((type) => ({
      value: type.establishmentTypeId,
      label: `${type.typeCode} · ${type.typeName}`,
    }))

  return (
    <div className="grid gap-3 md:grid-cols-2">
      <SelectField
        label="Establishment type"
        name="establishmentTypeId"
        value={values.establishmentTypeId ?? ''}
        options={options}
        placeholder="Not configured"
        disabled={disabled}
        onChange={(value) => setValue('establishmentTypeId', value)}
      />
      <TextField
        label="Working conditions"
        name="workingConditions"
        maxLength={500}
        value={values.workingConditions ?? ''}
        disabled={disabled}
        onChange={(event) => setValue('workingConditions', event.target.value)}
      />
      <TextField
        label="Exemption flags"
        name="exemptionFlags"
        maxLength={500}
        value={values.exemptionFlags ?? ''}
        disabled={disabled}
        onChange={(event) => setValue('exemptionFlags', event.target.value)}
      />
    </div>
  )
}

export function BranchesPage() {
  return (
    <OrgMasterDataPage<Branch>
      title="Branches"
      description="Legal or geographic offices that contain work locations."
      endpoint="/org/branches"
      idKey="branchId"
      queryKey="org-branches"
      entityLabel="Branch"
      entityLabelPlural="Branches"
      readPermission="ORG_BRANCH_READ"
      writePermission="ORG_BRANCH_WRITE"
      columns={[
        {
          header: 'Code',
          render: (branch) => <span className="font-mono text-xs">{branch.branchCode}</span>,
        },
        { header: 'Name', render: (branch) => branch.branchName },
        {
          header: 'Location',
          render: (branch) =>
            [branch.city, branch.state].filter(Boolean).join(', ') || '—',
        },
      ]}
      fields={[
        {
          name: 'branchCode',
          label: 'Branch code',
          required: true,
          maxLength: 40,
          placeholder: 'HYD',
        },
        {
          name: 'branchName',
          label: 'Branch name',
          required: true,
          maxLength: 150,
          placeholder: 'Hyderabad Branch',
        },
        { name: 'addressLine1', label: 'Address line 1', maxLength: 200 },
        { name: 'addressLine2', label: 'Address line 2', maxLength: 200 },
        { name: 'city', label: 'City', maxLength: 100 },
        { name: 'state', label: 'State', maxLength: 100 },
        {
          name: 'pinCode',
          label: 'PIN code',
          maxLength: 6,
          validate: pinCodeValidation,
        },
        {
          name: 'country',
          label: 'Country code',
          maxLength: 2,
          hint: 'Two-letter ISO code, for example IN',
          validate: countryValidation,
        },
        {
          name: 'timezone',
          label: 'Timezone',
          maxLength: 50,
          hint: 'For example Asia/Kolkata',
        },
        { name: 'countryId', label: 'Country id', hidden: true },
        { name: 'stateId', label: 'State id', hidden: true },
        { name: 'cityId', label: 'City id', hidden: true },
        { name: 'establishmentTypeId', label: 'Establishment type id', hidden: true },
        { name: 'workingConditions', label: 'Working conditions', hidden: true, maxLength: 500 },
        { name: 'exemptionFlags', label: 'Exemption flags', hidden: true, maxLength: 500 },
      ]}
      fieldRenderers={{
        countryId: ({ values, setValue, disabled }) => (
          <GeographyFields values={values} onChange={setValue} disabled={disabled} />
        ),
        establishmentTypeId: ({ values, setValue, disabled }) => (
          <BranchLabourCodeFields
            values={values}
            setValue={setValue}
            disabled={disabled}
          />
        ),
      }}
      emptyValues={{
        branchCode: '',
        branchName: '',
        addressLine1: '',
        addressLine2: '',
        city: '',
        state: '',
        pinCode: '',
        country: 'IN',
        timezone: 'Asia/Kolkata',
        countryId: '',
        stateId: '',
        cityId: '',
        establishmentTypeId: '',
        workingConditions: '',
        exemptionFlags: '',
      }}
      toFormValues={(branch) => ({
        branchCode: branch.branchCode,
        branchName: branch.branchName,
        addressLine1: branch.addressLine1 ?? '',
        addressLine2: branch.addressLine2 ?? '',
        city: branch.city ?? '',
        state: branch.state ?? '',
        pinCode: branch.pinCode ?? '',
        country: branch.country ?? '',
        timezone: branch.timezone ?? '',
        countryId: branch.countryId ?? '',
        stateId: branch.stateId ?? '',
        cityId: branch.cityId ?? '',
        establishmentTypeId: branch.establishmentTypeId ?? '',
        workingConditions: branch.workingConditions ?? '',
        exemptionFlags: branch.exemptionFlags ?? '',
      })}
      buildPayload={(values) => ({
        branchCode: values.branchCode?.trim(),
        branchName: values.branchName?.trim(),
        addressLine1: values.addressLine1?.trim() || null,
        addressLine2: values.addressLine2?.trim() || null,
        city: values.city?.trim() || null,
        state: values.state?.trim() || null,
        pinCode: values.pinCode?.trim() || null,
        country: values.country?.trim() || null,
        timezone: values.timezone?.trim() || null,
        countryId: values.countryId || null,
        stateId: values.stateId || null,
        cityId: values.cityId || null,
        establishmentTypeId: values.establishmentTypeId || null,
        workingConditions: values.workingConditions?.trim() || null,
        exemptionFlags: values.exemptionFlags?.trim() || null,
      })}
    />
  )
}
