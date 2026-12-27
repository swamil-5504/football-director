import { useMutation } from '@tanstack/react-query'
import { Search } from 'lucide-react'
import { useMemo, useState } from 'react'
import { useNavigate } from 'react-router'
import { toast } from 'sonner'

import { DataTable, type Col } from '@/components/data-table'
import { useClub } from '@/components/fixture'
import { ClubLink, FormGuide } from '@/components/football'
import { Empty, Load, Panel, Segmented } from '@/components/ui-kit'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { post, useApi, worldChanged } from '@/lib/api'
import { date, ordinal, shortDate, signed, words } from '@/lib/format'
import { cn } from '@/lib/utils'
import { SectionPlace } from '@/lib/sections'
import type { BoardReview, Job, ManagerProfile, ManagerSpell, Portal, Trend, Vacancy } from '@/types/api'

const TABS = ['Your job', 'Vacancies', 'Managers', 'Tactical trends'] as const
export const boardTone = (s: string) => (s === 'In danger' ? 'text-bad' : s === 'Under pressure' ? 'text-warn' : s === 'Without a club' ? 'text-muted-foreground' : 'text-good')
const VERDICT: Record<BoardReview['verdict'], [string, string]> = {
  DELIGHTED: ['Delighted', 'text-good'], SATISFIED: ['Satisfied', 'text-good'], CONCERNED: ['Concerned', 'text-warn'], IMPATIENT: ['Losing patience', 'text-warn'], FINAL_WARNING: ['Final warning', 'text-bad'], DISMISSED: ['Dismissed', 'text-bad'],
}
const level = (v: number, low: string, mid: string, high: string) => (v < .4 ? low : v > .6 ? high : mid)

export default function CareerPage() {
  const [tab, setTab] = useState<(typeof TABS)[number]>('Your job')
  return <div className="flex flex-col gap-3"><div className="flex flex-wrap items-center gap-x-8 gap-y-2"><h1 className="text-3xl font-bold">Manager career</h1><Segmented label="View" value={tab} onChange={setTab} options={TABS.map(v => ({ value: v, label: v }))} /></div><SectionPlace />
    {tab === 'Your job' && <MyJob />}{tab === 'Vacancies' && <Vacancies />}{tab === 'Managers' && <Managers />}{tab === 'Tactical trends' && <Trends />}</div>
}

function MyJob() {
  const c = useClub(), played = useApi<Portal>(`/careers/${c.id}/portal`).data?.standing?.played ?? 0
  return <Load q={useApi<Job>(`/careers/${c.id}/job`)}>{j => <>
    {j.finalWarning && <p role="alert" className="border border-bad/60 bg-bad/10 px-4 py-3"><b className="font-semibold text-bad">Final warning.</b> The board warned you on {date(j.finalWarning)}. If results are still this poor at the next review, four weeks later, you lose your job.</p>}
    <dl className="grid grid-cols-2 border border-line bg-card lg:grid-cols-4 land:grid-cols-4 land:rounded-xl land:border-transparent land:[&>div]:px-3! land:[&>div]:py-1.5! land:[&_dd]:text-xl! [&>div]:border-line [&>div]:px-4 [&>div]:py-3 [&>div+div]:border-l [&_dd]:text-3xl [&_dd]:font-bold [&_dt]:text-sm [&_dt]:text-muted-foreground">
      <div><dt>Board</dt><dd className={cn('num', boardTone(j.board))}>{j.board}</dd></div>
      <div><dt>League position</dt><dd className="num">{played ? ordinal(j.position) : <span className="text-xl font-semibold text-muted-foreground">No match yet</span>}</dd></div>
      <div><dt>The board expects</dt><dd className="num">{ordinal(j.expected)} <span className="font-sans text-xs font-normal text-muted-foreground">or better</span></dd></div>
      <div><dt>Your reputation</dt><dd className="num">{Math.round(j.reputation)} <span className="font-sans text-xs font-normal text-muted-foreground">of 100</span></dd></div></dl>
    <div className="grid items-start gap-3 xl:grid-cols-2">
      <Panel title={`What ${c.club} stand for`} action={<span className="text-xs text-muted-foreground">In charge since {date(j.since)}</span>}><dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-2 text-sm [&_dd]:font-medium [&_dt]:text-muted-foreground">
        <dt>Ambition</dt><dd>{level(j.club.ambition, 'Modest', 'Steady', 'High')}</dd><dt>Young players</dt><dd>{level(j.club.youth, 'Results come first', 'Welcome', 'Central to the club')}</dd>
        <dt>Patience</dt><dd>{level(j.club.patience, 'Short', 'Normal', 'Long')}</dd><dt>Recruitment</dt><dd>{words(j.club.recruitment)}</dd><dt>Money</dt><dd>{words(j.club.money)}</dd></dl></Panel>
      <Panel title="Your rivals on the bench" flush>{j.rivals.length ? <table className="w-full text-sm"><thead className="text-xs text-muted-foreground"><tr className="border-b border-line [&>th]:h-8 [&>th]:px-3 [&>th]:text-right [&>th]:font-medium"><th className="!text-left">Manager</th><th>Matches</th><th>Won</th><th>Drawn</th><th>Lost</th></tr></thead>
        <tbody>{j.rivals.map(r => <tr key={r.managerId} className="border-b border-line/60 last:border-0 [&>td]:h-9 [&>td]:px-3 [&>td]:text-right"><td className="!text-left"><b className="font-medium">{r.manager}</b> <span className="text-xs text-muted-foreground">{r.club}</span></td><td>{r.matches}</td><td>{r.wins}</td><td>{r.draws}</td><td>{r.losses}</td></tr>)}</tbody></table> : <Empty>A manager appears here once you have met twice.</Empty>}</Panel>
      <Panel title="Board reviews" flush className="xl:col-span-2">{j.reviews.length ? <table className="w-full text-sm"><thead className="text-xs text-muted-foreground"><tr className="border-b border-line [&>th]:h-8 [&>th]:px-3 [&>th]:text-left [&>th]:font-medium"><th>Date</th><th>Club</th><th>Position</th><th>Expected</th><th>Last five matches</th><th>Verdict</th></tr></thead>
        <tbody>{j.reviews.map((r, i) => <tr key={i} className="border-b border-line/60 last:border-0 [&>td]:h-9 [&>td]:px-3"><td>{date(r.day)}</td><td className="text-muted-foreground">{r.club}</td><td className="num text-[16px]">{ordinal(r.position)}</td><td className="num text-[16px]">{ordinal(r.expected)}</td><td>{r.form ? <FormGuide form={r.form} /> : <span className="text-muted-foreground">Whole season</span>}</td><td className={cn('font-semibold', VERDICT[r.verdict][1])}>{VERDICT[r.verdict][0]}</td></tr>)}</tbody></table> : <Empty>The board reviews your work about once a month, and again after the season.</Empty>}</Panel></div></>}</Load>
}

