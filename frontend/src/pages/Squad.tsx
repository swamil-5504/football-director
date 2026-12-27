import { Search } from 'lucide-react'
import { useMemo, useState } from 'react'

import { DataTable, type Col } from '@/components/data-table'
import { useClub } from '@/components/fixture'
import { Armband, Condition, Face, levelColor, morale, PlayerLink, Pos, Rating } from '@/components/football'
import { Load, Panel, Segmented } from '@/components/ui-kit'
import { Input } from '@/components/ui/input'
import { SquadCards } from '@/features/SquadCards'
import { useApi, useMeta } from '@/lib/api'
import { date, money } from '@/lib/format'
import { usePhone } from '@/lib/phone'
import { useCaptains } from '@/features/tactics/useCaptains'
import type { Squad as SquadT, SquadPlayer, TacticView } from '@/types/api'

const Num = ({ v }: { v: number }) => <span className="num text-[17px] font-semibold" style={{ color: levelColor(v) }}>{Math.round(v)}</span>
type Row = SquadPlayer & { band?: 'captain' | 'vice' }
export const squadCols: Col<Row>[] = [
  { id: 'shirt', head: '#', title: 'Shirt number', value: p => p.shirt, align: 'right', ascending: true, className: 'text-muted-foreground w-8' },
  { id: 'name', head: 'Player', value: p => p.name, ascending: true, cell: p => <span className="flex items-center gap-2.5"><Face id={p.id} name={p.name} size={27} /><span className="leading-tight"><span className="flex items-center gap-1.5"><PlayerLink id={p.id} className="font-semibold">{p.name}</PlayerLink>{p.band && <Armband vice={p.band === 'vice'} />}</span><span className="block text-xs text-muted-foreground">{p.nationality}{p.injury ? <span className="text-bad">, injured until {date(p.injuredUntil!)}</span> : p.suspendedMatches ? <span className="text-bad">, suspended</span> : !p.registered ? <span className="text-warn">, not registered</span> : p.parentId ? ', on loan' : p.listed !== 'NO' ? <span className="text-warn">, listed</span> : p.source === 'GENERATED' ? ', invented player' : ''}</span></span></span> },
  { id: 'pos', head: 'Pos', title: 'Position', value: p => ORDER.indexOf(p.positions.split(',')[0]), ascending: true, cell: p => <span className="flex gap-1">{p.positions.split(',').slice(0, 3).map(x => <Pos key={x} value={x} />)}</span> },
  { id: 'age', head: 'Age', value: p => p.age, align: 'right', ascending: true },
  { id: 'ability', head: 'Abi', title: 'Ability (estimated)', value: p => p.ability, align: 'right', cell: p => <Num v={p.ability} /> },
  { id: 'potential', head: 'Pot', title: 'Potential (estimated)', value: p => p.potential, align: 'right', cell: p => <Num v={p.potential} /> },
  { id: 'condition', head: 'Condition', value: p => p.condition, cell: p => <Condition value={p.condition} /> },
  { id: 'morale', head: 'Mood', title: 'Morale', value: p => p.morale, cell: p => <span className={p.morale < 0.55 ? 'text-bad' : p.morale > 0.8 ? 'text-good' : ''}>{morale(p.morale)}</span> },
  { id: 'apps', head: 'Apps', title: 'Appearances', value: p => p.apps, align: 'right' },
  { id: 'goals', head: 'Gls', title: 'Goals', value: p => p.goals, align: 'right' },
  { id: 'assists', head: 'Ast', title: 'Assists', value: p => p.assists, align: 'right' },
  { id: 'rating', head: 'Avg', title: 'Average rating', value: p => (p.rating === null ? null : Number(p.rating)), align: 'right', cell: p => <Rating value={p.rating} /> },
  { id: 'wage', head: 'Wage', title: 'Weekly wage (estimated)', value: p => p.wage, align: 'right', cell: p => money(p.wage) },
  { id: 'contract', head: 'Contract', value: p => Number(p.contractUntil.replace(/-/g, '')), align: 'right', ascending: true, cell: p => date(p.contractUntil) },
  { id: 'value', head: 'Value', title: 'Market value (estimated)', value: p => p.value, align: 'right', cell: p => money(p.value) },
]
const ORDER = ['GK', 'RB', 'RWB', 'CB', 'LB', 'LWB', 'DM', 'CM', 'RM', 'LM', 'AM', 'RW', 'LW', 'ST']
const UNIT: Record<string, string> = { GK: 'Goalkeepers', CENTRE_DEF: 'Defenders', WIDE_DEF: 'Defenders', MIDFIELD: 'Midfielders', ATTACK_MID: 'Attackers', WIDE_ATT: 'Attackers', STRIKER: 'Attackers' }

