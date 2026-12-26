import { useMutation } from '@tanstack/react-query'
import { Binoculars, X } from 'lucide-react'
import { useMemo, useState } from 'react'
import { toast } from 'sonner'

import { DataTable, type Col } from '@/components/data-table'
import { useClub } from '@/components/fixture'
import { ClubLink, Face, PlayerLink, Pos, Range } from '@/components/football'
import { Empty, Load, Panel, Segmented } from '@/components/ui-kit'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { Target } from '@/features/market/forms'
import { call, useApi, useMeta, worldChanged } from '@/lib/api'
import { date, money, words } from '@/lib/format'
import { cn } from '@/lib/utils'
import type { Brief, Recruitment, Scout, PlayerReport } from '@/types/api'

const fail = (e: Error) => toast.error(e.message)
const PRIORITY: Record<Brief['priority'], [string, string]> = {
  READY_NOW: ['Ready now', 'Players who would improve the team today'], POTENTIAL: ['Potential', 'Young players who can become better than your team'], VALUE: ['Value', 'The most quality for the least money'],
}
const VERDICT = { SIGN: ['Sign', 'text-good'], WATCH: ['Keep watching', 'text-warn'], PASS: ['Not for us', 'text-muted-foreground'] } as const

function describe(b: Brief, leagues: Recruitment['leagues']) {
  const where = b.leagues.length ? b.leagues.map(l => leagues.find(x => x.code === l)?.name ?? l).join(', ') : 'every league'
  const age = b.minAge && b.maxAge ? `, ${b.minAge} to ${b.maxAge} years` : b.maxAge ? `, up to ${b.maxAge} years` : b.minAge ? `, from ${b.minAge} years` : ''
  return `${b.positions.length ? b.positions.join(', ') : 'Any position'} in ${where}${age}${b.maxValue ? `, up to ${money(b.maxValue)}` : ''}`
}

const columns: Col<PlayerReport>[] = [
  { id: 'name', head: 'Player', value: p => p.name, ascending: true, cell: p => <span className="flex items-center gap-2.5"><Face id={p.id} name={p.name} size={30} /><span className="leading-tight"><PlayerLink id={p.id} className="font-semibold">{p.name}</PlayerLink><span className="block text-xs text-muted-foreground">{p.nationality}</span></span></span> },
  { id: 'verdict', head: 'Advice', title: 'What the scout recommends', value: p => p.match, align: 'left', cell: p => <span className={cn('font-semibold', VERDICT[p.verdict][1])}>{VERDICT[p.verdict][0]}</span> },
  { id: 'club', head: 'Club', value: p => p.club, ascending: true, cell: p => p.clubId ? <ClubLink id={p.clubId}>{p.club}</ClubLink> : <span className="text-good">Free agent</span> },
  { id: 'pos', head: 'Pos', title: 'Position', value: p => p.positions, ascending: true, cell: p => <span className="flex gap-1">{p.positions.split(',').slice(0, 2).map(x => <Pos key={x} value={x} />)}</span> },
  { id: 'age', head: 'Age', value: p => p.age, align: 'right', ascending: true },
  { id: 'ability', head: 'Ability', title: 'Where the scouts place the player today', value: p => p.ability.low + p.ability.high, cell: p => <Range low={p.ability.low} high={p.ability.high} /> },
  { id: 'potential', head: 'Potential', title: 'What the scouts think is possible', value: p => p.potential.low + p.potential.high, cell: p => <Range low={p.potential.low} high={p.potential.high} /> },
  { id: 'knowledge', head: 'Confidence', title: 'Rises the longer a scout watches', value: p => p.knowledge, cell: p => <span className="text-muted-foreground">{words(p.confidence)}</span> },
  { id: 'value', head: 'Value', title: 'Market value (estimated)', value: p => p.value, align: 'right', cell: p => money(p.value) },
  { id: 'wage', head: 'Wage', title: 'Weekly wage (estimated)', value: p => p.wage, align: 'right', cell: p => money(p.wage) },
  { id: 'seen', head: 'Last watched', value: p => Number(p.lastSeen.replace(/-/g, '')), align: 'right', cell: p => <span title={p.scout}>{date(p.lastSeen)}</span> },
]

