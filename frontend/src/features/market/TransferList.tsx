import { useMutation } from '@tanstack/react-query'
import { Search } from 'lucide-react'
import { useMemo, useState, type ReactNode } from 'react'
import { toast } from 'sonner'

import { useClub } from '@/components/fixture'
import { ClubLink, Crest, Face, levelColor, PlayerLink, Pos } from '@/components/football'
import { Empty, Load, Panel, Segmented } from '@/components/ui-kit'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Target } from '@/features/market/forms'
import { selectClass } from '@/features/tactics/SlotEditor'
import { call, useApi, useMeta, worldChanged } from '@/lib/api'
import { between, money } from '@/lib/format'
import { cn } from '@/lib/utils'
import type { ClubChoice, Market, MarketPerson, Squad } from '@/types/api'

const PAGE = 24
const UNIT: Record<string, string> = { GK: 'Goalkeepers', CENTRE_DEF: 'Defenders', WIDE_DEF: 'Defenders', MIDFIELD: 'Midfielders', ATTACK_MID: 'Attackers', WIDE_ATT: 'Attackers', STRIKER: 'Attackers' }
const UNITS = ['All', 'Goalkeepers', 'Defenders', 'Midfielders', 'Attackers']
const SORTS: Record<string, [string, (a: MarketPerson, b: MarketPerson) => number]> = {
  ability: ['Best first', (a, b) => b.ability - a.ability],
  potential: ['Highest potential', (a, b) => b.potential - a.potential],
  cheap: ['Lowest value', (a, b) => a.value - b.value],
  dear: ['Highest value', (a, b) => b.value - a.value],
  young: ['Youngest', (a, b) => a.age - b.age || b.ability - a.ability],
  contract: ['Contract ends soonest', (a, b) => a.contractUntil.localeCompare(b.contractUntil)],
}
const plain = (s: string) => s.toLowerCase().normalize('NFD').replace(/\p{M}/gu, '')
/** Colours of the card by level: elite, gold, silver and bronze. */
const tier = (v: number) => (v >= 82 ? '#5ff0bd' : v >= 74 ? '#e2bd5a' : v >= 64 ? '#b4c0d3' : '#b98258')

function Card({ p, club, action }: { p: MarketPerson; club?: ClubChoice; action: ReactNode }) {
  const c = tier(Math.round(p.ability)), loan = p.listed === 'LOAN'
  return <li className="flex flex-col border border-line bg-card transition-colors hover:border-[var(--tier)]" style={{ ['--tier' as string]: c, borderTop: `3px solid ${c}` }}>
    <div className="relative flex h-[122px] items-end justify-between overflow-hidden px-3 pt-2" style={{ background: `linear-gradient(160deg, color-mix(in srgb, ${c} 24%, transparent), transparent 70%)` }}>
      <div className="flex h-full flex-col items-start gap-1"><span title="Ability (estimated)" className={cn('num font-bold leading-none', between(p.abilityRange).length > 3 ? 'text-[28px]' : 'text-[40px]')} style={{ color: c }}><span className="sr-only">Ability </span>{between(p.abilityRange)}</span><Pos value={p.positions.split(',')[0]} />{club && <Crest id={club.id} code={club.code} primary={club.primaryColor} secondary={club.secondaryColor} size={28} className="mt-0.5" />}</div>
      <Face id={p.id} name={p.name} size={94} className="rounded-none bg-transparent" />
      <span className={cn('absolute right-0 top-0 px-2 py-0.5 text-xs font-semibold', loan ? 'bg-home text-white' : 'bg-primary text-primary-foreground')}>{loan ? 'For loan' : 'For sale'}</span>
    </div>
    <div className="border-y border-line bg-raise px-3 py-1.5"><PlayerLink id={p.id} className="num block truncate text-xl font-bold leading-tight">{p.name}</PlayerLink><p className="truncate text-xs text-muted-foreground">{p.clubId ? <ClubLink id={p.clubId}>{p.club}</ClubLink> : p.club}, {p.nationality}</p></div>
    <dl className="grid grid-cols-4 px-1 py-2 text-center [&_dd]:text-[17px] [&_dd]:font-semibold [&_dt]:text-[11px] [&_dt]:text-muted-foreground">
      <div><dt>Age</dt><dd className="num">{p.age}</dd></div><div><dt title="Potential (estimated)">Potential</dt><dd className="num" style={{ color: levelColor(p.potential) }}>{between(p.potentialRange)}</dd></div>
      <div><dt title="Weekly wage (estimated)">Wage</dt><dd className="num">{money(p.wage)}</dd></div><div><dt>Contract</dt><dd className="num">{p.contractUntil.slice(0, 4)}</dd></div></dl>
    <div className="mt-auto flex items-center justify-between gap-2 border-t border-line px-3 py-2"><span title="Market value (estimated)"><span className="block text-[11px] leading-tight text-muted-foreground">Value</span><span className="num text-xl font-bold leading-tight">{money(p.value)}</span></span>{action}</div>
  </li>
}