export function SquadTable({ squad, captains }: { squad: SquadT; captains?: (number | undefined)[] }) {
  const phone = usePhone(), meta = useMeta(), [q, setQ] = useState(''), [unit, setUnit] = useState('All')
  const rows = useMemo(() => {
    const s = q.trim().toLowerCase().normalize('NFD').replace(/\p{M}/gu, '')
    return squad.players.filter(p => (unit === 'All' || UNIT[meta.data?.positionLines[p.positions.split(',')[0]] ?? ''] === unit || (unit === 'Unavailable' && (p.injury || p.suspendedMatches > 0))) && `${p.name} ${p.nationality} ${p.positions}`.toLowerCase().normalize('NFD').replace(/\p{M}/gu, '').includes(s))
  }, [squad, q, unit, meta.data])
  if (phone) return <div className="bg-background"><Segmented label="Show" value={unit} onChange={setUnit} options={[['All', 'All'], ['Goalkeepers', 'Keepers'], ['Defenders', 'Defence'], ['Midfielders', 'Midfield'], ['Attackers', 'Attack'], ['Unavailable', 'Out']].map(([value, label]) => ({ value, label }))} />
    <div className="land:-mt-11">{rows.length ? <SquadCards players={rows} bands={captains} /> : <p className="p-6 pt-14 text-muted-foreground">{unit === 'Unavailable' ? 'Everyone is fit and available.' : 'No players here.'}</p>}</div></div>
  return <>
    <div className="flex flex-wrap items-center gap-3 border-b border-line px-3 py-2">
      <label className="relative"><span className="sr-only">Search the squad</span><Search className="absolute left-2 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" /><Input value={q} onChange={e => setQ(e.target.value)} placeholder="Name, nationality or position" className="w-64 pl-8" /></label>
      <Segmented label="Show" value={unit} onChange={setUnit} options={['All', 'Goalkeepers', 'Defenders', 'Midfielders', 'Attackers', 'Unavailable'].map(v => ({ value: v, label: v }))} />
      <span className="ml-auto text-xs text-muted-foreground">{rows.length} players</span>
    </div>
    {rows.length ? <DataTable rows={rows.map((p): Row => ({ ...p, band: p.id === captains?.[0] ? 'captain' : p.id === captains?.[1] ? 'vice' : undefined }))} cols={squadCols} rowKey={p => p.id} sort={{ id: 'pos', desc: false }} caption={`${squad.name} squad`} /> : <p className="p-6 text-muted-foreground">No player matches. Clear the search or choose another group.</p>}
  </>
}

export function Squad() {
  const c = useClub(), xi = useApi<TacticView[]>(`/careers/${c.id}/tactics`).data?.find(t => t.active)?.starters ?? [], lead = useCaptains(c.id, xi)
  return <><h1 className="mb-3 text-3xl font-bold">Squad</h1><Load q={useApi<SquadT>(`/careers/${c.id}/squad`)}>{s => <Panel flush><SquadTable squad={s} captains={[lead.ids[0], lead.vice]} /></Panel>}</Load>
    <p className="mt-2 text-xs text-muted-foreground">Names, squads and positions come from public sources. Ability, potential, wages and values are the game's own estimates.</p></>
}
