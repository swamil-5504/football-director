import { useMutation } from '@tanstack/react-query'
import { useState } from 'react'
import { toast } from 'sonner'

import { useClub } from '@/components/fixture'
import { ClubLink } from '@/components/football'
import { Empty, Load, Panel, Segmented } from '@/components/ui-kit'
import { Button } from '@/components/ui/button'
import { call, post, queryClient, useApi, worldChanged } from '@/lib/api'
import { shortDate, words } from '@/lib/format'
import { usePress } from '@/lib/press'
import type { Conference, Journalist, Supporters } from '@/types/api'

const TONES = ['CALM', 'HONEST', 'MOTIVATIONAL', 'DIPLOMATIC', 'DEFENSIVE', 'CRITICAL'] as const
type Tone = (typeof TONES)[number]

export default function Media() {
  const c = useClub()
  return <div className="flex flex-col gap-3"><h1 className="text-3xl font-bold">Press and supporters</h1><div className="grid items-start gap-3 xl:grid-cols-[minmax(0,1.5fr)_minmax(0,1fr)]">
    <div className="flex flex-col gap-3"><Load q={usePress(c.id)}>{p => (p ? <Room key={p.id} p={p} /> : <Panel title="Press conference"><Empty>No press conference is due. The press comes before important matches and after matches worth talking about.</Empty></Panel>)}</Load><Writers /></div><Fans /></div></div>
}

function Room({ p }: { p: Conference }) {
  const c = useClub(), [said, setSaid] = useState<Record<number, Tone>>({}), done = p.answers?.length ? p.answers : null
  const send = useMutation({ mutationFn: () => post<Conference>(`/careers/${c.id}/press/${p.id}`, { answers: Object.entries(said).map(([n, tone]) => ({ number: Number(n), tone })) }), onSuccess: async r => { await worldChanged(); queryClient.setQueryData([`/careers/${c.id}/press`], r) }, onError: e => toast.error(e.message) })
  const open = p.questions.length - Object.keys(said).length
  return <Panel flush title={p.stage === 'BEFORE' ? 'Press conference before the match' : 'Press conference after the match'} action={<span className="text-xs text-muted-foreground">{shortDate(p.day)}</span>}>
    <ol>{p.questions.map(q => { const a = done?.find(x => x.number === q.number); return <li key={q.number} className="border-b border-line/60 px-4 py-3"><p className="text-xs text-muted-foreground">{q.journalist}, {q.publication}</p><p className="mt-0.5 max-w-[70ch] text-[17px] font-medium leading-snug">{q.text}</p>
      {done ? <p className="mt-2 text-sm">{a ? <><b className="font-semibold">{words(a.tone)}.</b> <span className="text-muted-foreground">{a.reaction}</span></> : <span className="text-muted-foreground">You did not answer.</span>}</p>
        : <div className="mt-2"><Segmented<Tone | ''> label={`Tone of your answer to ${q.journalist}`} value={said[q.number] ?? ''} onChange={v => v && setSaid({ ...said, [q.number]: v })} options={TONES.map(t => ({ value: t, label: words(t) }))} /></div>}</li> })}</ol>
    {!done && <div className="flex items-center justify-between gap-3 px-4 py-3"><p className="text-xs text-muted-foreground">Your tone reaches the squad, the supporters, the board and the journalists.{open > 0 && ` ${open} ${open === 1 ? 'question' : 'questions'} without an answer.`}</p><Button disabled={send.isPending || !Object.keys(said).length} onClick={() => send.mutate()}>{open ? 'Finish early' : 'Give these answers'}</Button></div>}</Panel>
}

function Fans() {
  const c = useClub(), path = `/careers/${c.id}/supporters`, [price, setPrice] = useState<number | null>(null)
  const save = useMutation({ mutationFn: (level: number) => call<Supporters>('PUT', `${path}/ticket`, { level }), onSuccess: r => { queryClient.setQueryData([path], r); setPrice(null); toast.success('Ticket price set') }, onError: e => toast.error(e.message) })
  return <Load q={useApi<Supporters>(path)}>{s => { const now = Math.round(s.ticket * 100), v = price ?? now; return <div className="flex flex-col gap-3">
    <Panel title="Supporters"><dl className="grid grid-cols-2 gap-3 text-sm [&_dt]:text-xs [&_dt]:text-muted-foreground"><div><dt>Mood</dt><dd className="num text-2xl font-semibold">{s.mood}</dd></div><div><dt>About you</dt><dd className="num text-2xl font-semibold">{s.manager}</dd></div></dl>{s.reasons.length > 0 && <ul className="mt-3 flex flex-col gap-1.5 border-t border-line pt-3 text-sm">{s.reasons.map(r => <li key={r}>{r}</li>)}</ul>}</Panel>
    <Panel title="Ticket price"><label className="block text-sm"><span className="flex items-baseline justify-between"><span>Compared with the usual price</span><b className="num text-2xl">{v}%</b></span><input type="range" min={70} max={150} step={5} value={v} onChange={e => setPrice(Number(e.target.value))} className="mt-2 w-full accent-primary" /></label><div className="mt-2 flex items-center justify-between gap-3"><p className="text-xs text-muted-foreground">Dearer tickets bring more money per seat, but fewer and less patient supporters.</p><Button size="sm" disabled={v === now || save.isPending} onClick={() => save.mutate(v / 100)}>Set price</Button></div></Panel>
    <Panel title="Rivals" flush>{s.rivals.length ? <ul>{s.rivals.map(r => <li key={r.clubId} className="flex items-center justify-between gap-3 border-b border-line/60 px-3 py-2 text-sm last:border-0"><span><ClubLink id={r.clubId} className="font-medium">{r.club}</ClubLink><span className="block text-xs text-muted-foreground">{r.name}</span></span><span className="h-1.5 w-24 bg-input/50" role="img" aria-label={`Intensity ${Math.round(r.strength * 100)} of 100`}><span className="block h-full bg-bad" style={{ width: `${100 * r.strength}%` }} /></span></li>)}</ul> : <Empty>No fierce rivalry is recorded for this club.</Empty>}</Panel></div> }}</Load>
}

function Writers() {
  const c = useClub()
  return <Load q={useApi<Journalist[]>(`/careers/${c.id}/journalists`)}>{js => <Panel flush title="Journalists"><table className="w-full text-sm"><thead className="text-xs text-muted-foreground"><tr className="border-b border-line [&>th]:h-8 [&>th]:px-3 [&>th]:text-left [&>th]:font-medium"><th>Name</th><th>Writes for</th><th>Manner</th><th>Follows</th><th>Towards you</th></tr></thead>
    <tbody>{js.map(j => <tr key={j.id} className="border-b border-line/60 last:border-0 [&>td]:h-9 [&>td]:px-3"><td className="font-medium">{j.name}</td><td>{j.publication}</td><td className="text-muted-foreground">{words(j.manner)}</td><td className="text-muted-foreground">{j.follows ?? 'The whole league'}</td><td className={j.relation === 'Friendly' ? 'text-good' : j.relation === 'Hostile' ? 'text-bad' : ''}>{j.relation}</td></tr>)}</tbody></table><p className="px-3 py-2 text-xs text-muted-foreground">Journalists and publications are invented.</p></Panel>}</Load>
}
