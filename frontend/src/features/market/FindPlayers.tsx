import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { Search, X } from 'lucide-react'
import { useEffect, useMemo, useState } from 'react'
import { useSearchParams } from 'react-router'

import { DataTable, type Col } from '@/components/data-table'
import { useClub } from '@/components/fixture'
import { ClubLink, Face, PlayerLink, Pos, Range } from '@/components/football'
import { Empty, Load, Panel, Segmented } from '@/components/ui-kit'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Target } from '@/features/market/forms'
import { UNIT } from '@/features/market/units'
import { selectClass } from '@/features/tactics/SlotEditor'
import { get, useMeta } from '@/lib/api'
import { date, money } from '@/lib/format'
import { cn } from '@/lib/utils'
import type { Market, MarketPerson } from '@/types/api'

const cols: Col<MarketPerson>[] = [
  { id: 'name', head: 'Player', value: p => p.name, ascending: true, cell: p => <span className="flex items-center gap-2.5"><Face id={p.id} name={p.name} size={27} /><span className="leading-tight"><PlayerLink id={p.id} className="font-semibold">{p.name}</PlayerLink><span className="block text-xs text-muted-foreground">{p.nationality}</span></span></span> },
  { id: 'club', head: 'Club', value: p => p.club, ascending: true, cell: p => p.clubId ? <ClubLink id={p.clubId}>{p.club}</ClubLink> : <span className="text-good">Free agent</span> },
  { id: 'pos', head: 'Pos', title: 'Position', value: p => p.positions, ascending: true, cell: p => <span className="flex gap-1">{p.positions.split(',').slice(0, 3).map(x => <Pos key={x} value={x} />)}</span> },
  { id: 'age', head: 'Age', value: p => p.age, align: 'right', ascending: true },
  { id: 'ability', head: 'Ability', title: 'As your scouts see it', value: p => p.ability, cell: p => <Range low={p.abilityRange.low} high={p.abilityRange.high} /> },
  { id: 'potential', head: 'Potential', title: 'What your scouts think is possible', value: p => p.potential, cell: p => <Range low={p.potentialRange.low} high={p.potentialRange.high} /> },
  { id: 'value', head: 'Value', title: 'Market value (estimated)', value: p => p.value, align: 'right', cell: p => money(p.value) },
  { id: 'wage', head: 'Wage', title: 'Weekly wage (estimated)', value: p => p.wage, align: 'right', cell: p => money(p.wage) },
  { id: 'contract', head: 'Contract', value: p => Number(p.contractUntil.replace(/-/g, '')), align: 'right', ascending: true, cell: p => date(p.contractUntil) },
  { id: 'listed', head: 'Available', value: p => p.listed, cell: p => p.listed === 'SALE' ? <span className="text-good">For sale</span> : p.listed === 'LOAN' ? <span className="text-good">For loan</span> : <span className="text-muted-foreground">On request</span> },
]

/** The filters as the user typed them: value in millions, wage in thousands, contract in months from today. */
type Filters = Partial<Record<(typeof KEYS)[number], string>>
const KEYS = ['text', 'position', 'minAge', 'maxAge', 'minAbility', 'minPotential', 'maxValue', 'maxWage', 'contract', 'available', 'order'] as const
const AVAILABLE = [{ value: '', label: 'Anyone' }, { value: 'SALE', label: 'For sale' }, { value: 'LOAN', label: 'For loan' }, { value: 'FREE', label: 'Free agents' }]
/** Label, and the column of the table that shows the same order. */
const ORDERS: Record<string, [string, string, boolean]> = {
  ABILITY: ['Best first', 'ability', true], POTENTIAL: ['Highest potential', 'potential', true], CHEAPEST: ['Lowest value', 'value', false], DEAREST: ['Highest value', 'value', true],
  YOUNGEST: ['Youngest', 'age', false], WAGE: ['Lowest wage', 'wage', false], CONTRACT: ['Contract ends soonest', 'contract', false],
}
const MONTHS: Record<string, string> = { 6: 'Within 6 months', 12: 'Within a year', 24: 'Within 2 years' }
const addMonths = (iso: string, n: number) => { const d = new Date(iso + 'T00:00:00Z'); d.setUTCMonth(d.getUTCMonth() + n); return d.toISOString().slice(0, 10) }

function toQuery(f: Filters, today: string) {
  const q = new URLSearchParams(), put = (k: string, v?: string) => { if (v) q.set(k, v) }, scaled = (v: string | undefined, by: number) => v && String(Math.round(Number(v) * by))
  put('text', f.text?.trim()); put('position', f.position)
  for (const k of ['minAge', 'maxAge', 'minAbility', 'minPotential'] as const) put(k, scaled(f[k], 1))
  put('maxValue', scaled(f.maxValue, 1e6)); put('maxWage', scaled(f.maxWage, 1e3)); put('contractBefore', f.contract && addMonths(today, Number(f.contract)))
  if (f.available === 'FREE') q.set('free', 'true'); else put('on', f.available)
  put('order', f.order)
  return q.toString()
}