function Vacancies() {
  const c = useClub(), nav = useNavigate(), [sure, setSure] = useState<Vacancy | null>(null)
  const apply = useMutation({ mutationFn: (v: Vacancy) => post<{ offered: boolean; reason: string }>(`/careers/${c.id}/vacancies/${v.clubId}/application`), onSuccess: async (r, v) => { await worldChanged(); (r.offered ? toast.success : toast)(r.offered ? `${v.club} offer you the job` : `${v.club} say no`, { description: r.reason }) }, onError: e => toast.error(e.message) })
  const accept = useMutation({ mutationFn: (v: Vacancy) => post<void>(`/careers/${c.id}/vacancies/${v.clubId}/acceptance`), onSuccess: async (_, v) => { setSure(null); await worldChanged(); toast.success(`You are the new manager of ${v.club}`); void nav(`/career/${c.id}`) }, onError: e => toast.error(e.message) })
  return <><Load q={useApi<Vacancy[]>(`/careers/${c.id}/vacancies`)}>{vs => <Panel flush title="Clubs without a manager">{vs.length ? <ul>{vs.map(v => <li key={v.clubId} className="flex flex-wrap items-center gap-x-6 gap-y-1 border-b border-line/60 px-3 py-2.5 last:border-0"><span className="min-w-0 flex-1"><ClubLink id={v.clubId} className="font-semibold">{v.club}</ClubLink><span className="block text-xs text-muted-foreground">Free since {shortDate(v.since)}. {v.offered ? 'They want your answer' : 'They want to decide'} by {shortDate(v.fillOn)}.</span></span>
    <span className="text-right text-xs text-muted-foreground">Reputation<b className="num block text-[17px] text-foreground">{Math.round(v.reputation)}</b></span>
    {v.offered ? <Button size="sm" onClick={() => setSure(v)}>Take the job</Button> : <Button size="sm" variant="secondary" disabled={v.asked || apply.isPending} onClick={() => apply.mutate(v)}>{v.asked ? 'Turned down' : 'Apply'}</Button>}</li>)}</ul> : <Empty>Every club has a manager at the moment. Clubs let managers go when results stay below what the board expects.</Empty>}</Panel>}</Load>
    <Dialog open={sure !== null} onOpenChange={o => !o && setSure(null)}><DialogContent><DialogHeader><DialogTitle>Leave {c.club} for {sure?.club}?</DialogTitle></DialogHeader><p className="text-sm text-muted-foreground">Your open transfer talks, set pieces and training plans at {c.club} end today. Your new squad has to learn your ideas from the start.</p><div className="flex justify-end gap-2"><Button variant="secondary" onClick={() => setSure(null)}>Stay</Button><Button disabled={accept.isPending} onClick={() => sure && accept.mutate(sure)}>Take the job</Button></div></DialogContent></Dialog></>
}

