import { useMutation } from '@tanstack/react-query'
import { Lightbulb } from 'lucide-react'
import { useMemo, useState } from 'react'
import { toast } from 'sonner'

import { DataTable, type Col } from '@/components/data-table'
import { useClub } from '@/components/fixture'
import { Empty, Load, Panel, Segmented } from '@/components/ui-kit'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Money } from '@/features/market/forms'
import { selectClass } from '@/features/tactics/SlotEditor'
import { call, post, useApi, worldChanged } from '@/lib/api'
import { date, money, words } from '@/lib/format'
import { cn } from '@/lib/utils'
import type { StaffAnswer, StaffPerson, StaffView } from '@/types/api'

const DAY = 86_400_000
/** Weeks still owed when a contract ends today; the club pays half a year at most. */
export const weeksOwed = (today: string, until: string) => Math.min(26, Math.max(0, Math.ceil((Date.parse(until) - Date.parse(today)) / DAY / 7)))
const best = (p: StaffPerson) => Object.entries(p.skills).sort((a, b) => b[1] - a[1]).slice(0, 3)
const base: Col<StaffPerson>[] = [
  { id: 'name', head: 'Name', value: p => p.name, ascending: true, cell: p => <span className="font-medium">{p.name}</span> }, { id: 'job', head: 'Job', value: p => p.job, ascending: true },
  { id: 'age', head: 'Age', value: p => p.age, align: 'right' }, { id: 'level', head: 'Level', value: p => p.level, align: 'right', cell: p => <b className="num text-[17px]">{p.level}</b> },
  { id: 'skills', head: 'Best at', value: p => best(p)[0]?.[1] ?? 0, cell: p => <span className="text-xs text-muted-foreground">{best(p).map(([k, v]) => `${words(k)} ${v}`).join(', ')}</span> },
]

export default function StaffPage() {
  const c = useClub()
  return <div className="flex flex-col gap-3"><h1 className="text-3xl font-bold">Staff</h1><Load q={useApi<StaffView>(`/careers/${c.id}/staff`)}>{s => <Body s={s} />}</Load></div>
}

function Body({ s }: { s: StaffView }) {
  const [talk, setTalk] = useState<StaffPerson | null>(null), [leave, setLeave] = useState<StaffPerson | null>(null), [role, setRole] = useState('')
  const full = useMemo(() => new Set(s.places.filter(p => p.taken >= p.places).map(p => p.role)), [s.places])
  const mine = useMemo<Col<StaffPerson>[]>(() => [...base, { id: 'wage', head: 'Weekly wage', value: p => p.wage, align: 'right', cell: p => money(p.wage) }, { id: 'until', head: 'Contract', value: p => p.contractUntil, ascending: true, cell: p => (p.contractUntil ? date(p.contractUntil) : '') },
    { id: 'act', head: '', value: () => 0, align: 'right', cell: p => <span className="flex justify-end gap-1"><Button size="sm" variant="secondary" onClick={() => setTalk(p)}>New contract</Button><Button size="sm" variant="ghost" onClick={() => setLeave(p)}>Let go</Button></span> }], [])
  const free = useMemo<Col<StaffPerson>[]>(() => [...base, { id: 'wage', head: 'Usual wage', value: p => p.wage, align: 'right', cell: p => money(p.wage) },
    { id: 'act', head: '', value: () => 0, align: 'right', cell: p => <Button size="sm" variant="secondary" disabled={full.has(p.role)} title={full.has(p.role) ? 'There is no free place for this job' : undefined} onClick={() => setTalk(p)}>Offer job</Button> }], [full])
  const rows = useMemo(() => s.available.filter(p => !role || p.role === role), [s.available, role])
  return <>
    {s.advice && <p className="flex items-center gap-2.5 border border-line bg-card px-3 py-2.5 text-sm"><Lightbulb className="size-4 shrink-0 text-warn" />{s.advice}</p>}
    <div className="grid items-start gap-3 xl:grid-cols-[minmax(0,1fr)_360px]"><div className="flex min-w-0 flex-col gap-3">
      <Panel flush title="Your staff" action={<span className="text-xs text-muted-foreground">{money(s.weeklyWages)} a week</span>}>{s.people.length ? <div className="overflow-x-auto"><DataTable rows={s.people} cols={mine} rowKey={p => p.id} sort={{ id: 'job', desc: false }} caption="Your staff" /></div> : <Empty>Nobody works for you at the moment.</Empty>}</Panel>
      <Panel flush title="Looking for work" action={<select aria-label="Job" className={cn(selectClass, 'h-7 w-auto py-0')} value={role} onChange={e => setRole(e.target.value)}><option value="">All jobs</option>{s.places.map(p => <option key={p.role} value={p.role}>{p.job}</option>)}</select>}>{rows.length ? <div className="max-h-[420px] overflow-auto"><DataTable rows={rows} cols={free} rowKey={p => p.id} sort={{ id: 'level', desc: true }} caption="Available staff" /></div> : <Empty>Nobody with this job is free now. New names appear every month.</Empty>}</Panel></div>
      <div className="flex flex-col gap-3"><Panel title="What they bring"><ul className="flex flex-col gap-3.5">{s.areas.map(a => <li key={a.name} className="text-sm"><span className="flex items-baseline justify-between"><b className="font-medium">{a.name}</b><span className={cn('num text-[17px] font-semibold', a.quality > a.usual + .02 ? 'text-good' : a.quality < a.usual - .02 ? 'text-bad' : '')}>{Math.round(a.quality * 100)}</span></span>
        <span className="relative mt-1 block h-1.5 bg-input/50"><span className="block h-full bg-primary" style={{ width: `${100 * a.quality}%` }} /><span className="absolute -top-0.5 h-2.5 w-0.5 bg-foreground" style={{ left: `${100 * a.usual}%` }} /></span><span className="mt-1 block text-xs text-muted-foreground">{a.effect}</span></li>)}</ul><p className="mt-3 border-t border-line pt-2 text-xs text-muted-foreground">The line marks what clubs of your standing usually have.</p></Panel>
      <Panel title="Places" flush><ul className="text-sm">{s.places.map(p => <li key={p.role} className="flex justify-between border-b border-line/60 px-3 py-1.5 last:border-0"><span>{p.job}</span><span className={cn('num text-[16px] font-semibold', p.taken === 0 && 'text-bad')}>{p.taken} of {p.places}</span></li>)}</ul></Panel></div></div>
    <p className="text-xs text-muted-foreground">Staff members are invented.</p>
    <Dialog open={talk !== null} onOpenChange={o => !o && setTalk(null)}><DialogContent className="sm:max-w-lg">{talk && <Offer key={talk.id} p={talk} close={() => setTalk(null)} />}</DialogContent></Dialog>
    <Dialog open={leave !== null} onOpenChange={o => !o && setLeave(null)}><DialogContent>{leave && <Leave p={leave} close={() => setLeave(null)} />}</DialogContent></Dialog></>
}