/** Every player a club has put up for sale or loan, and our own. */
export function TransferList({ m }: { m: Market }) {
  const c = useClub(), lines = useMeta().data?.positionLines, clubs = useApi<ClubChoice[]>('/clubs').data
  const others = useApi<MarketPerson[]>(`/careers/${c.id}/market/players?listed=true`), squad = useApi<Squad>(`/careers/${c.id}/squad`)
  const [show, setShow] = useState('ALL'), [unit, setUnit] = useState('All'), [sort, setSort] = useState('ability'), [name, setName] = useState(''), [afford, setAfford] = useState(false), [limit, setLimit] = useState(PAGE), [target, setTarget] = useState<number | null>(null)
  const byId = useMemo(() => new Map(clubs?.map(k => [k.id, k])), [clubs])
  const unlist = useMutation({ mutationFn: (id: number) => call('PUT', `/careers/${c.id}/market/listings/${id}`, { listed: 'NO' }), onSuccess: worldChanged, onError: e => toast.error(e.message) })
  const own = show === 'OWN'
  const first = <A,>(set: (v: A) => void) => (v: A) => { set(v); setLimit(PAGE) }
  const mine = useMemo<MarketPerson[]>(() => (squad.data?.players ?? []).filter(p => p.listed !== 'NO' && !p.parentId).map(p => ({ ...p, clubId: c.clubId, club: c.club, abilityRange: { low: p.ability, high: p.ability }, potentialRange: { low: p.potential, high: p.potential }, knowledge: 1 })), [squad.data, c.clubId, c.club])
  const rows = useMemo(() => {
    const s = plain(name.trim())
    return (own ? mine : others.data ?? []).filter(p => (own || show === 'ALL' || p.listed === show) && (unit === 'All' || UNIT[lines?.[p.positions.split(',')[0]] ?? ''] === unit) && (own || !afford || p.listed === 'LOAN' || p.value <= m.transferBudget) && plain(`${p.name} ${p.club} ${p.nationality}`).includes(s)).sort(SORTS[sort][1])
  }, [own, mine, others.data, show, unit, afford, name, sort, lines, m.transferBudget])
  const talks = useMemo(() => new Set(m.deals.filter(d => d.buying && d.stage !== 'COMPLETED' && d.stage !== 'COLLAPSED').map(d => d.player.id)), [m.deals])
  const nobody = own ? !mine.length : !others.data?.length
  return <Panel flush>
    <div className="flex flex-wrap items-center gap-3 border-b border-line px-3 py-2.5">
      <Segmented label="Listed" value={show} onChange={first(setShow)} options={[{ value: 'ALL', label: 'All' }, { value: 'SALE', label: 'For sale' }, { value: 'LOAN', label: 'For loan' }, { value: 'OWN', label: `Your players${mine.length ? ` (${mine.length})` : ''}` }]} />
      <Segmented label="Position" value={unit} onChange={first(setUnit)} options={UNITS.map(v => ({ value: v, label: v }))} />
      <label className="relative"><span className="sr-only">Search the list</span><Search className="absolute left-2 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" /><Input value={name} onChange={e => first(setName)(e.target.value)} placeholder="Name, club or nationality" className="h-8 w-56 pl-8" /></label>
      {!own && <label className="flex h-8 items-center gap-2 text-sm"><input type="checkbox" className="size-4 accent-[var(--primary)]" checked={afford} onChange={e => first(setAfford)(e.target.checked)} />Within budget</label>}
      <label className="ml-auto flex items-center gap-2 text-xs text-muted-foreground">Sort<select className={cn(selectClass, 'w-44 text-foreground')} value={sort} onChange={e => first(setSort)(e.target.value)}>{Object.entries(SORTS).map(([k, [l]]) => <option key={k} value={k}>{l}</option>)}</select></label>
    </div>
    {!m.windowOpen && !own && <p className="border-b border-line px-3 py-2 text-sm text-warn">The window is closed. You can look, but clubs only do business when it opens.</p>}
    <Load<unknown> q={own ? squad : others}>{() => rows.length ? <div className="p-3">
      <p role="status" className="mb-2 text-xs text-muted-foreground">{rows.length} {rows.length === 1 ? 'player' : 'players'}</p>
      <ul aria-label="Listed players" className="grid grid-cols-[repeat(auto-fill,minmax(220px,1fr))] gap-3">{rows.slice(0, limit).map(p => <Card key={p.id} p={p} club={byId.get(p.clubId ?? 0)} action={own ? <Button size="sm" variant="secondary" disabled={unlist.isPending} aria-label={`Take ${p.name} off the list`} onClick={() => unlist.mutate(p.id)}>Take off list</Button>
        : talks.has(p.id) ? <span className="text-sm font-medium text-warn">In talks</span> : <Button size="sm" aria-label={`Approach ${p.name}`} onClick={() => setTarget(p.id)}>Approach</Button>} />)}</ul>
      {rows.length > limit && <div className="pt-3 text-center"><Button variant="secondary" onClick={() => setLimit(limit + PAGE)}>Show more</Button></div>}
    </div> : <Empty>{!nobody ? 'No listed player fits. Change the filters to see others.' : own ? 'None of your players is listed. Open a player’s page to put them up for sale or loan.' : 'No club has listed a player yet.'}</Empty>}</Load>
    {target && <Target player={target} close={() => setTarget(null)} />}
  </Panel>
}
