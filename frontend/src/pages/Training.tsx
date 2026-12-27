import { useMutation } from '@tanstack/react-query'
import { Plus, RotateCcw, Trash2 } from 'lucide-react'
import { useMemo, useState } from 'react'
import { toast } from 'sonner'

import { DataTable, type Col } from '@/components/data-table'
import { useClub } from '@/components/fixture'
import { Condition, Face, PlayerLink } from '@/components/football'
import { Load, Panel, Segmented } from '@/components/ui-kit'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Switch } from '@/components/ui/switch'
import { selectClass } from '@/features/tactics/SlotEditor'
import { call, queryClient, useApi, useMeta } from '@/lib/api'
import { pct, words } from '@/lib/format'
import { cn } from '@/lib/utils'
import type { DevPlan, Session, Training as T, TrainingDay, TrainingPlayer } from '@/types/api'

const TONE: Record<string, string> = { TECHNICAL: '#3987e5', TACTICAL: '#19a874', PHYSICAL: '#c9781d', TEAM: '#9b7ad8', SPECIALIST: '#b9576c', RECOVERY: '#5b6d8c' }
const RISK: Record<string, [string, string]> = { NORMAL: ['Normal', 'text-muted-foreground'], RAISED: ['Raised', 'text-warn'], HIGH: ['High', 'text-bad font-semibold'] }

export function Training() {
  const c = useClub(), path = `/careers/${c.id}/training`, [day, setDay] = useState<TrainingDay | null>(null), [who, setWho] = useState<TrainingPlayer | null>(null)
  return <Load q={useApi<T>(path)}>{t => <div className="flex flex-col gap-3">
    <div className="flex flex-wrap items-end justify-between gap-4"><h1 className="text-3xl font-bold">Training</h1><dl className="flex gap-8 land:[&>div]:flex land:[&>div]:items-baseline land:[&>div]:gap-2 land:[&_dd]:text-base text-sm [&_dt]:text-xs [&_dt]:text-muted-foreground"><div><dt>Match readiness</dt><dd className="num text-2xl font-bold">{pct(t.readiness)}</dd></div><div><dt>Attendance, last seven days</dt><dd className="num text-2xl font-bold">{pct(t.attendance)}</dd></div></dl></div>
    <Week t={t} open={setDay} />
    <Report t={t} />
    <div className="grid items-start gap-3 xl:grid-cols-[1fr_330px]"><Panel title="Players" flush><Players t={t} open={setWho} /></Panel>
      <Panel title="Understanding of your tactic"><ul className="flex flex-col gap-2.5">{Object.entries(t.understanding).sort((a, b) => a[1] - b[1]).map(([k, v]) => <li key={k}><div className="flex justify-between text-sm"><span>{words(k)}</span><b className="num text-base">{pct(v)}</b></div><div className="mt-0.5 h-1.5 bg-input/60"><div className="h-full bg-good" style={{ width: pct(v) }} /></div></li>)}</ul><p className="mt-3 text-xs text-muted-foreground">Weakest first. Tactical and team sessions raise these areas. Players who know the plan react faster and hold their shape better in matches.</p></Panel></div>
    <Dialog open={day !== null} onOpenChange={o => !o && setDay(null)}><DialogContent className="max-h-[92dvh] overflow-y-auto sm:max-w-[760px]">{day && <DayEditor day={day} t={t} path={path} close={() => setDay(null)} />}</DialogContent></Dialog>
    <Dialog open={who !== null} onOpenChange={o => !o && setWho(null)}><DialogContent className="max-h-[92dvh] overflow-y-auto sm:max-w-[560px]">{who && <PlanEditor p={who} path={path} close={() => setWho(null)} />}</DialogContent></Dialog>
  </div>}</Load>
}

