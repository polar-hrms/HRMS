import type { Designation } from '../../types/org'
import { OrgMasterDataPage } from './OrgMasterDataPage'

export function DesignationsPage() {
  return (
    <OrgMasterDataPage<Designation>
      title="Designations"
      description="Job titles and roles used when assigning employees."
      endpoint="/org/designations"
      idKey="designationId"
      queryKey="org-designations"
      entityLabel="Designation"
      entityLabelPlural="Designations"
      readPermission="ORG_DESIGNATION_READ"
      writePermission="ORG_DESIGNATION_WRITE"
      columns={[
        {
          header: 'Code',
          render: (designation) => (
            <span className="font-mono text-xs">{designation.designationCode}</span>
          ),
        },
        { header: 'Name', render: (designation) => designation.designationName },
        {
          header: 'Description',
          render: (designation) => designation.description ?? '—',
        },
      ]}
      fields={[
        {
          name: 'designationCode',
          label: 'Designation code',
          required: true,
          maxLength: 40,
          placeholder: 'SE',
        },
        {
          name: 'designationName',
          label: 'Designation name',
          required: true,
          maxLength: 150,
          placeholder: 'Software Engineer',
        },
        {
          name: 'description',
          label: 'Description',
          type: 'textarea',
          maxLength: 500,
        },
      ]}
      emptyValues={{ designationCode: '', designationName: '', description: '' }}
      toFormValues={(designation) => ({
        designationCode: designation.designationCode,
        designationName: designation.designationName,
        description: designation.description ?? '',
      })}
      buildPayload={(values) => ({
        designationCode: values.designationCode?.trim(),
        designationName: values.designationName?.trim(),
        description: values.description?.trim() || null,
      })}
    />
  )
}
