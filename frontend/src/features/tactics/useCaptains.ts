import { useApi } from '@/lib/api'
import type { Candidate, SetPiecePlan } from '@/types/api'

/** Who leads this line-up, first choice first: the named captains in it, then its best leaders, as in a match. `vice` may also be a named player who is not in it. `chosen` says whether the user named the one who leads. */
export function useCaptains(careerId: number, xi: (number | null)[]) {
  const path = `/careers/${careerId}/set-pieces`, named = useApi<SetPiecePlan>(path).data?.captains, able = useApi<Candidate[]>(`${path}/candidates`).data
  if (!named) return { ids: [], vice: undefined, chosen: false }
  const best = (able ?? []).filter(x => xi.includes(x.id)).sort((a, b) => b.captain - a.captain || a.id - b.id).map(x => x.id)
  const ids = [...new Set([...named.filter(id => xi.includes(id)), ...best])]
  return { ids, vice: named.slice(1).find(id => id !== ids[0]) ?? ids[1], chosen: named.includes(ids[0]) }
}