function Week({ t, open }: { t: T; open: (d: TrainingDay) => void }) {
  const cat = useMemo(() => new Map(t.choices.map(c => [c.id, c.category])), [t.choices]), top = Math.max(0.6, ...t.week.map(d => d.load))
  return <Panel title="The coming days" flush action={<ul className="flex flex-wrap gap-3 text-xs text-muted-foreground">{Object.entries(TONE).map(([k, c]) => <li key={k} className="flex items-center gap-1.5"><i className="h-3 w-1" style={{ background: c }} />{words(k)}</li>)}</ul>}><div className="overflow-x-auto"><ol className="grid min-w-[1000px]" style={{ gridTemplateColumns: `repeat(${Math.min(7, t.week.length)}, minmax(0, 1fr))` }}>{t.week.map(d => { const date = new Date(d.date + 'T12:00'); return <li key={d.date} className={cn('flex min-h-44 flex-col border-b border-r border-line', d.match && 'bg-primary/10')}>
    <button type="button" disabled={d.match} onClick={() => open(d)} className="flex flex-1 flex-col gap-1.5 p-2.5 text-left hover:bg-accent/50 disabled:cursor-default disabled:hover:bg-transparent" aria-label={d.match ? undefined : `Change training on ${date.toLocaleDateString('en-GB', { weekday: 'long' })}`}>
      <span className="flex items-baseline justify-between"><b className="num text-[17px]">{date.toLocaleDateString('en-GB', { weekday: 'short', day: 'numeric' })}</b>{d.chosen && <span className="text-xs text-primary">Your plan</span>}</span>
      {d.match ? <span className="num my-auto text-center text-2xl font-bold text-primary">Matchday</span> : d.sessions.map((s, i) => <span key={i} className="border-l-[3px] bg-raise px-2 py-1 text-[13px] leading-tight" style={{ borderColor: TONE[cat.get(s.type) ?? ''] }}>{words(s.type)}{s.minutes > 0 && <span className="block text-xs text-muted-foreground">{s.minutes} min</span>}</span>)}
      {!d.match && <span className="mt-auto pt-1"><span className="text-xs text-muted-foreground">Load</span><span className="mt-0.5 block h-1 bg-input/60"><span className="block h-full bg-warn" style={{ width: `${(100 * d.load) / top}%` }} /></span></span>}</button></li> })}</ol></div></Panel>
}

const Change = ({ v }: { v: number }) => { const n = Math.abs(v) < 0.005 ? 0 : v; return <span className={cn('num text-[16px] font-semibold', n > 0 ? 'text-good' : n < 0 ? 'text-bad' : 'text-muted-foreground')}>{n > 0 ? '▲ +' : n < 0 ? '▼ −' : ''}{Math.abs(n).toFixed(2)}</span> }

/** Who got better and worse in the last round of sessions. */
function Report({ t }: { t: T }) {
  const { done, every, day } = t.report, moved = t.players.flatMap(p => (p.change === null || Math.abs(p.change) < 0.005 ? [] : [{ ...p, change: p.change }])).sort((a, b) => b.change - a.change)
  const list = (title: string, ps: typeof moved, none: string) => <section><h3 className="mb-1 text-[17px] font-semibold">{title}</h3>{ps.length ? <ul>{ps.map(p => <li key={p.id} className="flex items-center gap-2.5 border-b border-line/60 py-1 text-sm"><Face id={p.id} name={p.name} size={26} /><PlayerLink id={p.id} className="min-w-0 flex-1 truncate font-medium">{p.name}</PlayerLink><span className="num text-[16px] text-muted-foreground">{p.rating.toFixed(1)}</span><span className="w-20 text-right"><Change v={p.change} /></span></li>)}</ul> : <p className="text-sm text-muted-foreground">{none}</p>}</section>
  return <Panel title="Training report" action={<span className="flex items-center gap-2 text-xs text-muted-foreground">Next report: {done} of {every} sessions<span className="block h-1.5 w-28 bg-input/60"><span className="block h-full bg-primary" style={{ width: `${(100 * done) / every}%` }} /></span></span>}>
    {day ? <div className="grid gap-x-8 gap-y-3 md:grid-cols-2">{list('Improved most', moved.filter(p => p.change > 0).slice(0, 5), 'Nobody improved this time.')}{list('Dropped most', moved.filter(p => p.change < 0).reverse().slice(0, 5), 'Nobody got worse.')}</div>
      : <p className="text-sm text-muted-foreground">After every {every} sessions, about two weeks, you see here whose rating went up or down. The first report comes after {every - done} more.</p>}
    {day && <p className="mt-2 text-xs text-muted-foreground">Changes over the round of {every} sessions that ended on {new Date(day + 'T12:00').toLocaleDateString('en-GB', { day: 'numeric', month: 'long' })}, matches included. The table below has every player.</p>}</Panel>
}

