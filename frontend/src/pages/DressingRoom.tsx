import { useMutation } from '@tanstack/react-query'
import { Handshake, Loader2, MessageSquare, Swords } from 'lucide-react'
import { useMemo, useState } from 'react'
import { toast } from 'sonner'

import { DataTable, type Col } from '@/components/data-table'
import { useClub } from '@/components/fixture'
import { Face, PlayerLink } from '@/components/football'
import { Empty, Load, Panel, Segmented } from '@/components/ui-kit'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { selectClass } from '@/features/tactics/SlotEditor'
import { post, useApi, worldChanged } from '@/lib/api'
import { date, pct, shortDate, words } from '@/lib/format'
import { cn } from '@/lib/utils'
import type { DressingRoom as Room, RoomPlayer } from '@/types/api'

const RANKS = ['TEAM_LEADER', 'HIGHLY_INFLUENTIAL', 'INFLUENTIAL', 'REGULAR', 'ROTATION', 'PROSPECT']
const TOPICS = ['PLAYING_TIME', 'FORM', 'MORALE', 'ROLE', 'TRAINING', 'DISCIPLINE', 'CONTRACT', 'TRANSFER']
interface Answer { response: string; reasons: string[]; mood: string; trust: string }

export function DressingRoom() {
  const c = useClub(), [who, setWho] = useState<RoomPlayer | null>(null)
  return <Load q={useApi<Room>(`/careers/${c.id}/dressing-room`)}>{r => <div className="flex flex-col gap-3">
    <div className="flex flex-wrap items-baseline justify-between gap-x-6"><h1 className="text-3xl font-bold">Dressing room</h1><p className="text-sm text-muted-foreground">Personalities, moods and relationships are invented by the game and say nothing about the real people.</p></div>
    <div className="grid items-start gap-3 xl:grid-cols-[1fr_350px]">
      <div className="flex min-w-0 flex-col gap-3"><Hierarchy r={r} open={setWho} /><Panel title="Playing time and mood" flush><Table r={r} open={setWho} /></Panel></div>
      <div className="flex flex-col gap-3">
        <Panel title="Cohesion" action={<b className="num text-2xl">{pct(r.cohesion.value)}</b>}><dl className="flex flex-col gap-2">{([['Time together', r.cohesion.together], ['Relationships', r.cohesion.relations], ['Knowledge of the tactic', r.cohesion.knowledge], ['Mood of the leaders', r.cohesion.mood]] as const).map(([l, v]) => <div key={l}><div className="flex justify-between text-sm"><dt>{l}</dt><dd className="num text-base font-semibold">{pct(v)}</dd></div><div className="h-1.5 bg-input/60"><div className="h-full bg-good" style={{ width: pct(v) }} /></div></div>)}</dl>{r.cohesion.reasons.length > 0 && <ul className="mt-3 flex flex-col gap-1 text-sm text-muted-foreground">{r.cohesion.reasons.map(x => <li key={x}>{x}</li>)}</ul>}</Panel>
        <Panel title="Relationships" flush>{r.bonds.length ? <ul className="max-h-80 overflow-y-auto">{[...r.bonds].sort((a, b) => Number(a.kind === 'CLOSE_FRIENDS') - Number(b.kind === 'CLOSE_FRIENDS')).map(b => <li key={`${b.a}-${b.b}`} className="flex items-center gap-2 border-b border-line/60 px-3 py-1.5 text-sm">{b.kind === 'CLOSE_FRIENDS' ? <Handshake className="size-4 shrink-0 text-good" /> : <Swords className="size-4 shrink-0 text-bad" />}<span className="min-w-0"><PlayerLink id={b.a}>{b.nameA}</PlayerLink> and <PlayerLink id={b.b}>{b.nameB}</PlayerLink></span><span className="ml-auto shrink-0 text-xs text-muted-foreground">{words(b.kind)}</span></li>)}</ul> : <Empty>No strong friendships or tensions yet.</Empty>}</Panel>
        <Panel title="What has happened" flush>{r.events.length ? <ul className="max-h-96 overflow-y-auto">{r.events.map(e => <li key={e.id} className="border-b border-line/60 px-3 py-2"><p className="flex justify-between gap-2"><b className="num text-[16px] leading-snug">{e.title}</b><span className="shrink-0 text-xs text-muted-foreground">{shortDate(e.day)}</span></p><p className="text-[13px] text-muted-foreground">{e.body}</p></li>)}</ul> : <Empty>All quiet so far.</Empty>}</Panel>
      </div>
    </div>
    <Dialog open={who !== null} onOpenChange={o => !o && setWho(null)}><DialogContent className="sm:max-w-[600px]">{who && <TalkTo key={who.id} p={who} />}</DialogContent></Dialog>
  </div>}</Load>
}

