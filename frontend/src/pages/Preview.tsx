import { useMutation } from '@tanstack/react-query'
import { Check, Loader2, Play, Zap } from 'lucide-react'
import { useState } from 'react'
import { Link, Navigate, useNavigate, useParams } from 'react-router'
import { toast } from 'sonner'

import { AwayCrest, Ground, HomeCrest, useClub } from '@/components/fixture'
import { Face, levelColor, PlayerLink } from '@/components/football'
import { Empty, Load, Panel } from '@/components/ui-kit'
import { Button, buttonVariants } from '@/components/ui/button'
import { selectClass } from '@/features/tactics/SlotEditor'
import { call, post, queryClient, useApi, worldChanged } from '@/lib/api'
import { PageTitle } from '@/lib/sections'
import { longDate, pct, stageName, surname, time } from '@/lib/format'
import { Clips } from '@/features/tactics/Clips'
import { MOVE_SCENES, teamScene } from '@/features/tactics/scenes'
import { MOVES, opposite } from '@/features/match/moves'
import { nightOf, useNight } from '@/lib/night'
import { cn } from '@/lib/utils'
import type { Finding as Seen, Fixture, Live, ScoutAnswer, Scouting, Squad } from '@/types/api'

interface Lineup { starters: number[]; bench: number[]; notes: string[] }

export function Preview() {
  const c = useClub(), { fixtureId } = useParams(), id = Number(fixtureId)
  return <Load q={useApi<Fixture[]>(`/careers/${c.id}/fixtures`)}>{all => { const f = all.find(x => x.id === id); return f ? f.homeGoals !== null ? <Navigate to={`../report/${id}`} replace /> : <View f={f} due={c.dueFixture?.id === id} /> : <Neutral id={id} /> }}</Load>
}
function Neutral({ id }: { id: number }) { return <div className="p-4"><h1 className="text-3xl font-bold">This match has not been played</h1><p className="mt-2 text-muted-foreground">Match {id} is between two other clubs. A report appears here once it is finished.</p></div> }

function View({ f, due }: { f: Fixture; due: boolean }) {
  useNight(nightOf(f))
  const c = useClub(), nav = useNavigate(), base = `/career/${c.id}`
  const line = useApi<Lineup>(`/careers/${c.id}/tactics/lineup`), squad = useApi<Squad>(`/careers/${c.id}/squad`)
  const fail = (e: Error) => { toast.error(e.message) }
  const start = useMutation({ mutationFn: (assistant: boolean) => post<Live>(`/careers/${c.id}/live/start`, { fixtureId: f.id, assistant }), onSuccess: async () => { await worldChanged(); await nav(`${base}/live`) }, onError: fail })
  const instant = useMutation({ mutationFn: () => post(`/careers/${c.id}/fixtures/${f.id}/instant`), onSuccess: async () => { await worldChanged(); await nav(`${base}/report/${f.id}`) }, onError: fail })
  const name = (id: number) => squad.data?.players.find(p => p.id === id)?.name ?? ''
  return <div className="flex flex-col gap-3 land:gap-2">
    <PageTitle>{`${f.home} v ${f.away}`}</PageTitle><header className="relative overflow-hidden border border-line bg-card phone:rounded-xl phone:border-transparent"><Ground f={f} /><div className="relative flex flex-wrap items-center gap-5 px-5 py-5 land:gap-3 land:px-3 land:py-2"><HomeCrest f={f} size={54} /><AwayCrest f={f} size={54} /><div className="min-w-60 flex-1"><h1 className="text-3xl font-bold leading-tight land:hidden">{f.home} v {f.away}</h1><p className="text-sm text-muted-foreground">{f.competition}, {stageName(f)}. {longDate(f.matchDate)}, {time(f.matchTime)}{f.stadium && !f.neutral ? `, ${f.stadium}` : ''}</p></div>
      {due ? <div className="flex flex-wrap gap-2"><Button size="lg" disabled={start.isPending} onClick={() => start.mutate(false)}>{start.isPending ? <Loader2 className="animate-spin" /> : <Play />}Play match live</Button><Button size="lg" variant="secondary" disabled={instant.isPending} onClick={() => instant.mutate()}>{instant.isPending ? <Loader2 className="animate-spin" /> : <Zap />}Instant result</Button></div> : <p className="text-sm text-muted-foreground">Continue to this date to play the match.</p>}</div></header>
    <div className="grid items-start gap-3 xl:grid-cols-[minmax(0,1.3fr)_minmax(0,1fr)]">
      <Load q={useApi<Scouting>(`/careers/${c.id}/scouting/${f.id}`)}>{s => <Opponent key={JSON.stringify(s.plan)} s={s} />}</Load>
      <div className="flex flex-col gap-3">
        <Panel title="Your line-up" flush action={<Link to={`${base}/tactics`} className={buttonVariants({ size: 'sm', variant: 'secondary' })}>Change</Link>}><Load q={line}>{l => <>{l.notes.length > 0 && <ul className="border-b border-line px-3 py-2 text-sm text-warn">{l.notes.map(n => <li key={n}>{n}</li>)}</ul>}<ol>{l.starters.map(p => { const x = squad.data?.players.find(k => k.id === p); return <li key={p} className="flex items-center gap-2.5 border-b border-line/60 px-3 py-1 text-sm"><Face id={p} name={name(p)} size={24} /><PlayerLink id={p} className="font-medium">{name(p)}</PlayerLink><span className="text-xs text-muted-foreground">{x?.positions.split(',')[0]}</span>{x && <b className="num ml-auto text-[17px]" style={{ color: levelColor(x.ability) }}>{Math.round(x.ability)}</b>}</li> })}</ol><p className="px-3 py-2 text-sm text-muted-foreground"><span className="font-medium text-foreground">Bench:</span> {l.bench.map(name).map(surname).join(', ') || 'empty'}</p>{!l.starters.length && <Empty>No line-up yet.</Empty>}</>}</Load></Panel>
      </div>
    </div>
  </div>
}


