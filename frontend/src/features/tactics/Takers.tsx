import { useMutation } from '@tanstack/react-query'
import { ArrowDown, ArrowUp, X } from 'lucide-react'
import { toast } from 'sonner'

import { useClub } from '@/components/fixture'
import { Face, levelColor } from '@/components/football'
import { Load } from '@/components/ui-kit'
import { Button } from '@/components/ui/button'
import { selectClass } from '@/features/tactics/SlotEditor'
import { call, queryClient, useApi } from '@/lib/api'
import { cn } from '@/lib/utils'
import type { Candidate, SetPiecePlan, Squad } from '@/types/api'

export type Job = 'captain' | 'penalties' | 'corners' | 'freeKicks'
const Score = ({ v }: { v?: number }) => (v === undefined ? null : <b className="num w-6 text-right text-[16px]" style={{ color: levelColor(v) }}>{v}</b>)

/** Players in order of preference for one job. The first who is on the pitch does it. */
export function Takers({ title, job, ids, squad, candidates, set, disabled, max = 5, places, hint, xi }: { title: string; job: Job; ids: number[]; squad: Squad; candidates: Candidate[]; set: (ids: number[]) => void; disabled?: boolean; max?: number; places?: string[]; hint?: string; xi?: (number | null)[] }) {
  const player = new Map(squad.players.map(p => [p.id, p])), score = new Map(candidates.map(x => [x.id, x[job]])), swap = (i: number) => set(ids.map((x, k) => (k === i - 1 ? ids[i] : k === i ? ids[i - 1] : x)))
  const free = squad.players.filter(p => !ids.includes(p.id) && (job === 'captain' || !p.positions.startsWith('GK'))).sort((a, b) => (score.get(b.id) ?? 0) - (score.get(a.id) ?? 0)), icon = 'size-7'
  // The coaches choose from the line-up, by the same scores.
  const auto = xi && free.filter(p => xi.includes(p.id) && score.has(p.id)).sort((a, b) => score.get(b.id)! - score.get(a.id)! || a.id - b.id)[0]
  return <section aria-label={title}><header className="mb-1 flex items-baseline justify-between gap-3 border-b border-line pb-1"><h3 className="text-[17px] font-semibold">{title}</h3><span className="text-xs text-muted-foreground">{ids.length ? hint ?? 'First one on the pitch' : 'Coaches decide'}</span></header>
    {!ids.length && auto && <p className="flex items-center gap-2 py-0.5 text-sm"><Face id={auto.id} name={auto.name} size={24} /><span className="flex-1 font-medium">{auto.name}</span><span className="text-xs text-muted-foreground">Coaches' choice</span><Score v={score.get(auto.id)} /></p>}
    {ids.length > 0 && auto && !ids.some(id => xi.includes(id)) && <p role="note" className="mb-1 border-l-4 border-warn bg-card px-2 py-1 text-sm">{ids.length === 1 ? `${player.get(ids[0])?.name ?? 'Your choice'} is not in the starting 11.` : 'None of them is in the starting 11.'} <b>{auto.name}</b> does it instead.</p>}
    <ol className="flex flex-col">{ids.map((id, i) => { const name = player.get(id)?.name ?? 'No longer at the club'; return <li key={id} className="flex items-center gap-2 py-0.5 text-sm"><span className={cn('num text-muted-foreground', places ? 'w-20' : 'w-4')}>{places?.[i] ?? i + 1}</span><Face id={id} name={name} size={24} /><span className="min-w-0 flex-1 truncate font-medium">{name}</span><Score v={score.get(id)} />
      <Button variant="ghost" size="icon" className={icon} aria-label={`Move ${name} up`} disabled={disabled || i === 0} onClick={() => swap(i)}><ArrowUp /></Button><Button variant="ghost" size="icon" className={icon} aria-label={`Move ${name} down`} disabled={disabled || i === ids.length - 1} onClick={() => swap(i + 1)}><ArrowDown /></Button><Button variant="ghost" size="icon" className={icon} aria-label={`Remove ${name}`} disabled={disabled} onClick={() => set(ids.filter(x => x !== id))}><X /></Button></li> })}</ol>
    {ids.length < max && <select aria-label={`Add a player: ${title}`} disabled={disabled} className={cn(selectClass, 'mt-1')} value="" onChange={e => set([...ids, Number(e.target.value)])}><option value="" disabled>{places ? `Choose the ${places[ids.length].toLowerCase()}` : 'Add a player, best first'}</option>{free.map(p => <option key={p.id} value={p.id}>{`${p.name}${score.has(p.id) ? `, ${score.get(p.id)}` : ''}`}</option>)}</select>}
  </section>
}

/** Players who have left cannot be saved again, so they are dropped from every list. */
export const present = (ids: number[], squad: Squad) => ids.filter(id => squad.players.some(p => p.id === id))

/** Captain and takers of the whole team, whatever the tactic. Every choice is saved at once. */
export function Responsibilities({ squad, xi }: { squad: Squad; xi?: (number | null)[] }) {
  const c = useClub(), path = `/careers/${c.id}/set-pieces`, plan = useApi<SetPiecePlan>(path), able = useApi<Candidate[]>(`${path}/candidates`)
  const save = useMutation({ mutationFn: (x: Partial<SetPiecePlan>) => call<SetPiecePlan>('PUT', path, x), onError: e => toast.error(e.message), onSuccess: (p, x) => {
    queryClient.setQueryData([path], p)
    if (x.captains) void queryClient.invalidateQueries({ predicate: q => [`/careers/${c.id}/squad`, `/careers/${c.id}/dressing-room`].includes(String(q.queryKey[0])) })
  } })
  return <Load q={plan}>{p => { const common = { squad, xi, candidates: able.data ?? [], disabled: save.isPending }, put = (k: 'captains' | 'penaltyTakers' | 'takers' | 'freeKickTakers') => ({ ids: present(p[k], squad), set: (ids: number[]) => save.mutate({ [k]: ids }) }); return <div className="flex flex-col gap-5">
    <div><Takers title="Captain" job="captain" max={3} places={['Captain', 'Vice-captain', 'Third choice']} hint="Rated by leadership" {...common} {...put('captains')} />
      <p className="mt-1.5 text-xs text-muted-foreground">The captain has more say in the dressing room, and a good leader steadies the penalty taker. A player who loses the armband will not be happy about it.</p></div>
    <Takers title="Penalties" job="penalties" {...common} {...put('penaltyTakers')} /><Takers title="Free kicks" job="freeKicks" {...common} {...put('freeKickTakers')} /><Takers title="Corners" job="corners" {...common} {...put('takers')} />
    <p className="text-xs text-muted-foreground">These choices hold for every tactic and are saved at once.</p></div> }}</Load>
}
