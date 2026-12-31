import { useQuery } from '@tanstack/react-query'
import { api } from '../../services/api'

export interface CodeSetLabel {
  code: string
  label: string
}

export interface CodeSetResponse {
  codeSet: string
  codes: CodeSetLabel[]
}

export async function fetchCodeSet(codeSet: string): Promise<CodeSetResponse> {
  const response = await api.get<CodeSetResponse>(`/reference/code-sets/${codeSet}`)
  return response.data
}

/**
 * Returns a label lookup backed by `sys_codes`. The caller supplies its existing
 * static map entry as the fallback while the request is loading or unavailable.
 */
export function useCodeSetLabel(codeSet: string) {
  const query = useQuery({
    queryKey: ['code-set', codeSet],
    queryFn: () => fetchCodeSet(codeSet),
    staleTime: 10 * 60_000,
    retry: 1,
  })
  const labels = new Map((query.data?.codes ?? []).map((entry) => [entry.code, entry.label]))
  return (code: string, fallback: string) => labels.get(code) ?? fallback
}
