import { useMutation } from '@tanstack/react-query'
import { ArrowDown, ArrowUp, Plus, Save, Trash2, X } from 'lucide-react'
import { useState } from 'react'
import { Link } from 'react-router'
import { toast } from 'sonner'

import { useClub } from '@/components/fixture'
import { Face } from '@/components/football'
import { Pitch } from '@/components/pitch'
import { Load, Panel, Segmented } from '@/components/ui-kit'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { selectClass } from '@/features/tactics/SlotEditor'
import { call, queryClient, useApi } from '@/lib/api'
import { pct, surname } from '@/lib/format'
import { cn } from '@/lib/utils'
import type { Routine, SetPiecePlan, Squad, SquadPlayer, TacticView } from '@/types/api'

const PLAYS: Record<string, [string, string]> = {
  NEAR_POST: ['Near post', 'Runners attack the ball in front of the first defender.'], FAR_POST: ['Far post', 'A longer delivery over the crowd.'], CENTRAL: ['Middle of the box', 'Many bodies around the penalty spot.'],
  EDGE_OF_BOX: ['Edge of the box', 'Pulled back for a shot from distance.'], SHORT: ['Played short', 'Keeps the ball and changes the angle of the cross.'],
  DIRECT: ['Shot at goal', 'The taker shoots.'], DUMMY: ['Dummy run, then shot', 'One player runs over the ball before the shot.'],
}
const JOBS: Record<string, string> = { NEAR_RUN: 'Run to the near post', FAR_RUN: 'Run to the far post', CENTRAL_RUN: 'Attack the middle', BLOCK: 'Block a marker', EDGE: 'Wait at the edge', SHORT_OPTION: 'Offer a short pass', STAY_BACK: 'Stay back' }
/** Where the engine puts each job for a set piece from the lower side. */
const SPOT: Record<string, [number, number]> = { NEAR_RUN: [99, 40], FAR_RUN: [98.5, 27], CENTRAL_RUN: [95, 34], BLOCK: [101.5, 34], EDGE: [86.5, 34], SHORT_OPTION: [95, 56], STAY_BACK: [58, 34] }
type Kind = 'corners' | 'freeKicks'

export default function SetPieces() {
  const c = useClub(), plan = useApi<SetPiecePlan>(`/careers/${c.id}/set-pieces`), squad = useApi<Squad>(`/careers/${c.id}/squad`), tactics = useApi<TacticView[]>(`/careers/${c.id}/tactics`)
  return <Load q={plan}>{p => <Load q={squad}>{s => <Load q={tactics}>{t => <Editor key={JSON.stringify(p)} plan={p} squad={s} tactic={t.find(x => x.active) ?? t[0]} />}</Load>}</Load>}</Load>
}