function Hierarchy({ r, open }: { r: Room; open: (p: RoomPlayer) => void }) {
  return <Panel title="Influence" flush><div>{RANKS.slice(0, 3).map((k, i) => { const ps = r.players.filter(p => p.rank === k); return ps.length > 0 && <div key={k} className="flex flex-wrap items-center gap-2 border-b border-line/60 px-3 py-2.5"><h3 className="w-36 text-[15px] font-semibold text-muted-foreground">{k === 'TEAM_LEADER' ? 'Team leaders' : words(k)}</h3>{ps.map(p => <button key={p.id} type="button" onClick={() => open(p)} className="flex items-center gap-2 border border-line bg-raise pr-3 text-left hover:border-primary" ><Face id={p.id} name={p.name} size={i === 0 ? 46 : 34} className="rounded-none" /><span className="leading-tight"><span className="block text-sm font-medium">{p.name}</span><span className="text-xs text-muted-foreground">{words(p.mood)}</span></span></button>)}</div> })}</div></Panel>
}

function Table({ r, open }: { r: Room; open: (p: RoomPlayer) => void }) {
  const cols = useMemo((): Col<RoomPlayer>[] => [
    { id: 'name', head: 'Player', value: p => p.name, ascending: true, cell: p => <span className="flex items-center gap-2.5"><Face id={p.id} name={p.name} size={26} /><PlayerLink id={p.id} className="font-medium">{p.name}</PlayerLink>{p.captain && <span title="Captain" className="num rounded-full bg-warn px-1.5 text-xs font-bold text-background">C<span className="sr-only">aptain</span></span>}</span> },
    { id: 'rank', head: 'Standing', value: p => RANKS.indexOf(p.rank), ascending: true, cell: p => words(p.rank) }, { id: 'expects', head: 'Expects to be', value: p => p.expectedShare, cell: p => words(p.expects) },
    { id: 'time', head: 'Plays / expects', title: 'Share of minutes played and expected', value: p => p.actualShare - p.expectedShare, ascending: true, cell: p => <span className="relative inline-block h-4 w-32 bg-input/50 align-middle" title={`Plays ${pct(p.actualShare)}, expects ${pct(p.expectedShare)}`}><span className={cn('block h-full', p.actualShare < p.expectedShare - 0.15 ? 'bg-bad/70' : 'bg-good/60')} style={{ width: pct(Math.min(1, p.actualShare)) }} /><span className="absolute -top-0.5 h-5 w-0.5 bg-foreground" style={{ left: pct(p.expectedShare) }} /></span> },
    { id: 'mood', head: 'Mood', value: p => p.morale, cell: p => words(p.mood) }, { id: 'trust', head: 'Trust in you', value: p => p.trust, ascending: true, cell: p => words(p.trust) },
    { id: 'promise', head: 'Promise', value: p => p.promisedBy, ascending: true, cell: p => (p.promisedBy ? <span className="text-warn">{pct(p.promisedShare ?? 0)} by {date(p.promisedBy)}</span> : '') },
    { id: 'talk', head: 'Talk', value: () => 0, cell: p => <Button size="sm" variant="ghost" aria-label={`Talk to ${p.name}`} onClick={() => open(p)}><MessageSquare /></Button> }], [open])
  return <DataTable rows={r.players} cols={cols} rowKey={p => p.id} sort={{ id: 'rank', desc: false }} caption="Mood and playing time" />
}

function TalkTo({ p }: { p: RoomPlayer }) {
  const c = useClub(), [topic, setTopic] = useState('PLAYING_TIME'), [tone, setTone] = useState('HONEST'), tones = ['SUPPORTIVE', 'HONEST', 'FIRM', ...(topic === 'PLAYING_TIME' ? ['PROMISE'] : [])]
  const talk = useMutation({ mutationFn: () => post<Answer>(`/careers/${c.id}/dressing-room/talks`, { playerId: p.id, topic, tone }), onSuccess: () => void worldChanged(), onError: e => toast.error(e.message) }), a = talk.data
  return <><DialogHeader><DialogTitle className="flex items-center gap-3 text-2xl"><Face id={p.id} name={p.name} size={52} />{p.name}</DialogTitle><DialogDescription>{p.assessment.join('. ')}</DialogDescription></DialogHeader>
    {a ? <div><blockquote className="border-l-4 border-primary bg-card px-4 py-3 text-lg">{a.response}</blockquote><ul className="mt-3 list-disc pl-5 text-sm text-muted-foreground">{a.reasons.map(x => <li key={x}>{x}</li>)}</ul><p className="mt-3 text-sm">Mood: <b>{words(a.mood)}</b>. Trust in you: <b>{words(a.trust)}</b>.</p></div>
      : <div className="flex flex-col gap-3"><label className="text-sm">Subject<select className={cn(selectClass, 'mt-1')} value={topic} onChange={e => { setTopic(e.target.value); if (tone === 'PROMISE') setTone('HONEST') }}>{TOPICS.map(t => <option key={t} value={t}>{words(t)}</option>)}</select></label><div><p className="mb-1 text-sm">Your approach</p><Segmented label="Approach" value={tone} onChange={setTone} options={tones.map(t => ({ value: t, label: t === 'PROMISE' ? 'Promise more minutes' : words(t) }))} /></div>{tone === 'PROMISE' && <p className="text-sm text-warn">Breaking a promise costs trust, and others will hear about it.</p>}<Button disabled={talk.isPending} onClick={() => talk.mutate()}>{talk.isPending ? <Loader2 className="animate-spin" /> : <MessageSquare />}Start conversation</Button></div>}</>
}
