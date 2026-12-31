import { useMemo, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../../services/api'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import type { PageResponse } from '../../types/auth'
import type {
  CostCenter,
  Department,
  Designation,
  Division,
  JobGrade,
  Position,
  Team,
  TeamMember,
  WorkLocation,
} from '../../types/org'
import type { EmployeeSummary } from '../../types/employee'
import { PageHeader } from '../../components/ui/PageHeader'
import { Tabs } from '../../components/ui/Tabs'
import { Modal } from '../../components/ui/Modal'
import { Button } from '../../components/ui/Button'
import { Badge } from '../../components/ui/Badge'
import { Combobox } from '../../components/ui/Combobox'
import { SelectField } from '../../components/FormFields'
import { useToast } from '../../components/ui/toastContext'
import { useAuth } from '../../auth/AuthContext'
import { DepartmentsPage } from './DepartmentsPage'
import { StructurePanel } from './StructurePanel'

type TabId =
  | 'departments'
  | 'divisions'
  | 'teams'
  | 'job-grades'
  | 'cost-centers'
  | 'positions'

const TABS: Array<{ id: TabId; label: string }> = [
  { id: 'teams', label: 'Teams' },
  { id: 'departments', label: 'Departments' },
  { id: 'divisions', label: 'Divisions' },
  { id: 'job-grades', label: 'Job Grades' },
  { id: 'cost-centers', label: 'Cost Centers' },
  { id: 'positions', label: 'Positions' },
]

interface Lookups {
  employees: Array<{ value: string; label: string; hint?: string }>
  departments: Array<{ value: string; label: string }>
  divisions: Array<{ value: string; label: string }>
  teams: Array<{ value: string; label: string }>
  jobGrades: Array<{ value: string; label: string }>
  costCenters: Array<{ value: string; label: string }>
  workLocations: Array<{ value: string; label: string }>
  designations: Array<{ value: string; label: string }>
}

async function fetchLookup<T>(
  path: string,
  toOption: (item: T) => { value: string; label: string }
): Promise<Array<{ value: string; label: string }>> {
  const response = await api.get<PageResponse<T>>(path, {
    params: { page: 0, size: 100 },
  })
  return response.data.content.map(toOption)
}

const STATUS_OPTIONS = [
  { value: 'OPEN', label: 'Open' },
  { value: 'ON_HOLD', label: 'On hold' },
]

export function OrgStructurePage() {
  const [searchParams, setSearchParams] = useSearchParams()
  const requested = searchParams.get('tab') as TabId | null
  const activeTab: TabId = TABS.some((tab) => tab.id === requested)
    ? (requested as TabId)
    : 'teams'
  const setActiveTab = (tab: string) => {
    setSearchParams(tab === 'teams' ? {} : { tab }, { replace: true })
  }

  const queryClient = useQueryClient()
  const { push } = useToast()
  const { user } = useAuth()
  const [membersTeam, setMembersTeam] = useState<Team | null>(null)
  const [assignPosition, setAssignPosition] = useState<Position | null>(null)

  const lookupsQuery = useQuery({
    queryKey: ['org-structure-lookups'],
    queryFn: async (): Promise<Lookups> => {
      const [
        employees,
        departments,
        divisions,
        teams,
        jobGrades,
        costCenters,
        workLocations,
        designations,
      ] = await Promise.all([
        fetchLookup<EmployeeSummary>('/employees', (employee) => ({
          value: employee.employeeId,
          label: `${employee.employeeCode} · ${employee.firstName} ${employee.lastName}`,
        })),
        fetchLookup<Department>('/org/departments', (department) => ({
          value: department.departmentId,
          label: `${department.departmentCode} · ${department.departmentName}`,
        })),
        fetchLookup<Division>('/org/divisions', (division) => ({
          value: division.divisionId,
          label: `${division.divisionCode} · ${division.divisionName}`,
        })),
        fetchLookup<Team>('/org/teams', (team) => ({
          value: team.teamId,
          label: `${team.teamCode} · ${team.teamName}`,
        })),
        fetchLookup<JobGrade>('/org/job-grades', (grade) => ({
          value: grade.jobGradeId,
          label: `${grade.gradeCode} · ${grade.gradeName}`,
        })),
        fetchLookup<CostCenter>('/org/cost-centers', (center) => ({
          value: center.costCenterId,
          label: `${center.costCenterCode} · ${center.costCenterName}`,
        })),
        fetchLookup<WorkLocation>('/org/work-locations', (location) => ({
          value: location.workLocationId,
          label: `${location.workLocationCode} · ${location.workLocationName}`,
        })),
        fetchLookup<Designation>('/org/designations', (designation) => ({
          value: designation.designationId,
          label: `${designation.designationCode} · ${designation.designationName}`,
        })),
      ])
      return {
        employees,
        departments,
        divisions,
        teams,
        jobGrades,
        costCenters,
        workLocations,
        designations,
      }
    },
  })

  const lookups: Lookups = useMemo(
    () =>
      lookupsQuery.data ?? {
        employees: [],
        departments: [],
        divisions: [],
        teams: [],
        jobGrades: [],
        costCenters: [],
        workLocations: [],
        designations: [],
      },
    [lookupsQuery.data]
  )

  return (
    <div className="space-y-4">
      <PageHeader
        title="Org Masters"
        description="Teams open by default; departments, divisions, grades, cost centers and positions share the same workspace."
        meta={lookupsQuery.isLoading ? 'Loading structure lookups…' : undefined}
      />

      <Tabs
        ariaLabel="Organization structure sections"
        tabs={TABS}
        value={activeTab}
        onChange={setActiveTab}
      />

      <div
        role="tabpanel"
        id={`panel-${activeTab}`}
        aria-labelledby={`tab-${activeTab}`}
        className="pt-2"
      >
        {(activeTab === 'job-grades' || activeTab === 'cost-centers' || activeTab === 'positions') && (
          <p className="mb-3 rounded-lg border border-border-default bg-surface-bg px-3 py-2 text-sm text-text-secondary">
            Reference data only. These masters are available for organisation setup but are not linked to
            employee records or payroll in this release.
          </p>
        )}

        {activeTab === 'departments' && <DepartmentsPage embedded />}

        {activeTab === 'divisions' && (
          <StructurePanel<Division>
            title="Divisions"
            description="Group departments into business divisions with an accountable head."
            endpoint="/org/divisions"
            idKey="divisionId"
            queryKey="org-divisions-depth"
            entityLabel="Division"
            readPermission="ORG_DIVISION_READ"
            writePermission="ORG_DIVISION_WRITE"
            columns={[
              {
                header: 'Code',
                render: (division) => (
                  <span className="font-mono text-xs">{division.divisionCode}</span>
                ),
              },
              { header: 'Name', render: (division) => division.divisionName },
              { header: 'Head', render: (division) => division.headEmployeeName ?? '—' },
            ]}
            fields={[
              {
                name: 'divisionCode',
                label: 'Division code',
                required: true,
                maxLength: 40,
                placeholder: 'ENG',
              },
              {
                name: 'divisionName',
                label: 'Division name',
                required: true,
                maxLength: 150,
                placeholder: 'Engineering',
              },
              {
                name: 'headEmployeeId',
                label: 'Division head',
                type: 'select',
                options: lookups.employees,
                placeholder: 'Not assigned',
              },
              { name: 'description', label: 'Description', type: 'textarea', maxLength: 2000 },
            ]}
            emptyValues={{
              divisionCode: '',
              divisionName: '',
              headEmployeeId: '',
              description: '',
            }}
            toFormValues={(division) => ({
              divisionCode: division.divisionCode,
              divisionName: division.divisionName,
              headEmployeeId: division.headEmployeeId ?? '',
              description: division.description ?? '',
            })}
            buildPayload={(values) => ({
              divisionCode: values.divisionCode?.trim(),
              divisionName: values.divisionName?.trim(),
              headEmployeeId: values.headEmployeeId || null,
              description: values.description?.trim() || null,
            })}
          />
        )}

        {activeTab === 'teams' && (
          <StructurePanel<Team>
            title="Teams"
            description="Small delivery groups inside a department or division."
            endpoint="/org/teams"
            idKey="teamId"
            queryKey="org-teams-depth"
            entityLabel="Team"
            readPermission="ORG_TEAM_READ"
            writePermission="ORG_TEAM_WRITE"
            columns={[
              {
                header: 'Code',
                render: (team) => <span className="font-mono text-xs">{team.teamCode}</span>,
              },
              { header: 'Name', render: (team) => team.teamName },
              { header: 'Division', render: (team) => team.divisionName ?? '—' },
              { header: 'Lead', render: (team) => team.leadEmployeeName ?? '—' },
              { header: 'Members', render: (team) => String(team.memberCount) },
            ]}
            fields={[
              {
                name: 'teamCode',
                label: 'Team code',
                required: true,
                maxLength: 40,
                placeholder: 'CORE',
              },
              {
                name: 'teamName',
                label: 'Team name',
                required: true,
                maxLength: 150,
                placeholder: 'Core Platform',
              },
              {
                name: 'divisionId',
                label: 'Division',
                type: 'select',
                options: lookups.divisions,
              },
              {
                name: 'departmentId',
                label: 'Department',
                type: 'select',
                options: lookups.departments,
              },
              {
                name: 'parentTeamId',
                label: 'Parent team',
                type: 'select',
                options: lookups.teams,
              },
              {
                name: 'leadEmployeeId',
                label: 'Team lead',
                type: 'select',
                options: lookups.employees,
              },
              { name: 'description', label: 'Description', type: 'textarea', maxLength: 2000 },
            ]}
            emptyValues={{
              teamCode: '',
              teamName: '',
              divisionId: '',
              departmentId: '',
              parentTeamId: '',
              leadEmployeeId: '',
              description: '',
            }}
            toFormValues={(team) => ({
              teamCode: team.teamCode,
              teamName: team.teamName,
              divisionId: team.divisionId ?? '',
              departmentId: team.departmentId ?? '',
              parentTeamId: team.parentTeamId ?? '',
              leadEmployeeId: team.leadEmployeeId ?? '',
              description: team.description ?? '',
            })}
            buildPayload={(values) => ({
              teamCode: values.teamCode?.trim(),
              teamName: values.teamName?.trim(),
              divisionId: values.divisionId || null,
              departmentId: values.departmentId || null,
              parentTeamId: values.parentTeamId || null,
              leadEmployeeId: values.leadEmployeeId || null,
              description: values.description?.trim() || null,
            })}
            rowActions={(team) => (
              <Button variant="secondary" size="sm" onClick={() => setMembersTeam(team)}>
                Members
              </Button>
            )}
          />
        )}

        {activeTab === 'job-grades' && (
          <StructurePanel<JobGrade>
            title="Job Grades"
            description="Compensation bands used to classify positions."
            endpoint="/org/job-grades"
            idKey="jobGradeId"
            queryKey="org-job-grades"
            entityLabel="Job grade"
            readPermission="ORG_JOB_GRADE_READ"
            writePermission="ORG_JOB_GRADE_WRITE"
            columns={[
              {
                header: 'Code',
                render: (grade) => <span className="font-mono text-xs">{grade.gradeCode}</span>,
              },
              { header: 'Name', render: (grade) => grade.gradeName },
              { header: 'Level', render: (grade) => String(grade.level) },
              {
                header: 'Salary band',
                render: (grade) =>
                  grade.salaryBandMin === null && grade.salaryBandMax === null
                    ? '—'
                    : `${grade.salaryBandMin ?? 0} – ${grade.salaryBandMax ?? '∞'}`,
              },
            ]}
            fields={[
              {
                name: 'gradeCode',
                label: 'Grade code',
                required: true,
                maxLength: 40,
                placeholder: 'L3',
              },
              {
                name: 'gradeName',
                label: 'Grade name',
                required: true,
                maxLength: 120,
                placeholder: 'Senior',
              },
              { name: 'level', label: 'Level', type: 'number', required: true, min: 1 },
              { name: 'salaryBandMin', label: 'Salary band minimum', type: 'number', min: 0 },
              { name: 'salaryBandMax', label: 'Salary band maximum', type: 'number', min: 0 },
              { name: 'description', label: 'Description', type: 'textarea', maxLength: 2000 },
            ]}
            emptyValues={{
              gradeCode: '',
              gradeName: '',
              level: '1',
              salaryBandMin: '',
              salaryBandMax: '',
              description: '',
            }}
            toFormValues={(grade) => ({
              gradeCode: grade.gradeCode,
              gradeName: grade.gradeName,
              level: String(grade.level),
              salaryBandMin: grade.salaryBandMin === null ? '' : String(grade.salaryBandMin),
              salaryBandMax: grade.salaryBandMax === null ? '' : String(grade.salaryBandMax),
              description: grade.description ?? '',
            })}
            buildPayload={(values) => ({
              gradeCode: values.gradeCode?.trim(),
              gradeName: values.gradeName?.trim(),
              level: Number(values.level),
              salaryBandMin:
                values.salaryBandMin === '' ? null : Number(values.salaryBandMin),
              salaryBandMax:
                values.salaryBandMax === '' ? null : Number(values.salaryBandMax),
              description: values.description?.trim() || null,
            })}
          />
        )}

        {activeTab === 'cost-centers' && (
          <StructurePanel<CostCenter>
            title="Cost Centers"
            description="Accounting units that positions and payroll costs roll up to."
            endpoint="/org/cost-centers"
            idKey="costCenterId"
            queryKey="org-cost-centers"
            entityLabel="Cost center"
            readPermission="ORG_COST_CENTER_READ"
            writePermission="ORG_COST_CENTER_WRITE"
            columns={[
              {
                header: 'Code',
                render: (center) => (
                  <span className="font-mono text-xs">{center.costCenterCode}</span>
                ),
              },
              { header: 'Name', render: (center) => center.costCenterName },
              { header: 'Parent', render: (center) => center.parentCostCenterName ?? '—' },
              { header: 'Manager', render: (center) => center.managerEmployeeName ?? '—' },
            ]}
            fields={[
              {
                name: 'costCenterCode',
                label: 'Cost center code',
                required: true,
                maxLength: 40,
                placeholder: 'CC-ENG',
              },
              {
                name: 'costCenterName',
                label: 'Cost center name',
                required: true,
                maxLength: 150,
                placeholder: 'Engineering',
              },
              {
                name: 'parentCostCenterId',
                label: 'Parent cost center',
                type: 'select',
                options: lookups.costCenters,
              },
              {
                name: 'managerEmployeeId',
                label: 'Manager',
                type: 'select',
                options: lookups.employees,
              },
              { name: 'description', label: 'Description', type: 'textarea', maxLength: 2000 },
            ]}
            emptyValues={{
              costCenterCode: '',
              costCenterName: '',
              parentCostCenterId: '',
              managerEmployeeId: '',
              description: '',
            }}
            toFormValues={(center) => ({
              costCenterCode: center.costCenterCode,
              costCenterName: center.costCenterName,
              parentCostCenterId: center.parentCostCenterId ?? '',
              managerEmployeeId: center.managerEmployeeId ?? '',
              description: center.description ?? '',
            })}
            buildPayload={(values) => ({
              costCenterCode: values.costCenterCode?.trim(),
              costCenterName: values.costCenterName?.trim(),
              parentCostCenterId: values.parentCostCenterId || null,
              managerEmployeeId: values.managerEmployeeId || null,
              description: values.description?.trim() || null,
            })}
          />
        )}

        {activeTab === 'positions' && (
          <StructurePanel<Position>
            title="Positions"
            description="Approved headcount slots. Fill a position to link it to an employee."
            endpoint="/org/positions"
            idKey="positionId"
            queryKey="org-positions"
            entityLabel="Position"
            readPermission="ORG_POSITION_READ"
            writePermission="ORG_POSITION_WRITE"
            supportsStatus={false}
            filters={[
              { name: 'status', label: 'Status', options: STATUS_OPTIONS },
              { name: 'departmentId', label: 'Department', options: lookups.departments },
            ]}
            columns={[
              {
                header: 'Code',
                render: (position) => (
                  <span className="font-mono text-xs">{position.positionCode}</span>
                ),
              },
              { header: 'Title', render: (position) => position.positionTitle },
              { header: 'Grade', render: (position) => position.gradeCode ?? '—' },
              { header: 'Department', render: (position) => position.departmentName ?? '—' },
              {
                header: 'Status',
                render: (position) => (
                  <Badge tone={position.status === 'FILLED' ? 'success' : 'neutral'}>
                    {position.status.replaceAll('_', ' ')}
                  </Badge>
                ),
              },
              {
                header: 'Incumbent',
                render: (position) => position.incumbentEmployeeName ?? 'Vacant',
              },
            ]}
            fields={[
              {
                name: 'positionCode',
                label: 'Position code',
                required: true,
                maxLength: 40,
                placeholder: 'SE-001',
              },
              {
                name: 'positionTitle',
                label: 'Position title',
                required: true,
                maxLength: 150,
                placeholder: 'Software Engineer',
              },
              { name: 'jobGradeId', label: 'Job grade', type: 'select', options: lookups.jobGrades },
              {
                name: 'departmentId',
                label: 'Department',
                type: 'select',
                options: lookups.departments,
              },
              {
                name: 'workLocationId',
                label: 'Work location',
                type: 'select',
                options: lookups.workLocations,
              },
              {
                name: 'designationId',
                label: 'Designation',
                type: 'select',
                options: lookups.designations,
              },
              { name: 'fteBudget', label: 'FTE budget', type: 'number', required: true, min: 0.01, step: '0.01' },
              {
                name: 'status',
                label: 'Status',
                type: 'select',
                required: true,
                options: STATUS_OPTIONS,
              },
              { name: 'description', label: 'Description', type: 'textarea', maxLength: 2000 },
            ]}
            emptyValues={{
              positionCode: '',
              positionTitle: '',
              jobGradeId: '',
              departmentId: '',
              workLocationId: '',
              designationId: '',
              fteBudget: '1.00',
              status: 'OPEN',
              description: '',
            }}
            toFormValues={(position) => ({
              positionCode: position.positionCode,
              positionTitle: position.positionTitle,
              jobGradeId: position.jobGradeId ?? '',
              departmentId: position.departmentId ?? '',
              workLocationId: position.workLocationId ?? '',
              designationId: position.designationId ?? '',
              fteBudget: String(position.fteBudget),
              status: position.status === 'FILLED' ? 'OPEN' : position.status,
              description: position.description ?? '',
            })}
            buildPayload={(values) => ({
              positionCode: values.positionCode?.trim(),
              positionTitle: values.positionTitle?.trim(),
              jobGradeId: values.jobGradeId || null,
              departmentId: values.departmentId || null,
              workLocationId: values.workLocationId || null,
              designationId: values.designationId || null,
              fteBudget: Number(values.fteBudget),
              status: values.status,
              description: values.description?.trim() || null,
            })}
            rowActions={(position) => (
              <Button variant="secondary" size="sm" onClick={() => setAssignPosition(position)}>
                {position.status === 'FILLED' ? 'Reassign' : 'Assign'}
              </Button>
            )}
          />
        )}
      </div>

      {membersTeam && (
        <TeamMembersModal
          team={membersTeam}
          employees={lookups.employees}
          onClose={() => setMembersTeam(null)}
          onChanged={() => {
            queryClient.invalidateQueries({ queryKey: ['org-teams-depth'] })
            queryClient.invalidateQueries({ queryKey: ['org-structure-lookups'] })
          }}
          push={push}
        />
      )}

      {assignPosition && (
        <AssignIncumbentModal
          position={assignPosition}
          employees={lookups.employees}
          onClose={() => setAssignPosition(null)}
          onChanged={() => {
            queryClient.invalidateQueries({ queryKey: ['org-positions'] })
            queryClient.invalidateQueries({ queryKey: ['org-structure-lookups'] })
          }}
          push={push}
        />
      )}

      {user && lookupsQuery.isError && (
        <p role="alert" className="text-sm text-red-700">
          Some dropdown options could not be loaded. Refresh to try again.
        </p>
      )}
    </div>
  )
}

function TeamMembersModal({
  team,
  employees,
  onClose,
  onChanged,
  push,
}: {
  team: Team
  employees: Array<{ value: string; label: string; hint?: string }>
  onClose: () => void
  onChanged: () => void
  push: ReturnType<typeof useToast>['push']
}) {
  const queryClient = useQueryClient()
  const [employeeId, setEmployeeId] = useState('')
  const [role, setRole] = useState('MEMBER')

  const membersQuery = useQuery({
    queryKey: ['org-team-members', team.teamId],
    queryFn: async () => {
      const response = await api.get<TeamMember[]>(`/org/teams/${team.teamId}/members`)
      return response.data
    },
  })

  const addMutation = useMutation({
    mutationFn: async () => {
      await api.post(`/org/teams/${team.teamId}/members`, { employeeId, role })
    },
    onSuccess: async () => {
      push({ tone: 'success', title: 'Team member added.' })
      setEmployeeId('')
      await queryClient.invalidateQueries({ queryKey: ['org-team-members', team.teamId] })
      onChanged()
    },
    onError: (error) => {
      push({
        tone: 'error',
        title: 'Unable to add the member',
        description: apiErrorMessage(error, 'The employee could not be added to the team.'),
      })
    },
  })

  const removeMutation = useMutation({
    mutationFn: async (teamMemberId: string) => {
      await api.delete(`/org/teams/${team.teamId}/members/${teamMemberId}`)
    },
    onSuccess: async () => {
      push({ tone: 'success', title: 'Team member removed.' })
      await queryClient.invalidateQueries({ queryKey: ['org-team-members', team.teamId] })
      onChanged()
    },
    onError: (error) => {
      push({
        tone: 'error',
        title: 'Unable to remove the member',
        description: apiErrorMessage(error, 'The member could not be removed.'),
      })
    },
  })

  const available = employees.filter(
    (option) => !membersQuery.data?.some((member) => member.employeeId === option.value)
  )

  return (
    <Modal
      open
      title={`${team.teamName} members`}
      description="Add or remove employees from this team."
      onClose={onClose}
      footer={
        <Button variant="secondary" onClick={onClose}>
          Done
        </Button>
      }
    >
      <div className="space-y-4">
        <div className="grid grid-cols-1 gap-3 sm:grid-cols-[1fr_140px_auto] sm:items-end">
          <Combobox
            label="Employee"
            name="team-member-employee"
            value={employeeId}
            onChange={setEmployeeId}
            options={available}
            placeholder="Search employees…"
            loading={membersQuery.isLoading}
          />
          <SelectField
            label="Role"
            name="team-member-role"
            value={role}
            options={[
              { value: 'MEMBER', label: 'Member' },
              { value: 'LEAD', label: 'Lead' },
            ]}
            onChange={setRole}
          />
          <Button
            onClick={() => addMutation.mutate()}
            disabled={!employeeId}
            loading={addMutation.isPending}
          >
            Add
          </Button>
        </div>

        {membersQuery.isLoading && <p className="text-sm text-text-secondary">Loading members…</p>}
        {membersQuery.isError && (
          <p role="alert" className="text-sm text-red-700">
            Unable to load team members.
          </p>
        )}
        {membersQuery.data?.length === 0 && (
          <p className="text-sm text-text-secondary">No members yet.</p>
        )}
        {membersQuery.data && membersQuery.data.length > 0 && (
          <ul className="divide-y divide-border-default rounded-lg border border-border-default">
            {membersQuery.data.map((member) => (
              <li
                key={member.teamMemberId}
                className="flex flex-wrap items-center justify-between gap-2 px-3 py-2"
              >
                <div className="min-w-0">
                  <p className="truncate text-sm font-medium text-text-primary">
                    {member.employeeName}
                  </p>
                  <p className="text-xs text-text-muted">
                    {member.employeeCode} · {member.role}
                  </p>
                </div>
                <Button
                  variant="destructive"
                  size="sm"
                  onClick={() => removeMutation.mutate(member.teamMemberId)}
                  loading={removeMutation.isPending}
                >
                  Remove
                </Button>
              </li>
            ))}
          </ul>
        )}
      </div>
    </Modal>
  )
}

function AssignIncumbentModal({
  position,
  employees,
  onClose,
  onChanged,
  push,
}: {
  position: Position
  employees: Array<{ value: string; label: string; hint?: string }>
  onClose: () => void
  onChanged: () => void
  push: ReturnType<typeof useToast>['push']
}) {
  const [employeeId, setEmployeeId] = useState(position.incumbentEmployeeId ?? '')

  const mutation = useMutation({
    mutationFn: async () => {
      await api.put(`/org/positions/${position.positionId}/incumbent`, {
        employeeId: employeeId || null,
      })
    },
    onSuccess: () => {
      push({
        tone: 'success',
        title: employeeId ? 'Position filled.' : 'Position vacated.',
      })
      onChanged()
      onClose()
    },
    onError: (error) => {
      push({
        tone: 'error',
        title: 'Unable to update the incumbent',
        description: apiErrorMessage(error, 'The position could not be updated.'),
      })
    },
  })

  return (
    <Modal
      open
      title={`Assign ${position.positionCode}`}
      description={position.positionTitle}
      onClose={onClose}
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Cancel
          </Button>
          <Button onClick={() => mutation.mutate()} loading={mutation.isPending}>
            Save incumbent
          </Button>
        </>
      }
    >
      <div className="space-y-3">
        <Combobox
          label="Employee"
          name="position-incumbent"
          value={employeeId}
          onChange={setEmployeeId}
          options={employees}
          placeholder="Search employees…"
        />
        <p className="text-xs text-text-muted">
          Clearing the employee and saving vacates the position.
        </p>
        {position.status === 'FILLED' && position.incumbentEmployeeName && (
          <p className="text-sm text-text-secondary">
            Current incumbent: <strong>{position.incumbentEmployeeName}</strong>
          </p>
        )}
      </div>
    </Modal>
  )
}