function Editor({ plan, squad, tactic }: { plan: SetPiecePlan; squad: Squad; tactic: TacticView }) {
  const c = useClub(), path = `/careers/${c.id}/set-pieces`, [d, setD] = useState(plan), [kind, setKind] = useState<Kind>('corners'), [at, setAt] = useState(0)
  const dirty = JSON.stringify(d) !== JSON.stringify(plan), list = d[kind], r = list[Math.min(at, list.length - 1)] as Routine | undefined, i = r ? list.indexOf(r) : 0
  const byId = new Map(squad.players.map(p => [p.id, p])), name = (slot: number) => { const p = byId.get(tactic.starters[slot] ?? -1); return p ? surname(p.name) : `Place ${slot + 1}` }
  const save = useMutation({ mutationFn: () => call<SetPiecePlan>('PUT', path, d), onSuccess: v => { queryClient.setQueryData([path], v); toast.success('Set pieces saved') }, onError: e => toast.error(e.message) })
  const edit = (x: Partial<Routine>) => setD(p => ({ ...p, [kind]: p[kind].map((q, k) => (k === i ? { ...q, ...x } : q)) }))
  const manual = !!r && Object.keys(r.jobs).length > 0, back = r ? Object.values(r.jobs).filter(j => j === 'STAY_BACK').length : 0
  // Routines without jobs are filled on matchday; a manual one starts from a normal spread of the ten outfield places.
  const start = () => edit({ jobs: Object.fromEntries(['STAY_BACK', 'NEAR_RUN', 'FAR_RUN', 'STAY_BACK', 'EDGE', 'CENTRAL_RUN', 'BLOCK', 'CENTRAL_RUN', 'CENTRAL_RUN', 'NEAR_RUN'].map((j, k) => [String(k + 1), j])) })
  return (
    <div className="flex flex-col gap-3">
      <div className="flex flex-wrap items-center gap-3">
        <h1 className="text-3xl font-bold">Set pieces</h1><Link to={`/career/${c.id}/tactics`} className="text-sm text-muted-foreground underline underline-offset-4 hover:text-foreground">Back to tactics</Link>
        <span className="ml-auto flex items-center gap-2">{dirty && <><span className="text-sm text-warn">Unsaved changes</span><Button variant="ghost" onClick={() => setD(plan)}>Undo all</Button></>}<Button disabled={!dirty || save.isPending || [...d.corners, ...d.freeKicks].some(x => !x.name.trim())} onClick={() => save.mutate()}><Save />Save set pieces</Button></span>
      </div>
      <div className="grid items-start gap-3 xl:grid-cols-[270px_minmax(0,1fr)_330px]">
        <Panel flush title={<Segmented label="Kind of set piece" value={kind} onChange={v => { setKind(v); setAt(0) }} options={[{ value: 'corners', label: 'Corners' }, { value: 'freeKicks', label: 'Free kicks' }]} />}>
          <ul>{list.map((x, k) => <li key={k}><button type="button" aria-pressed={k === i} onClick={() => setAt(k)} className={cn('block w-full border-b border-line/60 px-3 py-2 text-left hover:bg-accent/60', k === i && 'bg-primary/10')}>
            <span className="flex justify-between gap-2 text-sm font-medium"><span className="truncate">{x.name || 'Unnamed'}</span><span className="num text-[15px]">{pct(x.familiarity)}</span></span><span className="text-xs text-muted-foreground">{PLAYS[x.play][0]}</span>
            <span className="mt-1.5 block h-[3px] bg-input/50"><span className="block h-full bg-primary" style={{ width: pct(x.familiarity) }} /></span></button></li>)}</ul>
          {!list.length && <p className="p-3 text-sm text-muted-foreground">No routine. The team improvises.</p>}
          <div className="p-3"><Button variant="secondary" size="sm" disabled={list.length >= 5} onClick={() => { setAt(list.length); setD(p => ({ ...p, [kind]: [...p[kind], { name: 'New routine', play: 'FAR_POST', swing: 'IN', jobs: {}, familiarity: 0.2 }] })) }}><Plus />Add routine</Button>
            <p className="mt-3 text-xs text-muted-foreground">The percentage shows how well the squad knows a routine. Set-piece sessions in training raise it, shared between all routines. Changing a routine costs some of it.</p></div>
        </Panel>
        {r ? <Panel flush title={r.name || 'Unnamed'} action={<Button variant="ghost" size="icon" aria-label="Delete this routine" onClick={() => { setD(p => ({ ...p, [kind]: p[kind].filter((_, k) => k !== i) })); setAt(0) }}><Trash2 /></Button>}>
          <div className="grid gap-3 p-3 sm:grid-cols-3"><label className="text-sm">Name<Input className="mt-1 h-8" maxLength={40} value={r.name} onChange={e => edit({ name: e.target.value })} /></label>
            <label className="text-sm">Target<select className={cn(selectClass, 'mt-1')} value={r.play} onChange={e => edit({ play: e.target.value })}>{Object.entries(PLAYS).filter(([k]) => kind === 'freeKicks' || (k !== 'DIRECT' && k !== 'DUMMY')).map(([k, v]) => <option key={k} value={k}>{v[0]}</option>)}</select></label>
            <div className="text-sm">Delivery<div className="mt-1"><Segmented label="Delivery" value={r.swing} onChange={swing => edit({ swing })} options={[{ value: 'IN', label: 'Inswing' }, { value: 'OUT', label: 'Outswing' }, { value: 'MIXED', label: 'Mixed' }]} /></div></div></div>
          <p className="px-3 pb-2 text-sm text-muted-foreground">{PLAYS[r.play][1]}</p>
          <div className="bg-[#0f2a24]"><Diagram r={r} corner={kind === 'corners'} name={name} color={squad.primaryColor} /></div>
          <div className="border-t border-line p-3"><div className="mb-2 flex items-center justify-between gap-3"><h3 className="text-[16px] font-semibold">Jobs</h3><Segmented label="Who gives out the jobs" value={manual ? 'me' : 'coach'} onChange={v => (v === 'me' ? start() : edit({ jobs: {} }))} options={[{ value: 'coach', label: 'Coaches decide' }, { value: 'me', label: 'I decide' }]} /></div>
            {manual ? <><div className="grid gap-x-5 gap-y-1.5 sm:grid-cols-2">{tactic.tactic.slots.slice(1).map((_, k) => { const slot = k + 1, p = byId.get(tactic.starters[slot] ?? -1), job = r.jobs[slot] ?? 'CENTRAL_RUN'; return <label key={slot} className="grid grid-cols-[1fr_170px] items-center gap-2 text-sm"><span className="flex min-w-0 items-center gap-2">{p && <Face id={p.id} name={p.name} size={24} />}<span className="truncate">{p?.name ?? name(slot)}</span></span>
              <select className={selectClass} value={job} onChange={e => edit({ jobs: { ...r.jobs, [slot]: e.target.value } })}>{Object.entries(JOBS).map(([j, l]) => <option key={j} value={j} disabled={j === 'STAY_BACK' && back >= 6 && job !== j}>{l}</option>)}</select></label> })}</div>
              <p className="mt-2 text-xs text-muted-foreground">Jobs belong to places in the tactic “{tactic.name}”. Whoever plays there does the job.</p></> : <p className="text-sm text-muted-foreground">On matchday the best headers attack the ball and quick defenders stay back.</p>}</div>
        </Panel> : <Panel><p className="text-muted-foreground">Add a routine to plan it here.</p></Panel>}
        <div className="flex flex-col gap-3">
          <Panel title="Defending set pieces"><div className="flex flex-col gap-3 text-sm">
            <div>Marking<div className="mt-1"><Segmented label="Marking" value={d.defence.marking} onChange={marking => setD(p => ({ ...p, defence: { ...p.defence, marking } }))} options={[{ value: 'ZONAL', label: 'Zonal' }, { value: 'MAN', label: 'Man' }, { value: 'MIXED', label: 'Mixed' }]} /></div></div>
            <div>Players on the posts<div className="mt-1"><Segmented label="Players on the posts" value={d.defence.onPosts} onChange={onPosts => setD(p => ({ ...p, defence: { ...p.defence, onPosts } }))} options={[0, 1, 2].map(v => ({ value: v, label: v }))} /></div></div>
            <div>Players left up for a counter<div className="mt-1"><Segmented label="Players left up for a counter" value={d.defence.outlets} onChange={outlets => setD(p => ({ ...p, defence: { ...p.defence, outlets } }))} options={[0, 1, 2, 3].map(v => ({ value: v, label: v }))} /></div></div>
            <div>Goalkeeper against penalties<div className="mt-1"><Segmented label="Goalkeeper against penalties" value={d.keeperHabit} onChange={keeperHabit => setD(p => ({ ...p, keeperHabit }))} options={[{ value: 'BALANCED', label: 'Varies' }, { value: 'DIVES_EARLY', label: 'Dives early' }, { value: 'WAITS', label: 'Waits' }]} /></div></div></div></Panel>
          <Takers title="Corners and free kicks" ids={d.takers} squad={squad.players} byId={byId} set={takers => setD(p => ({ ...p, takers }))} />
          <Takers title="Penalties" ids={d.penaltyTakers} squad={squad.players} byId={byId} set={penaltyTakers => setD(p => ({ ...p, penaltyTakers }))} />
        </div>
      </div>
    </div>
  )
}