/** Any player in the world. The search runs while the user types, and the filters live in the address so that Back brings them back. */
export function FindPlayers({ m }: { m: Market }) {
  const c = useClub(), lines = useMeta().data?.positionLines, [params, setParams] = useSearchParams(), [target, setTarget] = useState<number | null>(null)
  const [f, setF] = useState<Filters>(() => Object.fromEntries(KEYS.flatMap(k => { const v = params.get(k); return v ? [[k, v]] : [] })))
  const change = (next: Filters) => { setF(next); setParams(p => { for (const k of KEYS) if (next[k]) p.set(k, next[k]); else p.delete(k); return p }, { replace: true }) }
  const set = (x: Filters) => change({ ...f, ...x })
  const query = toQuery(f, c.today), [asked, setAsked] = useState(query)
  useEffect(() => { const t = setTimeout(() => setAsked(query), 300); return () => clearTimeout(t) }, [query])
  const path = `/careers/${c.id}/market/players${asked ? `?${asked}` : ''}`, q = useQuery({ queryKey: [path], queryFn: () => get<MarketPerson[]>(path), placeholderData: keepPreviousData })
  const table = useMemo<Col<MarketPerson>[]>(() => [...cols, { id: 'go', head: '', value: () => null, align: 'right', cell: p => <Button size="sm" variant="secondary" aria-label={`Approach ${p.name}`} onClick={() => setTarget(p.id)}>Approach</Button> }], [])

  const units = useMemo(() => { const u: Record<string, string[]> = {}; for (const [p, l] of Object.entries(lines ?? {})) (u[UNIT[l] ?? 'Attackers'] ??= []).push(p); return ['Goalkeepers', 'Defenders', 'Midfielders', 'Attackers'].flatMap(k => u[k] ? [[k, u[k]] as const] : []) }, [lines])
  const on = new Set(f.position?.split(',')), pick = (s: Iterable<string>) => set({ position: [...s].join(',') })
  const toggle = (ps: readonly string[]) => { const n = new Set(on), all = ps.every(p => n.has(p)); for (const p of ps) if (all) n.delete(p); else n.add(p); pick(n) }
  const room = Math.max(0, m.wageBudget - m.wages)
  const ideas: [string, Filters][] = [
    ['Young talents', { maxAge: '21', order: 'POTENTIAL' }], ['Bargains', { minAbility: '70', maxValue: '10', order: 'CHEAPEST' }],
    ['Within budget', { maxValue: String(Math.floor(m.transferBudget / 1e5) / 10), maxWage: String(Math.floor(room / 1e3)) }], ['Contract running out', { contract: '12' }], ['Experienced', { minAge: '30' }],
  ]
  const chips: [string, Filters][] = [
    ...(f.text?.trim() ? [[`“${f.text.trim()}”`, { text: '' }] as [string, Filters]] : []), ...(f.position ? [[f.position.replace(/,/g, ', '), { position: '' }] as [string, Filters]] : []),
    ...([['minAge', 'Age from ', ''], ['maxAge', 'Age to ', ''], ['minAbility', 'Ability from ', ''], ['minPotential', 'Potential from ', ''], ['maxValue', 'Value to €', 'm'], ['maxWage', 'Wage to €', 'k']] as const).flatMap(([k, a, b]) => f[k] ? [[a + f[k] + b, { [k]: '' }] as [string, Filters]] : []),
    ...(f.contract ? [[`Contract ends ${MONTHS[f.contract]?.toLowerCase() ?? ''}`, { contract: '' }] as [string, Filters]] : []), ...(f.available ? [[AVAILABLE.find(a => a.value === f.available)?.label ?? '', { available: '' }] as [string, Filters]] : []),
  ]
  const number = (k: keyof Filters, label: string, hint: string) => <Input type="number" min={0} step="any" aria-label={label} placeholder={hint} className="h-8 w-[74px]" value={f[k] ?? ''} onChange={e => set({ [k]: e.target.value })} />
  const group = 'flex flex-col gap-1 text-xs text-muted-foreground', order = ORDERS[new URLSearchParams(asked).get('order') ?? 'ABILITY'] ?? ORDERS.ABILITY, waiting = q.isPlaceholderData || asked !== query
  return <Panel flush>
    <form role="search" className="flex flex-col gap-3 border-b border-line px-3 py-3" onSubmit={e => { e.preventDefault(); setAsked(query) }}>
      <div className="flex flex-wrap items-center gap-3">
        <label className="relative min-w-60 max-w-md flex-1"><span className="sr-only">Search players</span><Search className="absolute left-2.5 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" /><Input value={f.text ?? ''} onChange={e => set({ text: e.target.value })} placeholder="Name, club or nationality" className="h-9 pl-9" /></label>
        <Segmented label="Available" value={f.available ?? ''} onChange={available => set({ available })} options={AVAILABLE} />
        <label className="ml-auto flex items-center gap-2 text-xs text-muted-foreground">Sort<select className={cn(selectClass, 'w-44 text-foreground')} value={f.order ?? 'ABILITY'} onChange={e => set({ order: e.target.value === 'ABILITY' ? '' : e.target.value })}>{Object.entries(ORDERS).map(([k, [l]]) => <option key={k} value={k}>{l}</option>)}</select></label>
      </div>
      <div role="group" aria-label="Positions" className="flex flex-wrap gap-x-5 gap-y-2">{units.map(([u, ps]) => <div key={u} className={group}><button type="button" title={`All ${u.toLowerCase()}`} aria-pressed={ps.every(p => on.has(p))} className="self-start hover:text-foreground hover:underline" onClick={() => toggle(ps)}>{u}</button>
        <span className="flex flex-wrap gap-1">{ps.map(p => <button key={p} type="button" aria-label={p} aria-pressed={on.has(p)} onClick={() => toggle([p])} className={cn('border border-input p-[3px] outline-none hover:border-muted-foreground focus-visible:ring-2 focus-visible:ring-ring', on.has(p) ? 'border-primary bg-primary/20 text-foreground' : 'opacity-75')}><Pos value={p} /></button>)}</span></div>)}</div>
      <div className="flex flex-wrap gap-x-5 gap-y-2">
        <div className={group}>Age<span className="flex gap-1">{number('minAge', 'Age from', 'From')}{number('maxAge', 'Age to', 'To')}</span></div>
        <div className={group}>Ability{number('minAbility', 'Ability from', 'From')}</div><div className={group}>Potential{number('minPotential', 'Potential from', 'From')}</div>
        <div className={group}>Value, €m{number('maxValue', 'Value up to, in millions', 'Up to')}</div><div className={group}>Weekly wage, €k{number('maxWage', 'Weekly wage up to, in thousands', 'Up to')}</div>
        <label className={group}>Contract ends<select className={cn(selectClass, 'w-36 text-foreground')} value={f.contract ?? ''} onChange={e => set({ contract: e.target.value })}><option value="">Any time</option>{Object.entries(MONTHS).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select></label>
        <div className={group}>Quick searches<span className="flex flex-wrap gap-1">{ideas.map(([l, x]) => <button key={l} type="button" onClick={() => change({ ...x, position: f.position })} className="h-8 border border-input px-2.5 text-[13px] text-foreground outline-none hover:border-primary focus-visible:ring-2 focus-visible:ring-ring">{l}</button>)}</span></div>
      </div>
    </form>
    <div className="flex min-h-10 flex-wrap items-center gap-1.5 border-b border-line px-3 py-1.5 text-xs">
      <span role="status" className="mr-2 text-muted-foreground">{waiting ? 'Searching' : !q.data ? '' : q.data.length >= 100 ? `First 100 shown: ${order[0].toLowerCase()}. Narrow the search to see others.` : `${q.data.length} ${q.data.length === 1 ? 'player' : 'players'}`}</span>
      {chips.map(([l, x]) => <button key={l} type="button" aria-label={`Remove filter: ${l}`} onClick={() => set(x)} className="flex min-h-6 items-center gap-1 bg-secondary px-2 hover:bg-accent">{l}<X className="size-3" /></button>)}
      {chips.length > 0 && <Button type="button" size="sm" variant="ghost" onClick={() => change({ order: f.order })}>Clear all</Button>}
    </div>
    {!m.windowOpen && <p className="border-b border-line px-3 py-2 text-sm text-warn">The window is closed. Free agents may still be possible; the staff will say so when you approach a player.</p>}
    <Load q={q}>{l => l.length ? <div className={cn('transition-opacity', waiting && 'opacity-60')}><DataTable key={q.isPlaceholderData ? 'old' : asked} rows={l} cols={table} rowKey={p => p.id} sort={{ id: order[1], desc: order[2] }} caption="Players of other clubs" /></div> : <Empty>Nobody fits. Remove a filter to see more players.</Empty>}</Load>
    {target && <Target player={target} close={() => setTarget(null)} />}
  </Panel>
}
