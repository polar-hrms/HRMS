import { useQuery } from '@tanstack/react-query'
import { api } from '../services/api'
import type { HealthResponse } from '../types/health'

export function useHealth() {
  return useQuery({
    queryKey: ['health'],
    queryFn: async (): Promise<HealthResponse> => {
      const response = await api.get<HealthResponse>('/platform/health')
      return response.data
    },
    refetchInterval: 30000,
  })
}