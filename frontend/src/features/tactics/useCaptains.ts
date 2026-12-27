import { useApi } from '@/lib/api'
import type { Candidate, SetPiecePlan } from '@/types/api'

/** Who leads this line-up, first choice first: the named captains in it, or the best leaders when nobody is named, as in a match. */
export function useCaptains(careerId: number, xi: (number | null)[]) {
  const path = `/careers/${careerId}/set-pieces`, named = useApi<SetPiecePlan>(path).data?.captains, able = useApi<Candidate[]>(`${path}/candidates`).data
  if (!named) return { ids: [], chosen: false }
  if (named.length) return { ids: named.filter(id => xi.includes(id)), chosen: true }
  return { ids: (able ?? []).filter(x => xi.includes(x.id)).sort((a, b) => b.captain - a.captain || a.id - b.id).map(x => x.id), chosen: false }
}
