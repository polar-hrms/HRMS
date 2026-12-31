import type { BadgeTone } from '../../components/ui/Badge'
import type { OrgChartNode } from '../../types/org'

export interface StatusPresentation {
  label: string
  tone: BadgeTone
}

export function statusPresentation(status: string): StatusPresentation {
  switch (status) {
    case 'ACTIVE':
      return { label: 'Active', tone: 'success' }
    case 'ON_NOTICE':
      return { label: 'On notice', tone: 'warning' }
    case 'INACTIVE':
      return { label: 'Inactive', tone: 'neutral' }
    case 'TERMINATED':
      return { label: 'Terminated', tone: 'error' }
    default:
      return { label: status.replaceAll('_', ' '), tone: 'neutral' }
  }
}

export function countNodes(nodes: OrgChartNode[]): number {
  return nodes.reduce((total, node) => total + 1 + countNodes(node.children), 0)
}

export function collapsibleParentIds(
  nodes: OrgChartNode[],
  acc: Record<string, boolean> = {},
): Record<string, boolean> {
  for (const node of nodes) {
    if (node.children.length > 0) {
      acc[node.employeeId] = true
      collapsibleParentIds(node.children, acc)
    }
  }
  return acc
}

export function matchesQuery(node: OrgChartNode, query: string): boolean {
  const needle = query.trim().toLowerCase()
  if (!needle) {
    return false
  }
  return (
    node.fullName.toLowerCase().includes(needle) ||
    node.employeeCode.toLowerCase().includes(needle)
  )
}

/**
 * Keeps every node that matches the name/code query plus its ancestors, so the
 * reporting line to a match stays visible. A matched node keeps its full
 * subtree.
 */
export function filterTree(nodes: OrgChartNode[], query: string): OrgChartNode[] {
  const needle = query.trim().toLowerCase()
  if (!needle) {
    return nodes
  }
  const walk = (node: OrgChartNode): OrgChartNode | null => {
    if (matchesQuery(node, needle)) {
      return node
    }
    const children = node.children
      .map(walk)
      .filter((child): child is OrgChartNode => child !== null)
    return children.length > 0 ? { ...node, children } : null
  }
  return nodes.map(walk).filter((node): node is OrgChartNode => node !== null)
}

export interface OrgChartIndex {
  byId: Map<string, OrgChartNode>
  parentById: Map<string, OrgChartNode>
  matchIds: Set<string>
}

/** Builds lookup maps from the full chart so drawers and search stay accurate. */
export function indexTree(roots: OrgChartNode[], query = ''): OrgChartIndex {
  const byId = new Map<string, OrgChartNode>()
  const parentById = new Map<string, OrgChartNode>()
  const matchIds = new Set<string>()
  const walk = (node: OrgChartNode, parent: OrgChartNode | null) => {
    byId.set(node.employeeId, node)
    if (parent) {
      parentById.set(node.employeeId, parent)
    }
    if (matchesQuery(node, query)) {
      matchIds.add(node.employeeId)
    }
    for (const child of node.children) {
      walk(child, node)
    }
  }
  for (const root of roots) {
    walk(root, null)
  }
  return { byId, parentById, matchIds }
}