function Opponent({ s }: { s: Scouting }) {
  const c = useClub(), r = s.report, [moves, setMoves] = useState(s.plan?.moves ?? []), [mark, setMark] = useState(s.plan?.markPlayer ?? null)
  const save = useMutation({ mutationFn: () => call('PUT', `/careers/${c.id}/scouting/${s.fixture}/plan`, { moves, markPlayer: mark }), onSuccess: async () => { toast.success('Match plan saved'); await queryClient.invalidateQueries({ predicate: q => String(q.queryKey[0]).includes('/scouting/') }) }, onError: (e: Error) => toast.error(e.message) })
  const changed = mark !== (s.plan?.markPlayer ?? null) || [...moves].sort().join() !== [...(s.plan?.moves ?? [])].sort().join(), advised = new Map(r.suggestions.map(x => [x.move, x])), order = Object.keys(MOVES).sort((a, b) => Number(advised.has(b)) - Number(advised.has(a)))
  const [shown, setShown] = useState<string | null>(null), scene = shown ? MOVE_SCENES[shown] : undefined
  const toggle = (m: string) => { setShown(m); flip(m) }
  const flip = (m: string) => setMoves(x => (x.includes(m) ? x.filter(y => y !== m) : [...x, m]))
  return <div className="flex min-w-0 flex-col gap-3">
    <Panel title={`Scouting report: ${s.name}`} flush action={<span className="text-sm text-muted-foreground">{r.matches ? `From ${r.matches} ${r.matches === 1 ? 'match' : 'matches'}` : 'No matches seen yet'}{r.formation && <b className="num ml-3 text-xl text-foreground">{r.formation}</b>}</span>}>
      {r.findings.length ? <ul className="grid md:grid-cols-2">{r.findings.map((x, i) => <Finding key={x.text} x={x} a={s.answers[i]} moves={moves} toggle={toggle} />)}</ul> : <Empty>Your analysts have seen nothing unusual yet. Reports fill up as they watch this club play.</Empty>}
      {r.missing.length > 0 && <ul className="px-3 py-2 text-sm text-warn">{r.missing.map(m => <li key={m}>{m}</li>)}</ul>}
      {s.form.length > 0 && <p className="border-t border-line px-3 py-2 text-sm text-muted-foreground"><span className="font-medium text-foreground">Latest results:</span> {s.form.join(', ')}</p>}</Panel>
    <Panel title="Your plan for this match" flush action={<Button size="sm" disabled={!changed || save.isPending} onClick={() => save.mutate()}>{save.isPending && <Loader2 className="animate-spin" />}Save plan</Button>}>
      <div className="grid sm:grid-cols-2 lg:grid-cols-3">{order.map(m => { const on = moves.includes(m), tip = advised.get(m); return <button key={m} type="button" aria-pressed={on} disabled={!on && (moves.length >= 4 || !!opposite(m, moves))} onClick={() => toggle(m)} className={cn('flex gap-2.5 border-b border-r border-line/60 px-3 py-2 text-left hover:bg-accent/50 disabled:opacity-45', on && 'bg-primary/10')}><span className={cn('mt-0.5 grid size-4.5 shrink-0 place-items-center border border-input', on && 'border-primary bg-primary text-primary-foreground')}>{on && <Check className="size-3.5" />}</span><span className="min-w-0"><span className="block text-sm font-medium">{MOVES[m][0]}{tip && <span className="ml-2 text-xs text-primary">Suggested</span>}</span><span className="block text-xs text-muted-foreground">{tip?.why ?? MOVES[m][1]}</span></span></button> })}</div>
      {shown && scene && <div className="border-b border-line/60 p-3"><p className="mb-1.5 text-sm font-medium">{MOVES[shown][0]}</p><Clips key={shown} title={`${MOVES[shown][0]} on the pitch`} clips={[{ id: 'off', label: 'A balanced team', scene: teamScene(scene[0], scene[1]) }, { id: 'on', label: 'With this change', scene: teamScene(scene[0], scene[2]), on: moves.includes(shown), note: moves.includes(shown) ? 'In your plan' : 'Not in your plan' }]} /></div>}
      <div className="flex flex-wrap items-center gap-x-6 gap-y-2 px-3 py-2.5 text-sm"><label className="flex items-center gap-2">Mark tightly<select className={cn(selectClass, 'w-52')} value={mark ?? ''} onChange={e => setMark(e.target.value ? Number(e.target.value) : null)}><option value="">Nobody</option>{s.players.map(p => <option key={p.id} value={p.id}>{p.name}</option>)}</select></label><span className="text-muted-foreground">Opponent preparation in training: <b className="num text-base text-foreground">{pct(s.preparation)}</b></span><span className="text-xs text-muted-foreground">Up to four changes, for this match only.</span></div></Panel>
    <Panel title="Players to know" flush>{s.players.length ? <ul className="grid md:grid-cols-2">{s.players.slice(0, 12).map(p => <li key={p.id} className="flex items-center gap-2.5 border-b border-line/60 px-3 py-1.5 md:odd:border-r"><Face id={p.id} name={p.name} size={38} /><div className="min-w-0 flex-1"><p className="flex items-baseline gap-2"><PlayerLink id={p.id} className="text-sm font-medium">{p.name}</PlayerLink><span className="text-xs text-muted-foreground">{p.positions.replaceAll(',', ', ')}</span>{p.key && <span className="ml-auto text-xs text-warn">Key player</span>}</p><p className="truncate text-xs text-muted-foreground" title={[...p.strengths, ...p.weaknesses].join(', ')}>{p.strengths.length > 0 && <span className="text-good">{p.strengths.join(', ')}</span>}{p.strengths.length > 0 && p.weaknesses.length > 0 && ' / '}{p.weaknesses.length > 0 && <span className="text-bad">{p.weaknesses.join(', ')}</span>}</p></div></li>)}</ul> : <Empty>No player reports yet.</Empty>}</Panel>
  </div>
}

