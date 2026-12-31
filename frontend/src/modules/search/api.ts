import { api } from '../../services/api'

export interface GlobalSearchItem {
  type: string
  id: string
  title: string
  subtitle: string
  deepLink: string
}

export interface GlobalSearchResponse {
  results: GlobalSearchItem[]
}

export async function fetchGlobalSearch(query: string): Promise<GlobalSearchResponse> {
  const response = await api.get<GlobalSearchResponse>('/search', {
    params: { q: query },
  })
  return response.data
}
