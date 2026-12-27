import { useState } from 'react'
import { Link } from 'react-router'

import { Armband, Face, levelColor, Pos, useBase } from '@/components/football'
import { date, money, pct } from '@/lib/format'
import { cn } from '@/lib/utils'
import type { SquadPlayer } from '@/types/api'

const ORDER = ['GK', 'RB', 'RWB', 'CB', 'LB', 'LWB', 'DM', 'CM', 'RM', 'LM', 'AM', 'RW', 'LW', 'ST'], place = (p: SquadPlayer) => ORDER.indexOf(p.positions.split(',')[0])
const SORTS: Record<string, (a: SquadPlayer, b: SquadPlayer) => number> = {
  Position: (a, b) => place(a) - place(b) || b.ability - a.ability, Ability: (a, b) => b.ability - a.ability, Potential: (a, b) => b.potential - a.potential, Age: (a, b) => a.age - b.age, Condition: (a, b) => a.condition - b.condition,
  Rating: (a, b) => Number(b.rating ?? 0) - Number(a.rating ?? 0), Goals: (a, b) => b.goals - a.goals, Value: (a, b) => b.value - a.value, Wage: (a, b) => b.wage - a.wage, Contract: (a, b) => a.contractUntil.localeCompare(b.contractUntil),
}
const FACT: Record<string, (p: SquadPlayer) => string> = { Potential: p => `Potential ${Math.round(p.potential)}`, Goals: p => `${p.goals} goals, ${p.assists} assists`, Value: p => money(p.value), Rating: p => (p.rating === null ? 'Not played' : `Rating ${Number(p.rating).toFixed(1)}`), Wage: p => `${money(p.wage)} a week`, Contract: p => `Until ${date(p.contractUntil)}` }

/** What keeps a player from playing or needs the manager's attention, the most pressing first. */
const state = (p: SquadPlayer) => p.injury ? ['text-bad', `Injured until ${date(p.injuredUntil!)}`] : p.suspendedMatches ? ['text-bad', 'Suspended'] : !p.registered ? ['text-warn', 'Not registered'] : p.parentId ? ['text-muted-foreground', 'On loan'] : p.listed !== 'NO' ? ['text-warn', 'Listed'] : null

/** The squad for thumbs: one card for each player, and the fact it is sorted by on the card. */
export function SquadCards({ players, bands }: { players: SquadPlayer[]; bands?: (number | undefined)[] }) {
  const base = useBase(), [sort, setSort] = useState('Position')
  return <>
    <label className="mb-1.5 flex items-center justify-end land:h-9 land:[&>select]:min-h-0! land:[&>select]:h-9 land:[&>select]:py-0 land:[&>select]:text-sm! gap-2 text-sm text-muted-foreground">Sort by<select value={sort} onChange={e => setSort(e.target.value)} className="rounded-lg bg-secondary px-3 text-foreground outline-none focus-visible:ring-2 focus-visible:ring-ring">{Object.keys(SORTS).map(s => <option key={s}>{s}</option>)}</select></label>
    <ul className="grid gap-1.5 land:grid-cols-3">{[...players].sort(SORTS[sort]).map(p => { const s = state(p); return <li key={p.id}><Link to={`${base}/player/${p.id}`} className="flex items-center gap-2 rounded-lg bg-card px-1.5 py-1 outline-none active:bg-accent focus-visible:ring-2 focus-visible:ring-ring">
      <Face id={p.id} name={p.name} size={36} className="rounded-md" />
      <span className="min-w-0 flex-1"><span className="flex items-center gap-1.5"><b className="truncate text-sm font-semibold">{p.name}</b>{p.id === bands?.[0] ? <Armband /> : p.id === bands?.[1] && <Armband vice />}</span>
        <span className="mt-0.5 flex items-center gap-1.5 text-xs text-muted-foreground"><Pos value={p.positions.split(',')[0]} />{s ? <span className={`truncate ${s[0]}`}>{s[1]}</span> : <span className="truncate">{FACT[sort]?.(p) ?? `${p.age} years`}</span>}</span></span>
      <span className={cn('text-xs tabular-nums', p.condition > 0.85 ? 'text-good' : p.condition > 0.7 ? 'text-warn' : 'text-bad')} title="Condition">{pct(p.condition)}</span>
      <b className="num w-7 text-right text-[22px] leading-none" style={{ color: levelColor(p.ability) }}>{Math.round(p.ability)}</b></Link></li> })}</ul>
  </>
}