function Players({ t, open }: { t: T; open: (p: TrainingPlayer) => void }) {
  const cols = useMemo((): Col<TrainingPlayer>[] => [
    { id: 'name', head: 'Player', value: p => p.name, ascending: true, cell: p => <span className="flex items-center gap-2.5"><Face id={p.id} name={p.name} size={26} /><PlayerLink id={p.id} className="font-medium">{p.name}</PlayerLink>{p.injured && <span className="text-xs text-bad">injured</span>}</span> },
    { id: 'rating', head: 'Rating', title: 'Ability, with the progress towards the next point', value: p => p.rating, align: 'right', cell: p => <b className="num text-[16px]">{p.rating.toFixed(1)}</b> }, { id: 'total', head: 'Since start', title: 'Rating change since the player began training with you', value: p => p.total, align: 'right', cell: p => <Change v={p.total} /> }, { id: 'change', head: 'Last report', title: 'Rating change in the last training report', value: p => p.change, align: 'right', cell: p => (p.change === null ? <span className="text-muted-foreground">-</span> : <Change v={p.change} />) },
    { id: 'age', head: 'Age', value: p => p.age, align: 'right', ascending: true }, { id: 'condition', head: 'Condition', value: p => p.condition, cell: p => <Condition value={p.condition} /> },
    { id: 'ready', head: 'Readiness', title: 'Readiness to play', value: p => p.readiness, align: 'right', cell: p => pct(p.readiness) }, { id: 'load', head: 'Load, 7 days', title: 'Physical load, where 1 is a full match', value: p => p.weeklyLoad, align: 'right', cell: p => p.weeklyLoad.toFixed(1) },
    { id: 'risk', head: 'Injury risk', value: p => ['NORMAL', 'RAISED', 'HIGH'].indexOf(p.risk), cell: p => <span className={RISK[p.risk][1]}>{RISK[p.risk][0]}</span> }, { id: 'und', head: 'Knows tactic', value: p => p.understanding, align: 'right', cell: p => pct(p.understanding) },
    { id: 'plan', head: 'Own programme', value: p => describe(p.plan), ascending: true, cell: p => <button type="button" className="text-left underline decoration-dotted underline-offset-4 hover:text-primary" onClick={() => open(p)}>{describe(p.plan) || 'Team training only'}</button> }], [open])
  return <DataTable rows={t.players} cols={cols} rowKey={p => p.id} sort={{ id: 'risk', desc: true }} caption="Training load and programmes" />
}
const describe = (p: DevPlan | null) => (!p ? '' : [p.role && words(p.role), p.newPosition && `learning ${p.newPosition}`, p.attributes?.length && p.attributes.map(words).join(', '), p.mentor && 'mentored', p.rest > 0 && `${Math.round(p.rest * 100)}% rest`].filter(Boolean).join(', '))

function useSave(done: () => void, message: string) {
  return useMutation({ mutationFn: (f: () => Promise<unknown>) => f(), onSuccess: async () => { await queryClient.invalidateQueries({ predicate: q => String(q.queryKey[0]).includes('/training') }); toast.success(message); done() }, onError: e => toast.error(e.message) })
}

function DayEditor({ day, t, path, close }: { day: TrainingDay; t: T; path: string; close: () => void }) {
  const [list, setList] = useState<Session[]>(day.sessions), save = useSave(close, 'Training day saved'), byId = new Map(t.choices.map(c => [c.id, c])), groups = Object.entries(Object.groupBy(t.choices, c => c.category))
  const set = (i: number, s: Partial<Session>) => setList(l => l.map((x, k) => (k === i ? { ...x, ...s } : x)))
  return <><DialogHeader><DialogTitle className="text-2xl">{new Date(day.date + 'T12:00').toLocaleDateString('en-GB', { weekday: 'long', day: 'numeric', month: 'long' })}</DialogTitle><DialogDescription>{day.note || 'Up to four sessions and four hours.'}</DialogDescription></DialogHeader>
    <ol className="flex flex-col gap-2">{list.map((s, i) => { const c = byId.get(s.type); return <li key={i} className="border-l-4 bg-card p-3" style={{ borderColor: TONE[c?.category ?? ''] }}><div className="flex flex-wrap items-center gap-2"><select aria-label="Session" className={cn(selectClass, 'w-56')} value={s.type} onChange={e => set(i, { type: e.target.value })}>{groups.map(([g, cs]) => <optgroup key={g} label={words(g)}>{cs!.map(x => <option key={x.id} value={x.id}>{words(x.id)}</option>)}</optgroup>)}</select><select aria-label="Length" className={cn(selectClass, 'w-28')} value={s.minutes} onChange={e => set(i, { minutes: Number(e.target.value) })}>{[...new Set([0, 30, 45, 60, 75, 90, 120, s.minutes])].sort((a, b) => a - b).map(m => <option key={m} value={m}>{m} min</option>)}</select>
      <Segmented label="Intensity" value={s.intensity < 0.55 ? 'Light' : s.intensity > 0.8 ? 'Hard' : 'Normal'} onChange={v => set(i, { intensity: v === 'Light' ? 0.4 : v === 'Hard' ? 0.9 : 0.7 })} options={['Light', 'Normal', 'Hard'].map(v => ({ value: v, label: v }))} /><Button variant="ghost" size="icon" className="ml-auto" aria-label={`Remove ${words(s.type)}`} onClick={() => setList(l => l.filter((_, k) => k !== i))}><Trash2 /></Button></div>
      {c && <p className="mt-2 text-xs text-muted-foreground">{[c.attributes.length && `Trains ${c.attributes.map(a => words(a).toLowerCase()).join(', ')}`, c.areas.length && `Teaches ${c.areas.map(a => words(a).toLowerCase()).join(', ')}`].filter(Boolean).join('. ') || (s.type === 'INDIVIDUAL_WORK' ? 'Each player works on their own programme' : 'Lets the body recover')}.</p>}</li> })}</ol>
    {!list.length && <p className="text-muted-foreground">A free day.</p>}
    <div className="flex flex-wrap gap-2"><Button variant="secondary" disabled={list.length >= 4} onClick={() => setList(l => [...l, { type: 'TEAM_SHAPE', minutes: 60, intensity: 0.7 }])}><Plus />Add session</Button>{day.chosen && <Button variant="ghost" onClick={() => save.mutate(() => call('DELETE', `${path}/days/${day.date}`))}><RotateCcw />Leave it to the coaches</Button>}<Button className="ml-auto" disabled={save.isPending} onClick={() => save.mutate(() => call('PUT', `${path}/days/${day.date}`, list))}>Save day</Button></div></>
}

