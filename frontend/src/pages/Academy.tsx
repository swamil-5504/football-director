import { useMutation } from '@tanstack/react-query'
import { useMemo, useState } from 'react'
import { toast } from 'sonner'

import { DataTable, type Col } from '@/components/data-table'
import { useClub } from '@/components/fixture'
import { levelColor, Pos } from '@/components/football'
import { Empty, Load, Panel, Segmented } from '@/components/ui-kit'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Money } from '@/features/market/forms'
import { call, post, useApi, worldChanged } from '@/lib/api'
import { date, money, words } from '@/lib/format'
import { cn } from '@/lib/utils'
import type { AcademyView, Prospect } from '@/types/api'

export default function Academy() {
  const c = useClub()
  return <div className="flex flex-col gap-3"><h1 className="text-3xl font-bold">Academy</h1><Load q={useApi<AcademyView>(`/careers/${c.id}/academy`)}>{a => <Body a={a} />}</Load></div>
}

const fail = (e: Error) => { toast.error(e.message) }

function Body({ a }: { a: AcademyView }) {
  const c = useClub(), [picked, setPicked] = useState<number | null>(null), [ask, setAsk] = useState<'contract' | 'release' | 'extension' | null>(null)
  const p = a.prospects.find(x => x.id === picked) ?? [...a.prospects].sort((x, y) => y.potential - x.potential)[0]
  const assistant = useMutation({ mutationFn: (on: boolean) => call('PUT', `/careers/${c.id}/academy`, { assistant: on }), onSuccess: worldChanged, onError: fail })
  const extend = useMutation({ mutationFn: () => post(`/careers/${c.id}/academy/extension`), onSuccess: async () => { await worldChanged(); toast.success('Building work on the academy has begun'); setAsk(null) }, onError: fail })
  const cols = useMemo<Col<Prospect>[]>(() => [
    { id: 'name', head: 'Name', value: x => x.name, ascending: true, cell: x => <button type="button" className="font-medium hover:underline" onClick={() => setPicked(x.id)}>{x.name}</button> }, { id: 'pos', head: 'Position', value: x => x.position, ascending: true, cell: x => <Pos value={x.position} /> },
    { id: 'age', head: 'Age', value: x => x.age, align: 'right' }, { id: 'nat', head: 'Country', value: x => x.nationality, ascending: true }, { id: 'ability', head: 'Ability', value: x => x.ability, align: 'right', cell: x => <b className="num text-[17px]" style={{ color: levelColor(x.ability) }}>{Math.round(x.ability)}</b> },
    { id: 'potential', head: 'Potential', title: "The coaches' judgement", value: x => x.potential, align: 'right', cell: x => <b className="num text-[17px]" style={{ color: levelColor(x.potential) }}>{Math.round(x.potential)}</b> },
    { id: 'contract', head: 'Contract', value: x => x.contractUntil ?? '', ascending: true, cell: x => (x.contractUntil ? date(x.contractUntil) : <span className="text-muted-foreground">{x.leavesOn ? `Leaves ${date(x.leavesOn)}` : 'None yet'}</span>) }], [])
  return <div className="grid items-start gap-3 xl:grid-cols-[minmax(0,1fr)_380px]"><div className="flex min-w-0 flex-col gap-3">
    <Panel flush title="Prospects" action={<label className="flex cursor-pointer items-center gap-2 text-xs"><input type="checkbox" className="accent-[var(--primary)]" checked={a.assistant} disabled={assistant.isPending} onChange={e => assistant.mutate(e.target.checked)} />The youth coach signs promising players each spring</label>}>
      {a.prospects.length ? <div className="overflow-x-auto"><DataTable rows={a.prospects} cols={cols} rowKey={x => x.id} sort={{ id: 'potential', desc: true }} rowClass={x => (x.id === p?.id ? 'bg-primary/10' : undefined)} caption="Academy prospects" /></div> : <Empty>No prospects at the moment. The next group arrives on {date(a.nextIntake)}.</Empty>}</Panel>
    <Panel title="The academy"><div className="grid gap-5 sm:grid-cols-2">{([['Facilities', a.level], ['Coaching', a.coaching]] as const).map(([l, v]) => <div key={l} className="text-sm"><span className="flex items-baseline justify-between"><b className="font-medium">{l}</b><span className="num text-[18px] font-semibold">{Math.round(100 * v)}</span></span>
      <span className="relative mt-1 block h-1.5 bg-input/50"><span className="block h-full bg-primary" style={{ width: `${100 * v}%` }} />{l === 'Facilities' && <span className="absolute -top-0.5 h-2.5 w-0.5 bg-foreground" style={{ left: `${100 * a.usual}%` }} />}</span></div>)}</div>
      <p className="mt-2 text-xs text-muted-foreground">The line marks what clubs of your standing usually have. Better facilities bring stronger groups. Coaching decides how fast they improve.</p>
      <div className="mt-3 flex flex-wrap items-center justify-between gap-3 border-t border-line pt-3 text-sm"><span>Next group: <b>{date(a.nextIntake)}</b></span>
        {a.extensionReady ? <span>Extension ready: <b>{date(a.extensionReady)}</b></span> : a.extensionCost === null ? <span className="text-muted-foreground">The academy cannot get any bigger.</span> : <Button variant="secondary" onClick={() => setAsk('extension')}>Extend for {money(a.extensionCost)}</Button>}</div></Panel></div>
    {p && <Profile p={p} act={setAsk} />}
    <Dialog open={ask !== null} onOpenChange={o => !o && setAsk(null)}><DialogContent>
      {ask === 'extension' && <><DialogHeader><DialogTitle>Extend the academy?</DialogTitle><DialogDescription>The club pays {money(a.extensionCost ?? 0)} today. The work takes time, and stronger groups come only after it is finished.</DialogDescription></DialogHeader><div className="flex justify-end gap-2"><Button variant="secondary" onClick={() => setAsk(null)}>Not now</Button><Button disabled={extend.isPending} onClick={() => extend.mutate()}>Extend</Button></div></>}
      {ask === 'contract' && p && <Contract key={p.id} p={p} close={() => setAsk(null)} />}{ask === 'release' && p && <Release p={p} close={() => { setAsk(null); setPicked(null) }} />}</DialogContent></Dialog></div>
}