function Offer({ p, close }: { p: StaffPerson; close: () => void }) {
  const c = useClub(), mine = p.contractUntil !== null, [wage, setWage] = useState(p.wage), [years, setYears] = useState(2)
  const send = useMutation({ mutationFn: () => post<StaffAnswer>(`/careers/${c.id}/staff/${p.id}/offer`, { wage, years }), onSuccess: async a => { if (a.verdict === 'WANTS_MORE') setWage(a.wage); if (a.verdict !== 'ACCEPT') return; await worldChanged(); toast.success(mine ? `${p.name} signs a new contract` : `${p.name} joins your staff`); close() }, onError: e => toast.error(e.message) })
  return <><DialogHeader><DialogTitle>{mine ? 'New contract for' : 'Offer a job to'} {p.name}</DialogTitle><DialogDescription>{p.job}, {p.age} years, {p.country}</DialogDescription></DialogHeader>
    <ul className="grid grid-cols-3 gap-x-5 gap-y-1.5 border-y border-line py-3 text-sm">{Object.entries(p.skills).map(([k, v]) => <li key={k} className="flex justify-between"><span className="text-muted-foreground">{words(k)}</span><b className="num text-[16px]">{v}</b></li>)}</ul>
    {send.data && send.data.verdict !== 'ACCEPT' && <p role="status" className={cn('text-sm', send.data.verdict === 'REFUSES' ? 'text-bad' : 'text-warn')}>{send.data.reason}{send.data.verdict === 'WANTS_MORE' && ` The form now shows ${money(send.data.wage)} a week.`}</p>}
    <form className="grid grid-cols-2 items-end gap-3" onSubmit={e => { e.preventDefault(); send.mutate() }}><Money label="Weekly wage" value={wage} step={50} onChange={setWage} /><div className="text-sm"><span className="mb-1 block">Years</span><Segmented label="Years" value={years} onChange={setYears} options={[1, 2, 3, 4].map(v => ({ value: v, label: v }))} /></div><Button className="col-span-2" disabled={send.isPending}>Make this offer</Button></form></>
}

function Leave({ p, close }: { p: StaffPerson; close: () => void }) {
  const c = useClub(), weeks = p.contractUntil ? weeksOwed(c.today, p.contractUntil) : 0
  const go = useMutation({ mutationFn: () => call<{ settlement: number }>('DELETE', `/careers/${c.id}/staff/${p.id}`), onSuccess: async r => { await worldChanged(); toast(`${p.name} has left`, { description: `The settlement cost ${money(r.settlement)}.` }); close() }, onError: e => toast.error(e.message) })
  return <><DialogHeader><DialogTitle>Let {p.name} go?</DialogTitle></DialogHeader><p className="text-sm text-muted-foreground">The club pays about {money(weeks * p.wage)} today, which is {weeks} {weeks === 1 ? 'week' : 'weeks'} of wages. The place stays empty until you hire someone.</p><div className="flex justify-end gap-2"><Button variant="secondary" onClick={close}>Keep</Button><Button variant="destructive" disabled={go.isPending} onClick={() => go.mutate()}>Let go</Button></div></>
}