function PlanEditor({ p, path, close }: { p: TrainingPlayer; path: string; close: () => void }) {
  const meta = useMeta().data, [d, setD] = useState<DevPlan>({ role: p.plan?.role ?? null, newPosition: p.plan?.newPosition ?? null, attributes: p.plan?.attributes ?? [], mentor: p.plan?.mentor ?? false, rest: p.plan?.rest ?? 0 }), save = useSave(close, 'Programme saved')
  const toggle = (a: string) => setD(x => ({ ...x, attributes: x.attributes.includes(a) ? x.attributes.filter(y => y !== a) : x.attributes.length < 3 ? [...x.attributes, a] : x.attributes }))
  return <><DialogHeader><DialogTitle className="text-2xl">{p.name}</DialogTitle><DialogDescription>Extra work beside team training. More goals at once mean slower progress on each.</DialogDescription></DialogHeader>
    <div className="grid grid-cols-2 gap-3 text-sm"><label>Train for a role<select className={cn(selectClass, 'mt-1')} value={d.role ?? ''} onChange={e => setD(x => ({ ...x, role: e.target.value || null }))}><option value="">None</option>{meta?.roles.map(r => <option key={r.id} value={r.id}>{r.label}</option>)}</select></label><label>Learn a position<select className={cn(selectClass, 'mt-1')} value={d.newPosition ?? ''} onChange={e => setD(x => ({ ...x, newPosition: e.target.value || null }))}><option value="">None</option>{Object.keys(meta?.positionLines ?? {}).map(x => <option key={x}>{x}</option>)}</select></label></div>
    {Object.keys(p.learning).length > 0 && <p className="text-sm">Progress so far: {Object.entries(p.learning).map(([k, v]) => `${k} ${pct(v)}`).join(', ')}</p>}
    <div><p className="mb-1.5 text-sm">Focus on up to three attributes</p><div className="flex flex-wrap gap-1">{meta?.attributes.map(a => { const on = d.attributes.includes(a.id); return <button key={a.id} type="button" aria-pressed={on} disabled={!on && d.attributes.length >= 3} onClick={() => toggle(a.id)} className={cn('min-h-6 border border-input px-2 text-xs text-muted-foreground hover:text-foreground disabled:opacity-40', on && 'border-primary bg-primary/15 font-semibold text-foreground')}>{words(a.id)}</button> })}</div></div>
    <div className="flex items-center justify-between text-sm"><span>Guidance from an experienced teammate</span><Switch aria-label="Mentoring" checked={d.mentor} onCheckedChange={v => setD(x => ({ ...x, mentor: v }))} /></div>
    <div className="flex items-center justify-between text-sm"><span>Extra rest from team training</span><Segmented label="Rest" value={d.rest} onChange={rest => setD(x => ({ ...x, rest }))} options={[0, 0.25, 0.5, 1].map(v => ({ value: v, label: v ? pct(v) : 'None' }))} /></div>
    <div className="flex gap-2"><Button variant="ghost" onClick={() => save.mutate(() => call('PUT', `${path}/players/${p.id}`, {}))}>Clear programme</Button><Button className="ml-auto" disabled={save.isPending} onClick={() => save.mutate(() => call('PUT', `${path}/players/${p.id}`, d))}>Save programme</Button></div></>
}
