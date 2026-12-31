import { useQuery } from '@tanstack/react-query'
import { api } from '../../services/api'
import type { PageResponse } from '../../types/auth'
import type { Branch, WorkLocation } from '../../types/org'
import { GeographyFields } from './GeographyFields'
import { OrgMasterDataPage } from './OrgMasterDataPage'

const pinCodeValidation = (value: string) =>
  /^[1-9][0-9]{5}$/.test(value)
    ? null
    : 'PIN code must be 6 digits and cannot start with 0'

export function WorkLocationsPage() {
  const branchesQuery = useQuery({
    queryKey: ['org-branches', 'options'],
    queryFn: async () => {
      const response = await api.get<PageResponse<Branch>>('/org/branches', {
        params: { page: 0, size: 100 },
      })
      return response.data
    },
  })

  const branchOptions =
    branchesQuery.data?.content.map((branch) => ({
      value: branch.branchId,
      label: `${branch.branchCode} · ${branch.branchName}`,
    })) ?? []

  return (
    <OrgMasterDataPage<WorkLocation>
      title="Work Locations"
      description="Specific offices or sites within a branch where employees work."
      endpoint="/org/work-locations"
      idKey="workLocationId"
      queryKey="org-work-locations"
      entityLabel="Work location"
      entityLabelPlural="Work locations"
      readPermission="ORG_WORK_LOCATION_READ"
      writePermission="ORG_WORK_LOCATION_WRITE"
      columns={[
        {
          header: 'Code',
          render: (location) => (
            <span className="font-mono text-xs">{location.workLocationCode}</span>
          ),
        },
        { header: 'Name', render: (location) => location.workLocationName },
        { header: 'Branch', render: (location) => location.branchName },
        {
          header: 'Location',
          render: (location) =>
            [location.city, location.state].filter(Boolean).join(', ') || '—',
        },
      ]}
      filterFields={[
        {
          name: 'branchId',
          label: 'Branch',
          type: 'select',
          options: branchOptions,
          placeholder: 'All branches',
        },
      ]}
      fields={[
        {
          name: 'branchId',
          label: 'Branch',
          required: true,
          type: 'select',
          options: branchOptions,
          placeholder: 'Select a branch',
        },
        {
          name: 'workLocationCode',
          label: 'Work location code',
          required: true,
          maxLength: 40,
          placeholder: 'HYD-HQ',
        },
        {
          name: 'workLocationName',
          label: 'Work location name',
          required: true,
          maxLength: 150,
          placeholder: 'Hyderabad HQ',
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
        { name: 'countryId', label: 'Country id', hidden: true },
        { name: 'stateId', label: 'State id', hidden: true },
        { name: 'cityId', label: 'City id', hidden: true },
        {
          name: 'ipAllowlist',
          label: 'Punch IP allow-list',
          maxLength: 1000,
          placeholder: '10.0.0.0/8, 192.168.1.20 (leave empty to allow all)',
        },
      ]}
      fieldRenderers={{
        countryId: ({ values, setValue, disabled }) => (
          <GeographyFields values={values} onChange={setValue} disabled={disabled} />
        ),
      }}
      emptyValues={{
        branchId: '',
        workLocationCode: '',
        workLocationName: '',
        addressLine1: '',
        addressLine2: '',
        city: '',
        state: '',
        pinCode: '',
        countryId: '',
        stateId: '',
        cityId: '',
        ipAllowlist: '',
      }}
      toFormValues={(location) => ({
        branchId: location.branchId,
        workLocationCode: location.workLocationCode,
        workLocationName: location.workLocationName,
        addressLine1: location.addressLine1 ?? '',
        addressLine2: location.addressLine2 ?? '',
        city: location.city ?? '',
        state: location.state ?? '',
        pinCode: location.pinCode ?? '',
        countryId: location.countryId ?? '',
        stateId: location.stateId ?? '',
        cityId: location.cityId ?? '',
        ipAllowlist: location.ipAllowlist ?? '',
      })}
      buildPayload={(values) => ({
        branchId: values.branchId,
        workLocationCode: values.workLocationCode?.trim(),
        workLocationName: values.workLocationName?.trim(),
        addressLine1: values.addressLine1?.trim() || null,
        addressLine2: values.addressLine2?.trim() || null,
        city: values.city?.trim() || null,
        state: values.state?.trim() || null,
        pinCode: values.pinCode?.trim() || null,
        countryId: values.countryId || null,
        stateId: values.stateId || null,
        cityId: values.cityId || null,
        ipAllowlist: values.ipAllowlist?.trim() || null,
      })}
    />
  )
}
