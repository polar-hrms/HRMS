import type { EmployeeDetail } from '../../types/employee'
import { StatusBadge } from '../../components/StatusBadge'
import { Card } from '../../components/ui/Card'

function Field({ label, value }: { label: string; value: string | number | null }) {
  return (
    <div>
      <dt className="text-text-muted">{label}</dt>
      <dd className="font-medium text-text-primary break-words">
        {value === null || value === '' ? '—' : value}
      </dd>
    </div>
  )
}

export function EmployeeProfileCard({ employee }: { employee: EmployeeDetail }) {
  const fullName = [employee.firstName, employee.middleName, employee.lastName]
    .filter(Boolean)
    .join(' ')

  return (
    <Card className="p-4 space-y-4" padded={false}>
      <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h2 className="text-2xl font-semibold text-text-primary">{fullName}</h2>
          <p className="text-text-secondary mt-1 font-mono text-sm">{employee.employeeCode}</p>
        </div>
        <div className="flex items-center gap-3">
          <StatusBadge status={employee.employmentStatus} />
          {!employee.active && (
            <span className="px-2 py-1 rounded-full text-xs font-medium bg-surface-muted text-text-secondary">
              Record inactive
            </span>
          )}
        </div>
      </div>

      <section>
        <h2 className="text-sm font-semibold text-text-primary uppercase tracking-wide mb-3">
          Personal
        </h2>
        <dl className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-4 text-sm">
          <Field label="Official email" value={employee.officialEmail} />
          <Field label="Personal email" value={employee.personalEmail} />
          <Field label="Contact number" value={employee.contactNumber} />
          <Field label="Date of birth" value={employee.dateOfBirth} />
          <Field label="Gender" value={employee.gender} />
        </dl>
      </section>

      <section>
        <h2 className="text-sm font-semibold text-text-primary uppercase tracking-wide mb-3">
          Employment
        </h2>
        <dl className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-4 text-sm">
          <Field label="Date of joining" value={employee.dateOfJoining} />
          <Field label="Department" value={employee.departmentName} />
          <Field label="Designation" value={employee.designationName} />
          <Field label="Reporting manager" value={employee.reportingManagerName} />
          <Field label="Employment type" value={employee.employmentTypeName} />
          <Field label="Work location" value={employee.workLocationName} />
          <Field label="Branch" value={employee.branchName} />
          <Field label="Qualification" value={employee.qualification} />
          <Field label="Work experience (years)" value={employee.workExperienceYears} />
          {employee.probationEndDate ? (
            <Field label="Probation ends" value={employee.probationEndDate} />
          ) : null}
          {employee.confirmationDate ? (
            <Field label="Confirmed on" value={employee.confirmationDate} />
          ) : null}
        </dl>
      </section>

      {employee.customFields && Object.keys(employee.customFields).length > 0 && (
        <section>
          <h2 className="text-sm font-semibold text-text-primary uppercase tracking-wide mb-3">
            Additional fields
          </h2>
          <dl className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-4 text-sm">
            {Object.entries(employee.customFields).map(([key, value]) => (
              <Field
                key={key}
                label={key.replace(/_/g, ' ').toLowerCase()}
                value={value}
              />
            ))}
          </dl>
        </section>
      )}
    </Card>
  )
}