/** Scouts, what they are looking for and what they have found. */
export function Scouting() {
  const c = useClub(), q = useApi<Recruitment>(`/careers/${c.id}/recruitment`)
  return <><h1 className="mb-3 text-3xl font-bold">Scouting</h1><Load q={q}>{r => <Desk r={r} />}</Load></>
}

function Desk({ r }: { r: Recruitment }) {
  const c = useClub(), [brief, setBrief] = useState<Scout | null>(null), [target, setTarget] = useState<number | null>(null), [shown, setShown] = useState<'ALL' | 'SIGN' | 'WATCH' | 'PASS'>('ALL')
  const rest = useMutation({ mutationFn: (id: number) => call('DELETE', `/careers/${c.id}/recruitment/scouts/${id}/assignment`), onSuccess: worldChanged, onError: fail })
  const drop = useMutation({ mutationFn: (id: number) => call('DELETE', `/careers/${c.id}/recruitment/reports/${id}`), onSuccess: worldChanged, onError: fail })
  const { mutate: remove } = drop
  const table = useMemo<Col<PlayerReport>[]>(() => [...columns, { id: 'go', head: '', value: () => null, align: 'right', cell: p => <span className="flex justify-end gap-1"><Button size="sm" variant="secondary" onClick={() => setTarget(p.id)}>Approach</Button><Button size="icon-sm" variant="ghost" aria-label={`Remove the report on ${p.name}`} onClick={() => remove(p.id)}><X /></Button></span> }], [remove])
  const rows = r.reports.filter(p => shown === 'ALL' || p.verdict === shown)
  return <div className="flex flex-col gap-3">
    {r.scouts.length === 0 ? <Panel title="Scouts"><Empty>You have no scouts. Hire one under Staff.</Empty></Panel> : <ul className="grid gap-px border border-line bg-line lg:grid-cols-3">{r.scouts.map(s => <li key={s.id} className="flex flex-col gap-2 bg-card p-3.5">
      <div className="flex items-start justify-between gap-3"><div><h2 className="text-xl font-semibold leading-tight">{s.name}</h2><p className="text-xs text-muted-foreground">Knows {s.country} best</p></div><div className="text-right leading-none"><b className="num text-2xl">{s.judging}</b><p className="mt-0.5 text-xs text-muted-foreground">Judgement</p></div></div>
      <p className="min-h-[40px] text-sm">{s.brief ? <><b>{PRIORITY[s.brief.priority][0]}.</b> {describe(s.brief, r.leagues)}</> : s.playerId ? <>Watching <PlayerLink id={s.playerId} className="font-semibold">{s.player}</PlayerLink></> : <span className="text-warn">No assignment. This scout is not learning anything.</span>}{s.since && <span className="block text-xs text-muted-foreground">Since {date(s.since)}</span>}</p>
      <div className="mt-auto flex gap-2"><Button size="sm" variant={s.since ? 'secondary' : 'default'} onClick={() => setBrief(s)}><Binoculars />{s.since ? 'Change' : 'Send scouting'}</Button>{s.since && <Button size="sm" variant="ghost" disabled={rest.isPending} onClick={() => rest.mutate(s.id)}>Stop</Button>}</div></li>)}</ul>}
    <Panel flush title="Reports" action={r.reports.length > 0 && <Segmented label="Advice" value={shown} onChange={setShown} options={[{ value: 'ALL', label: `All ${r.reports.length}` }, ...(['SIGN', 'WATCH', 'PASS'] as const).map(v => ({ value: v, label: `${VERDICT[v][0]} ${r.reports.filter(p => p.verdict === v).length}` }))]} />}>
      {rows.length ? <DataTable key={shown} rows={rows} cols={table} rowKey={p => p.id} sort={{ id: 'verdict', desc: true }} caption="Scout reports" /> : <Empty>{r.reports.length ? 'No reports with this advice.' : 'Scouts report every Monday. Give them an assignment, then continue the calendar.'}</Empty>}</Panel>
    <Dialog open={brief !== null} onOpenChange={o => !o && setBrief(null)}><DialogContent className="sm:max-w-[640px]">{brief && <Assignment key={brief.id} s={brief} r={r} close={() => setBrief(null)} />}</DialogContent></Dialog>
    {target && <Target player={target} close={() => setTarget(null)} />}
  </div>
}