function Profile({ p, act }: { p: Prospect; act: (a: 'contract' | 'release') => void }) {
  const c = useClub(), up = useMutation({ mutationFn: () => post<{ playerId: number }>(`/careers/${c.id}/academy/${p.id}/promotion`), onSuccess: async () => { await worldChanged(); toast.success(`${p.name} joins the first team`) }, onError: fail })
  return <Panel title={p.name} action={<Pos value={p.position} />}><p className="text-sm text-muted-foreground">{p.age} years, {p.nationality}, {words(p.foot).toLowerCase()} foot{p.height ? `, ${p.height} cm` : ''}</p>
    <div className="my-3 grid grid-cols-2 border-y border-line py-2 text-center">{([['Ability now', p.ability], ['Potential', p.potential]] as const).map(([l, v]) => <div key={l}><b className="num block text-3xl" style={{ color: levelColor(v) }}>{Math.round(v)}</b><span className="text-xs text-muted-foreground">{l}</span></div>)}</div>
    {p.advice && <p className="mb-3 text-sm">{p.advice}</p>}
    <ul className="grid grid-cols-2 gap-x-5 text-[13px]">{Object.entries(p.attributes).filter(([, v]) => v !== null).sort((a, b) => b[1] - a[1]).slice(0, 14).map(([k, v]) => <li key={k} className="flex items-baseline justify-between border-b border-line/50 py-0.5"><span className="text-muted-foreground">{words(k)}</span><b className="num text-[15px]" style={{ color: levelColor(v) }}>{Math.round(v)}</b></li>)}</ul>
    <p className="mt-2 text-xs text-muted-foreground">Best attributes. Potential is what the coaches expect. They can be wrong.</p>
    <div className="mt-3 flex flex-wrap gap-2">{p.contractUntil ? <Button disabled={up.isPending} onClick={() => up.mutate()}>Move to first team</Button> : <Button disabled={p.age < 16} title={p.age < 16 ? 'Contracts are possible from the age of 16' : undefined} onClick={() => act('contract')}>Offer contract</Button>}<Button variant="ghost" className={cn('text-bad')} onClick={() => act('release')}>Release</Button></div></Panel>
}

function Contract({ p, close }: { p: Prospect; close: () => void }) {
  const c = useClub(), [wage, setWage] = useState(p.wage), [years, setYears] = useState(2)
  const send = useMutation({ mutationFn: () => post<{ accepted: boolean; wage: number; reason: string }>(`/careers/${c.id}/academy/${p.id}/contract`, { wage, years }), onSuccess: async a => { if (!a.accepted) { setWage(a.wage); return } await worldChanged(); toast.success(`${p.name} signs a contract`); close() }, onError: fail })
  return <><DialogHeader><DialogTitle>First contract for {p.name}</DialogTitle><DialogDescription>{p.name} asks for about {money(p.wage)} a week.</DialogDescription></DialogHeader>
    {send.data && !send.data.accepted && <p role="status" className="text-sm text-warn">{send.data.reason} The form now shows {money(send.data.wage)} a week.</p>}
    <form className="grid grid-cols-2 items-end gap-3" onSubmit={e => { e.preventDefault(); send.mutate() }}><Money label="Weekly wage" value={wage} step={50} onChange={setWage} /><div className="text-sm"><span className="mb-1 block">Years</span><Segmented label="Years" value={years} onChange={setYears} options={[1, 2, 3].map(v => ({ value: v, label: v }))} /></div><Button className="col-span-2" disabled={send.isPending}>Make this offer</Button></form></>
}

function Release({ p, close }: { p: Prospect; close: () => void }) {
  const c = useClub(), go = useMutation({ mutationFn: () => call('DELETE', `/careers/${c.id}/academy/${p.id}`), onSuccess: async () => { await worldChanged(); toast(`${p.name} has left the academy`); close() }, onError: fail })
  return <><DialogHeader><DialogTitle>Release {p.name}?</DialogTitle><DialogDescription>{p.contractUntil ? 'The club pays a settlement for the contract. ' : ''}You cannot take this back.</DialogDescription></DialogHeader><div className="flex justify-end gap-2"><Button variant="secondary" onClick={close}>Keep</Button><Button variant="destructive" disabled={go.isPending} onClick={() => go.mutate()}>Release</Button></div></>
}
