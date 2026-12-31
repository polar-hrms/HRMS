import { ChevronDown, ChevronRight, Users } from 'lucide-react'
import { Avatar } from '../../components/ui/Avatar'
import { Badge } from '../../components/ui/Badge'
import type { OrgChartNode } from '../../types/org'
import { statusPresentation } from './orgChartUtils'

const LINE_CLASS = 'bg-slate-300'

export interface OrgChartBranchProps {
  node: OrgChartNode
  collapsed: Record<string, boolean>
  forceExpanded: boolean
  matchedIds: Set<string>
  onToggle: (employeeId: string) => void
  onSelect: (employeeId: string) => void
  depth?: number
  hasLineLeft?: boolean
  hasLineRight?: boolean
}

function OrgChartNodeCard({
  node,
  matched,
  isRoot,
  onSelect,
}: {
  node: OrgChartNode
  matched: boolean
  isRoot: boolean
  onSelect: (employeeId: string) => void
}) {
  const status = statusPresentation(node.employmentStatus)
  const reports = Math.max(node.childCount, node.children.length)

  return (
    <button
      type="button"
      onClick={() => onSelect(node.employeeId)}
      aria-haspopup="dialog"
      aria-label={`View details for ${node.fullName}`}
      data-match={matched ? 'true' : undefined}
      className={[
        'group flex flex-col items-center rounded-xl border bg-surface-white p-3 text-center shadow-sm transition-all',
        'hover:-translate-y-0.5 hover:border-brand-navy/50 hover:shadow-md',
        'focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-navy focus-visible:ring-offset-2',
        isRoot ? 'w-48 sm:w-60' : 'w-48 sm:w-56',
        matched
          ? 'border-brand-navy bg-brand-navy/5 ring-2 ring-brand-navy/30'
          : isRoot
            ? 'border-brand-navy/40'
            : 'border-border-default',
      ].join(' ')}
    >
      <Avatar
        name={node.fullName}
        variant="colorful"
        size={isRoot ? 'lg' : 'md'}
      />
      <span className="mt-2 w-full truncate text-sm font-semibold text-text-primary">
        {node.fullName}
      </span>
      <span className="w-full truncate font-mono text-[11px] text-text-muted">
        {node.employeeCode}
      </span>
      <span className="mt-1.5 w-full truncate text-xs font-medium text-text-secondary">
        {node.designationName ?? 'No designation'}
      </span>
      <span className="w-full truncate text-xs text-text-muted">
        {node.departmentName ?? 'No department'}
      </span>
      <span className="mt-2 flex flex-wrap items-center justify-center gap-1.5">
        <Badge tone={status.tone} className="px-2 py-0.5 text-[10px]">
          {status.label}
        </Badge>
        {reports > 0 && (
          <span className="inline-flex items-center gap-1 rounded-full border border-border-default bg-surface-bg px-2 py-0.5 text-[10px] font-medium text-text-secondary">
            <Users className="h-3 w-3" aria-hidden="true" />
            {reports} {reports === 1 ? 'report' : 'reports'}
          </span>
        )}
      </span>
      {matched && <span className="sr-only">Search match</span>}
    </button>
  )
}

export function OrgChartBranch({
  node,
  collapsed,
  forceExpanded,
  matchedIds,
  onToggle,
  onSelect,
  depth = 0,
  hasLineLeft = false,
  hasLineRight = false,
}: OrgChartBranchProps) {
  const hasChildren = node.children.length > 0
  const isCollapsed = forceExpanded ? false : (collapsed[node.employeeId] ?? false)
  const showChildren = hasChildren && !isCollapsed
  const lastIndex = node.children.length - 1

  return (
    <li
      data-employee-id={node.employeeId}
      className={
        depth > 0
          ? 'relative flex flex-col items-center px-2 pt-12 sm:px-3'
          : 'flex flex-col items-center'
      }
    >
      {depth > 0 && (
        <>
          {hasLineLeft && (
            <span
              aria-hidden="true"
              className={`absolute left-0 right-1/2 top-6 h-px ${LINE_CLASS}`}
            />
          )}
          {hasLineRight && (
            <span
              aria-hidden="true"
              className={`absolute left-1/2 right-0 top-6 h-px ${LINE_CLASS}`}
            />
          )}
          <span
            aria-hidden="true"
            className={`absolute left-1/2 top-6 h-6 w-px -translate-x-1/2 ${LINE_CLASS}`}
          />
        </>
      )}

      <div className="relative flex flex-col items-center">
        <OrgChartNodeCard
          node={node}
          matched={matchedIds.has(node.employeeId)}
          isRoot={depth === 0}
          onSelect={onSelect}
        />
        {hasChildren && (
          <>
            {isCollapsed && (
              <span
                aria-hidden="true"
                className={`absolute left-1/2 top-full h-4 w-px -translate-x-1/2 ${LINE_CLASS}`}
              />
            )}
            <button
              type="button"
              onClick={() => onToggle(node.employeeId)}
              aria-expanded={!isCollapsed}
              aria-label={
                isCollapsed
                  ? `Expand reports of ${node.fullName}`
                  : `Collapse reports of ${node.fullName}`
              }
              title={
                isCollapsed
                  ? `Expand reports of ${node.fullName}`
                  : `Collapse reports of ${node.fullName}`
              }
              className="absolute left-1/2 top-full z-10 mt-3 inline-flex h-6 w-6 -translate-x-1/2 -translate-y-1/2 items-center justify-center rounded-full border border-border-default bg-surface-white text-text-secondary shadow-sm transition-colors hover:border-brand-navy hover:text-brand-navy focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-navy focus-visible:ring-offset-1"
            >
              {isCollapsed ? (
                <ChevronRight className="h-3.5 w-3.5" aria-hidden="true" />
              ) : (
                <ChevronDown className="h-3.5 w-3.5" aria-hidden="true" />
              )}
            </button>
          </>
        )}
      </div>

      {showChildren && (
        <ul className="relative flex items-start justify-center">
          <span
            aria-hidden="true"
            className={`absolute left-1/2 top-0 h-6 w-px -translate-x-1/2 ${LINE_CLASS}`}
          />
          {node.children.map((child, index) => (
            <OrgChartBranch
              key={child.employeeId}
              node={child}
              collapsed={collapsed}
              forceExpanded={forceExpanded}
              matchedIds={matchedIds}
              onToggle={onToggle}
              onSelect={onSelect}
              depth={depth + 1}
              hasLineLeft={index > 0}
              hasLineRight={index < lastIndex}
            />
          ))}
        </ul>
      )}
    </li>
  )
}