const chip = (on: boolean) => cn('border px-2 py-1 text-[13px] outline-none focus-visible:ring-2 focus-visible:ring-ring', on ? 'border-primary bg-primary/15 text-foreground' : 'border-line text-muted-foreground hover:bg-accent')

function Assignment({ s, r, close }: { s: Scout; r: Recruitment; close: () => void }) {
  const c = useClub(), positions = Object.keys(useMeta().data?.positionLines ?? {})
  const [b, setB] = useState<Brief>(s.brief ?? { leagues: [], positions: [], minAge: null, maxAge: null, maxValue: null, priority: 'READY_NOW' })
  const flip = (k: 'leagues' | 'positions', v: string) => setB({ ...b, [k]: b[k].includes(v) ? b[k].filter(x => x !== v) : [...b[k], v] })
  const send = useMutation({ mutationFn: () => call('PUT', `/careers/${c.id}/recruitment/scouts/${s.id}/search`, b), onSuccess: async () => { await worldChanged(); toast.success(`${s.name} starts looking`); close() }, onError: fail })
  const number = (k: 'minAge' | 'maxAge' | 'maxValue', label: string, scale = 1) => <label className="text-sm">{label}<Input type="number" min={0} className="mt-1 h-9 w-28" value={b[k] === null ? '' : String(b[k]! / scale)} onChange={e => setB({ ...b, [k]: e.target.value ? Math.round(Number(e.target.value) * scale) : null })} /></label>
  const n = b.leagues.length || r.leagues.length
  return <form className="flex flex-col gap-4" onSubmit={e => { e.preventDefault(); send.mutate() }}>
    <DialogHeader><DialogTitle>What should {s.name} look for?</DialogTitle><DialogDescription>Reports arrive every Monday. The first ones are rough and get sharper with each week.</DialogDescription></DialogHeader>
    <fieldset><legend className="mb-1.5 text-sm font-medium">Looking for</legend><div className="grid gap-2 sm:grid-cols-3">{(Object.keys(PRIORITY) as Brief['priority'][]).map(k => <button key={k} type="button" aria-pressed={b.priority === k} className={cn(chip(b.priority === k), 'p-2.5 text-left')} onClick={() => setB({ ...b, priority: k })}><b className="block text-sm text-foreground">{PRIORITY[k][0]}</b><span className="text-xs">{PRIORITY[k][1]}</span></button>)}</div></fieldset>
    <fieldset><legend className="mb-1.5 text-sm font-medium">Positions</legend><div className="flex flex-wrap gap-1.5">{positions.map(p => <button key={p} type="button" aria-pressed={b.positions.includes(p)} className={chip(b.positions.includes(p))} onClick={() => flip('positions', p)}>{p}</button>)}</div><p className="mt-1 text-xs text-muted-foreground">{b.positions.length ? '' : 'None chosen: any position.'}</p></fieldset>
    <fieldset><legend className="mb-1.5 text-sm font-medium">Leagues</legend><div className="flex flex-wrap gap-1.5">{r.leagues.map(l => <button key={l.code} type="button" aria-pressed={b.leagues.includes(l.code)} className={chip(b.leagues.includes(l.code))} onClick={() => flip('leagues', l.code)}>{l.name}</button>)}</div>
      <p className="mt-1 text-xs text-muted-foreground">{n > 2 ? `${b.leagues.length ? `${n} leagues` : 'Every league'}: a lot of ground, so fewer players are watched each week.` : 'A narrow search lets the scout watch more players each week.'}</p></fieldset>
    <div className="flex flex-wrap gap-4">{number('minAge', 'Age from')}{number('maxAge', 'Age to')}{number('maxValue', 'Value up to (€m)', 1e6)}</div>
    <div className="flex justify-end gap-2"><Button type="button" variant="secondary" onClick={close}>Cancel</Button><Button disabled={send.isPending}>Send scouting</Button></div>
  </form>
}
