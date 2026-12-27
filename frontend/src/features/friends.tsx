import { useMutation, useQuery } from '@tanstack/react-query'
import { Check, Hourglass } from 'lucide-react'
import { useEffect, useRef } from 'react'
import { toast } from 'sonner'

import { call, get, queryClient, worldChanged } from '@/lib/api'
import { cn } from '@/lib/utils'
import type { Career, Friend, FriendsTable } from '@/types/api'

/** What everybody is doing. Asks again every few seconds, because friends act on their own computers. */
export function useFriends(c: Career) {
  const path = `/careers/${c.id}/friends`
  const q = useQuery({ queryKey: [path], queryFn: () => get<FriendsTable>(path), refetchInterval: c.places > 1 && 3000, staleTime: 0 })
  // Time moved, or a match ended, because of someone else: read the world again.
  const mark = q.data && JSON.stringify([q.data.today, q.data.places, q.data.friends.map(f => [f.clubId, f.matchToday])]), last = useRef<string | undefined>(undefined)
  useEffect(() => { if (mark && last.current && mark !== last.current) void worldChanged(); last.current = mark }, [mark])
  return q
}

export const doing = (f: Friend) => f.away ? 'Assistant in charge' : f.wants === 'SEASON_END' ? 'Wants to simulate the season' : f.matchToday ? 'Has a match to play' : f.wants === 'NEW_SEASON' ? 'Ready for the new season' : f.ready ? 'Ready' : 'Preparing'

export function useAway(c: Career) {
  return useMutation({ mutationFn: (v: { clubId: number; away: boolean }) => call<FriendsTable>('PUT', `/careers/${c.id}/friends/away`, v), onSuccess: t => queryClient.setQueryData([`/careers/${c.id}/friends`], t), onError: e => toast.error(e.message) })
}

/** Makes room for a friend, or gives up a place nobody has taken. */
export function usePlaces(c: Career) {
  return useMutation({ mutationFn: (places: number) => call<FriendsTable>('PUT', `/careers/${c.id}/friends/places`, { places }), onSuccess: t => { queryClient.setQueryData([`/careers/${c.id}/friends`], t); return worldChanged() }, onError: e => toast.error(e.message) })
}

/** One line under the header: who the world is waiting for. */
export function FriendsBar({ c }: { c: Career }) {
  const q = useFriends(c), t = q.data
  if (c.places < 2 || !t) return null
  const missing = t.places - t.friends.length
  return (
    <ul aria-label="Friends" className="flex flex-wrap gap-x-5 gap-y-1 border-b border-line bg-raise px-4 py-1.5 text-sm">
      {t.friends.map(f => <li key={f.clubId} className="flex items-center gap-1.5">{f.ready || f.away ? <Check className="size-3.5 text-good" /> : <Hourglass className="size-3.5 text-muted-foreground" />}<span className={cn(f.you && 'font-semibold')}>{f.you ? 'You' : f.manager}</span><span className="text-muted-foreground">{doing(f)}</span></li>)}
      {missing > 0 && <li className="text-muted-foreground">Waiting for {missing} more to join with code <span className="num font-semibold tracking-wider text-foreground">{t.code}</span></li>}
    </ul>
  )
}