function Diagram({ r, corner, name, color }: { r: Routine; corner: boolean; name: (slot: number) => string; color: string }) {
  const ball: [number, number] = corner ? [104.6, 67.6] : [84, 56], groups = Object.entries(Object.groupBy(Object.entries(r.jobs), x => x[1])), main = { NEAR_POST: 'NEAR_RUN', FAR_POST: 'FAR_RUN', EDGE_OF_BOX: 'EDGE', SHORT: 'SHORT_OPTION' }[r.play] ?? 'CENTRAL_RUN'
  const [tx, ty] = r.play === 'DIRECT' || r.play === 'DUMMY' ? [105, 34] : SPOT[main], bend = r.play === 'SHORT' ? 0 : r.swing === 'IN' ? 7 : r.swing === 'OUT' ? -7 : 0
  return <Pitch half label={`${r.name}: ${PLAYS[r.play][0].toLowerCase()}`} className="mx-auto h-[430px] w-auto max-w-full">
    <defs><marker id="ball-end" viewBox="0 0 6 6" refX="5" refY="3" markerWidth="5" markerHeight="5" orient="auto"><path d="M0 0L6 3L0 6z" fill="#fff" /></marker></defs>
    <path d={`M${ball[0]} ${ball[1]}Q${(ball[0] + tx) / 2 + bend} ${(ball[1] + ty) / 2} ${tx} ${ty}`} fill="none" stroke="#fff" strokeWidth=".4" strokeDasharray="1.2 .8" markerEnd="url(#ball-end)" /><circle cx={ball[0]} cy={ball[1]} r=".8" fill="#fff" />
    {groups.flatMap(([job, l]) => l!.map(([slot], k) => { const wide = job === 'STAY_BACK' ? 9 : job === 'EDGE' ? 8 : 4.6, x = SPOT[job][0] - (k % 2) * (job === 'STAY_BACK' ? 0 : 2.2), y = SPOT[job][1] + (k - (l!.length - 1) / 2) * wide; return <g key={slot} transform={`translate(${x} ${y})`}><circle r="1.15" fill={color} stroke="#fff" strokeWidth=".25" /><text y="2.9" textAnchor="middle" fontSize="1.55" fill="#e6f1ec" stroke="#0f2a24" strokeWidth=".4" paintOrder="stroke">{name(Number(slot))}</text></g> }))}
  </Pitch>
}

