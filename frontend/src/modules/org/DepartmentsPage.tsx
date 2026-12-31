import { useQuery } from '@tanstack/react-query'
import { api } from '../../services/api'
import type { PageResponse } from '../../types/auth'
import type { Department } from '../../types/org'
import { OrgMasterDataPage } from './OrgMasterDataPage'

export function DepartmentsPage({ embedded = false }: { embedded?: boolean } = {}) {
  const parentOptionsQuery = useQuery({
    queryKey: ['org-departments', 'parent-options'],
    queryFn: async () => {
      const response = await api.get<PageResponse<Department>>('/org/departments', {
        params: { page: 0, size: 100 },
      })
      return response.data
    },
  })

  const parentOptions =
    parentOptionsQuery.data?.content.map((department) => ({
      value: department.departmentId,
      label: `${department.departmentCode} · ${department.departmentName}`,
    })) ?? []

  return (
    <OrgMasterDataPage<Department>
      title="Departments"
      description="Organize the company into a hierarchy of departments."
      endpoint="/org/departments"
      idKey="departmentId"
      queryKey="org-departments"
      entityLabel="Department"
      entityLabelPlural="Departments"
      readPermission="ORG_DEPARTMENT_READ"
      writePermission="ORG_DEPARTMENT_WRITE"
      columns={[
        {
          header: 'Code',
          render: (department) => (
            <span className="font-mono text-xs">{department.departmentCode}</span>
          ),
        },
        { header: 'Name', render: (department) => department.departmentName },
        {
          header: 'Parent',
          render: (department) => department.parentDepartmentName ?? '—',
        },
      ]}
      fields={[
        {
          name: 'departmentCode',
          label: 'Department code',
          required: true,
          maxLength: 40,
          placeholder: 'ENG',
        },
        {
          name: 'departmentName',
          label: 'Department name',
          required: true,
          maxLength: 150,
          placeholder: 'Engineering',
        },
        {
          name: 'parentDepartmentId',
          label: 'Parent department',
          type: 'select',
          options: parentOptions,
          placeholder: 'None (top level)',
        },
        {
          name: 'description',
          label: 'Description',
          type: 'textarea',
          maxLength: 500,
        },
      ]}
      embedded={embedded}
      emptyValues={{
        departmentCode: '',
        departmentName: '',
        parentDepartmentId: '',
        description: '',
      }}
      toFormValues={(department) => ({
        departmentCode: department.departmentCode,
        departmentName: department.departmentName,
        parentDepartmentId: department.parentDepartmentId ?? '',
        description: department.description ?? '',
      })}
      buildPayload={(values) => ({
        departmentCode: values.departmentCode?.trim(),
        departmentName: values.departmentName?.trim(),
        parentDepartmentId: values.parentDepartmentId || null,
        description: values.description?.trim() || null,
      })}
    />
  )
}
