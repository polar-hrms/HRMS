import type { EmploymentType } from '../../types/org'
import { OrgMasterDataPage } from './OrgMasterDataPage'

export function EmploymentTypesPage() {
  return (
    <OrgMasterDataPage<EmploymentType>
      title="Employment Types"
      description="Employment categories such as full time, part time, or contract."
      endpoint="/org/employment-types"
      importEndpoint="/org/employment-types/import-platform-defaults"
      idKey="employmentTypeId"
      queryKey="org-employment-types"
      entityLabel="Employment type"
      entityLabelPlural="Employment types"
      readPermission="ORG_EMPLOYMENT_TYPE_READ"
      writePermission="ORG_EMPLOYMENT_TYPE_WRITE"
      columns={[
        {
          header: 'Code',
          render: (employmentType) => (
            <span className="font-mono text-xs">{employmentType.employmentTypeCode}</span>
          ),
        },
        { header: 'Name', render: (employmentType) => employmentType.employmentTypeName },
        {
          header: 'Description',
          render: (employmentType) => employmentType.description ?? '—',
        },
      ]}
      fields={[
        {
          name: 'employmentTypeCode',
          label: 'Employment type code',
          required: true,
          maxLength: 40,
          placeholder: 'FULL',
        },
        {
          name: 'employmentTypeName',
          label: 'Employment type name',
          required: true,
          maxLength: 100,
          placeholder: 'Full Time',
        },
        {
          name: 'description',
          label: 'Description',
          type: 'textarea',
          maxLength: 500,
        },
      ]}
      emptyValues={{
        employmentTypeCode: '',
        employmentTypeName: '',
        description: '',
      }}
      toFormValues={(employmentType) => ({
        employmentTypeCode: employmentType.employmentTypeCode,
        employmentTypeName: employmentType.employmentTypeName,
        description: employmentType.description ?? '',
      })}
      buildPayload={(values) => ({
        employmentTypeCode: values.employmentTypeCode?.trim(),
        employmentTypeName: values.employmentTypeName?.trim(),
        description: values.description?.trim() || null,
      })}
    />
  )
}
