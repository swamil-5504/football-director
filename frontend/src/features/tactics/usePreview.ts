import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { useEffect, useState } from 'react'

import { post } from '@/lib/api'
import type { Preview, Tactic } from '@/types/api'

/** Shapes, positions and player suitability for a tactic, as the backend's tactical engine sees them. */
export function usePreview(careerId: number, tactic: Tactic | null) {
  const key = tactic ? JSON.stringify(tactic) : '', [settled, setSettled] = useState(key)
  useEffect(() => { const t = setTimeout(() => setSettled(key), 180); return () => clearTimeout(t) }, [key])
  return useQuery({ queryKey: ['preview', careerId, settled], enabled: settled !== '', placeholderData: keepPreviousData, queryFn: () => post<Preview>(`/careers/${careerId}/tactics/preview`, JSON.parse(settled)) })
}