/** One habit of the opponent, how to deal with it, and whether the user's team does. */
function Finding({ x, a, moves, toggle }: { x: Seen; a: ScoutAnswer; moves: string[]; toggle: (move: string) => void }) {
  const c = useClub(), planned = a.move !== null && moves.includes(a.move), clash = a.move ? opposite(a.move, moves) : undefined, doing = a.doing && !clash
  return <li className="flex flex-col border-b border-line/60 px-3 py-2 md:odd:border-r">
    <p className="text-xs text-muted-foreground">{x.topic}</p>
    <p className="num text-[17px] font-semibold leading-snug">{x.text}</p>
    <p className="text-xs text-muted-foreground">{x.evidence}{x.confidence === 'LOW' && '. This may not be a habit'}</p>
    <p className="mt-1.5 text-sm"><span className="font-medium text-primary">How to tackle it: </span>{a.advice}</p>
    {a.doing !== null && <div className="mt-1 flex items-end justify-between gap-2"><p className="text-xs text-muted-foreground"><span className={cn('block text-sm font-medium', planned || doing ? 'text-good' : 'text-warn')}>{planned ? 'In your plan for this match' : doing ? 'Your team already does this' : 'Your team is not doing this'}</span>{clash ? `Your plan has the opposite: ${MOVES[clash][0].toLowerCase()}` : a.now}</p>
      {planned ? <Button size="sm" variant="secondary" onClick={() => toggle(a.move!)}>Remove</Button> : !doing && (a.move ? <Button size="sm" variant="secondary" disabled={!!clash || moves.length >= 4} onClick={() => toggle(a.move!)}>Add to plan</Button> : <Link to={`/career/${c.id}/tactics`} className={buttonVariants({ size: 'sm', variant: 'secondary' })}>Change tactic</Link>)}</div>}
  </li>
}