function Takers({ title, ids, squad, byId, set }: { title: string; ids: number[]; squad: SquadPlayer[]; byId: Map<number, SquadPlayer>; set: (ids: number[]) => void }) {
  const swap = (i: number) => set(ids.map((x, k) => (k === i - 1 ? ids[i] : k === i ? ids[i - 1] : x)))
  return <Panel title={title} action={<span className="text-xs text-muted-foreground">{ids.length ? 'First one on the pitch' : 'Coaches decide'}</span>}>
    <ol className="flex flex-col gap-1">{ids.map((id, i) => <li key={id} className="flex items-center gap-2 text-sm"><span className="num w-4 text-muted-foreground">{i + 1}</span><Face id={id} name={byId.get(id)?.name ?? ''} size={24} /><span className="min-w-0 flex-1 truncate">{byId.get(id)?.name ?? 'No longer at the club'}</span>
      <Button variant="ghost" size="icon" className="size-7" aria-label="Move up" disabled={i === 0} onClick={() => swap(i)}><ArrowUp /></Button><Button variant="ghost" size="icon" className="size-7" aria-label="Move down" disabled={i === ids.length - 1} onClick={() => swap(i + 1)}><ArrowDown /></Button><Button variant="ghost" size="icon" className="size-7" aria-label="Remove" onClick={() => set(ids.filter(x => x !== id))}><X /></Button></li>)}</ol>
    {ids.length < 5 && <select aria-label={`Add a taker: ${title}`} className={cn(selectClass, ids.length > 0 && 'mt-2')} value="" onChange={e => set([...ids, Number(e.target.value)])}><option value="" disabled>Add a player</option>{squad.filter(p => !ids.includes(p.id) && !p.positions.startsWith('GK')).map(p => <option key={p.id} value={p.id}>{p.name}</option>)}</select>}
  </Panel>
}