function Managers() {
  const c = useClub(), q = useApi<ManagerProfile[]>(`/careers/${c.id}/managers`), [text, setText] = useState(''), [open, setOpen] = useState<ManagerProfile | null>(null)
  const rows = useMemo(() => (q.data ?? []).filter(m => (m.name + ' ' + (m.club ?? '')).toLowerCase().includes(text.trim().toLowerCase())), [q.data, text])
  const cols = useMemo<Col<ManagerProfile>[]>(() => [
    { id: 'name', head: 'Manager', value: m => m.name, ascending: true, cell: m => <button type="button" className="text-left font-medium hover:text-primary" onClick={() => setOpen(m)}>{m.name}</button> }, { id: 'club', head: 'Club', value: m => m.club ?? '', ascending: true, cell: m => (m.clubId ? <ClubLink id={m.clubId}>{m.club}</ClubLink> : <span className="text-muted-foreground">None</span>) },
    { id: 'age', head: 'Age', value: m => m.age, align: 'right' }, { id: 'rep', head: 'Reputation', value: m => m.reputation, align: 'right', cell: m => <span className="num text-[16px] font-semibold">{Math.round(m.reputation)}</span> },
    { id: 'pos', head: 'Position', value: m => m.position, cell: m => <span className={boardTone(m.position)}>{m.position}</span> }, { id: 'style', head: 'Style', value: m => m.style[0] ?? '', ascending: true, cell: m => <span className="text-muted-foreground">{m.style[0]}</span> }], [])
  return <><Panel flush title="Managers in this world" action={<label className="relative"><span className="sr-only">Search managers</span><Search className="absolute left-2 top-1.5 size-4 text-muted-foreground" /><Input className="h-7 w-56 pl-8" placeholder="Name or club" value={text} onChange={e => setText(e.target.value)} /></label>}><Load q={q}>{() => rows.length ? <div className="max-h-[calc(100dvh-210px)] overflow-auto"><DataTable rows={rows} cols={cols} rowKey={m => m.id} sort={{ id: 'rep', desc: true }} caption="Managers" /></div> : <Empty>No manager matches this search.</Empty>}</Load></Panel>
    <p className="text-xs text-muted-foreground">The managers are invented. They do not stand for the real people in charge of these clubs.</p>
    <Dialog open={open !== null} onOpenChange={o => !o && setOpen(null)}><DialogContent>{open && <Profile m={open} />}</DialogContent></Dialog></>
}

function Profile({ m }: { m: ManagerProfile }) {
  const c = useClub()
  return <><DialogHeader><DialogTitle>{m.name}</DialogTitle></DialogHeader><p className="-mt-2 text-sm text-muted-foreground">{m.age} years, {m.country}{m.club && <>, at {m.club} since {date(m.since!)}</>}</p>
    <ul className="flex flex-col gap-1 text-sm">{m.style.map(s => <li key={s}>{s}</li>)}</ul>
    <h3 className="border-t border-line pt-3 text-lg font-semibold">Career</h3><Load q={useApi<ManagerSpell[]>(`/careers/${c.id}/managers/${m.id}/history`)}>{h => h.length ? <ul className="max-h-72 overflow-y-auto text-sm">{h.map((s, i) => <li key={i} className="border-b border-line/60 py-1.5 last:border-0"><span className="flex justify-between gap-3"><b className="font-medium">{s.club}</b><span className="text-xs text-muted-foreground">{date(s.since)} to {s.until ? date(s.until) : 'today'}</span></span>{(s.reason || s.note) && <span className="text-xs text-muted-foreground">{[s.reason && words(s.reason), s.note].filter(Boolean).join('. ')}</span>}</li>)}</ul> : <p className="text-sm text-muted-foreground">No earlier clubs in this world.</p>}</Load></>
}

function Trends() {
  const c = useClub()
  return <Load q={useApi<Trend[]>(`/careers/${c.id}/trends`)}>{ts => ts.length ? <div className="grid items-start gap-3 lg:grid-cols-2">{Object.entries(Object.groupBy(ts, t => t.seasonYear)).sort((a, b) => Number(b[0]) - Number(a[0])).map(([y, rows]) => <Panel key={y} flush title={`Season ${y}/${String(Number(y) + 1).slice(2)}`}><table className="w-full text-sm"><thead className="text-xs text-muted-foreground"><tr className="border-b border-line [&>th]:h-8 [&>th]:px-3 [&>th]:text-right [&>th]:font-medium"><th className="!text-left">Style</th><th>Managers</th><th title="Points won compared with what the squads promised">Success</th></tr></thead>
    <tbody>{rows!.map(t => <tr key={t.philosophy} className="border-b border-line/60 last:border-0 [&>td]:h-9 [&>td]:px-3 [&>td]:text-right"><td className="!text-left font-medium">{words(t.philosophy)}</td><td>{t.managers}</td><td className={cn('num text-[16px] font-semibold', t.success > .01 ? 'text-good' : t.success < -.01 ? 'text-bad' : '')}>{signed(t.success, 2)}</td></tr>)}</tbody></table></Panel>)}</div> : <Panel><Empty>Trends appear after the first full season. Managers then copy what worked for others.</Empty></Panel>}</Load>
}
