import { useMutation } from '@tanstack/react-query'
import { ArrowRight, FastForward, Loader2, Pause, Play, Repeat2, Shield } from 'lucide-react'
import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { toast } from 'sonner'

import { Ground, useClub } from '@/components/fixture'
import { Condition, Crest, Face, Rating } from '@/components/football'
import { Pitch } from '@/components/pitch'
import { Load, Panel, Segmented, Versus } from '@/components/ui-kit'
import { Button, buttonVariants } from '@/components/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Commentary, Momentum, ShotMap } from '@/features/match/maps'
import { Instructions } from '@/features/tactics/Instructions'
import { SlotEditor, settleRole, selectClass } from '@/features/tactics/SlotEditor'
import { TacticBoard } from '@/features/tactics/TacticBoard'
import { usePreview } from '@/features/tactics/usePreview'
import { get, post, queryClient, useApi, useMedia, useMeta, worldChanged } from '@/lib/api'
import { ink, kits, minute, stageName, surname } from '@/lib/format'
import { nightOf, useNight } from '@/lib/night'
import { useAwake } from '@/lib/awake'
import { cn } from '@/lib/utils'
import { NoSections } from '@/lib/sections'
import type { Fixture, Live as LiveT, LiveSide, Tactic } from '@/types/api'

// Match seconds simulated per step, and how much commentary is shown.
const MODES = { full: { label: 'Every action', step: 8, level: 'DETAIL' }, extended: { label: 'Extended highlights', step: 30, level: 'HIGHLIGHT' }, key: { label: 'Key moments', step: 90, level: 'KEY' } } as const
type Mode = keyof typeof MODES
const PERIOD = ['First half', 'Second half', 'Extra time', 'Extra time']

export default function Live() {
  const c = useClub()
  if (c.liveFixture === null) return <div className="p-4"><h1 className="text-3xl font-bold">No match in progress</h1><p className="my-3 text-muted-foreground">Continue to your next match to play it here.</p><Link className={buttonVariants()} to={`/career/${c.id}`}>Back to home</Link></div>
  return <Loaded id={c.id} fixtureId={c.liveFixture} />
}

function Loaded({ id, fixtureId }: { id: number; fixtureId: number }) {
  const q = useApi<LiveT>(`/careers/${id}/live`), f = useApi<Fixture[]>(`/careers/${id}/fixtures`)
  return <Load q={q}>{l => <Load q={f}>{all => <Match first={l} f={all.find(x => x.id === fixtureId)!} id={id} />}</Load>}</Load>
}

function Match({ first, f, id }: { first: LiveT; f: Fixture; id: number }) {
  useNight(nightOf(f))
  const fixtureId = f.id
  const [m, setM] = useState(first), [playing, setPlaying] = useState(false), [mode, setMode] = useState<Mode>('extended'), [dialog, setDialog] = useState<'tactics' | 'subs' | null>(null), [tab, setTab] = useState('Commentary')
  const nav = useNavigate(), busy = useRef(false), now = useRef(m)
  const update = useCallback((v: LiveT) => { now.current = v; setM(v); queryClient.setQueryData([`/careers/${id}/live`], v) }, [id])
  const names = useMemo(() => [f.home, f.away], [f]), me = m.sides[m.mySide], both = m.together, follows = both !== null && !both.drives
  useAwake(playing || follows && !m.finished)

  useEffect(() => {
    if (!playing || m.finished || follows) return
    let stop = false
    const tick = async () => {
      if (stop || busy.current) return
      busy.current = true
      const began = performance.now()
      try {
        const v = await post<LiveT>(`/careers/${id}/live/advance`, { seconds: MODES[mode].step }), was = now.current
        update(v)
        if (v.period !== was.period || v.finished) setPlaying(false) // half-time and full time belong to the manager
        else { const goal = v.homeGoals + v.awayGoals > was.homeGoals + was.awayGoals; setTimeout(tick, Math.max(0, (goal ? 2200 : 750) - (performance.now() - began))) }
      } catch (e) { setPlaying(false); toast.error((e as Error).message) } finally { busy.current = false }
    }
    const t = setTimeout(tick, 120)
    return () => { stop = true; clearTimeout(t) }
  }, [playing, mode, id, update, m.finished, follows])

  // Against a friend: see what happens on the other screen. The home side's screen moves the clock.
  const watching = both !== null && (follows || !playing)
  useEffect(() => {
    if (!watching) return
    const t = setInterval(() => { get<LiveT>(`/careers/${id}/live`).then(update, () => { clearInterval(t); void nav(`/career/${id}/report/${fixtureId}`); void worldChanged() }) }, 1000)
    return () => clearInterval(t)
  }, [watching, id, update, nav, fixtureId])
  const hold = useMutation({ mutationFn: (stop: boolean) => post<LiveT>(`/careers/${id}/live/pause`, { stop }), onSuccess: update, onError: e => toast.error(e.message) })

  const finish = useMutation({ mutationFn: async () => {
    while (!now.current.finished) update(await post<LiveT>(`/careers/${id}/live/advance`, { seconds: 7200 }))
    return post<{ fixtureId: number }>(`/careers/${id}/live/finish`)
  }, onMutate: () => setPlaying(false), onSuccess: async r => { await nav(`/career/${id}/report/${r.fixtureId}`); queryClient.removeQueries({ queryKey: [`/careers/${id}/live`] }); await worldChanged() }, onError: e => toast.error(e.message) })
  const open = (d: 'tactics' | 'subs') => { if (both) hold.mutate(true); else setPlaying(false); setDialog(d) }
  const shut = () => { setDialog(null); if (both) hold.mutate(false) }
  const last = m.commentary.findLast(l => l.level !== 'DETAIL') ?? m.commentary.at(-1), started = m.clock > 0, breakTime = started && !playing && m.clock === 2700 && m.period === 2
  const nameOf = useMemo(() => { const all = new Map(m.sides.flatMap(s => [...s.players, ...s.bench]).map(p => [p.id, p.name])); return (pid: number) => all.get(pid) ?? 'Substituted player' }, [m.sides])
  return (
    <NoSections><div className="flex flex-col gap-3">
      <section className="border border-line bg-card">
        <div className="relative overflow-hidden"><Ground f={f} /><div className="relative">
        <p className="pt-3 text-center text-sm text-muted-foreground land:hidden">{f.competition}, {stageName(f)}{f.stadium && !f.neutral ? `. ${f.stadium}` : ''}</p>
        <div className="grid grid-cols-[1fr_auto_1fr] items-center gap-5 px-5 py-3 max-md:gap-2 max-md:px-3 land:py-1.5">
          <h1 className="contents"><span className="flex items-center justify-end gap-3 text-right max-md:flex-col-reverse max-md:justify-center max-md:gap-2 max-md:text-center"><span className="num text-2xl font-bold leading-none max-md:text-lg">{f.home}</span><Crest id={f.homeId} code={f.homeCode} primary={f.homePrimary} secondary={f.homeSecondary} size={46} /></span>
            <span className="text-center"><span className="num block whitespace-nowrap text-[54px] font-bold leading-[0.9] land:text-[34px]">{m.homeGoals}–{m.awayGoals}</span><span className="num mt-1 block text-lg text-primary land:mt-0 land:text-base">{m.finished ? 'Full time' : started ? minute(m.clock, m.period) + "'" : 'Kick-off'}<span className="ml-2 text-sm text-muted-foreground">{!m.finished && started && PERIOD[m.period - 1]}</span></span></span>
            <span className="flex items-center gap-3 max-md:flex-col max-md:gap-2 max-md:text-center"><Crest id={f.awayId} code={f.awayCode} primary={f.awayPrimary} secondary={f.awaySecondary} size={46} /><span className="num text-2xl font-bold leading-none max-md:text-lg">{f.away}</span></span></h1>
        </div>
        <Scorers m={m} name={nameOf} />
        </div></div>
        <div className="flex flex-wrap items-center gap-2 border-t border-line bg-raise px-3 py-2 land:gap-1.5 land:px-2 land:py-1 land:[&_button]:min-w-0! land:[&_button]:px-2">
          {m.finished ? <Button onClick={() => finish.mutate()} disabled={finish.isPending}>{finish.isPending && <Loader2 className="animate-spin" />}Finish and see the report<ArrowRight /></Button>
            : follows ? <Button className="min-w-32" disabled={hold.isPending || !both!.running && !both!.stoppedByMe} onClick={() => hold.mutate(!both!.stoppedByMe)}>{both!.stoppedByMe ? <><Play />Resume</> : <><Pause />Pause</>}</Button>
            : <Button onClick={() => { if (both?.stoppedByMe) hold.mutate(false); setPlaying(p => !p) }} className="min-w-32">{playing ? <><Pause />Pause</> : <><Play />{breakTime ? 'Start second half' : started ? 'Resume' : 'Kick off'}</>}</Button>}
          {both && !m.finished && <span role="status" className="text-sm text-muted-foreground">{!both.bothHere ? 'Waiting for your friend to open the match' : both.stoppedByMe ? 'You stopped the match' : !both.running ? 'Your friend stopped the match' : follows ? 'The home side starts the match and sets the speed' : 'You control the clock'}</span>}
          {!follows && <Segmented label="Match speed" value={mode} onChange={setMode} options={(Object.keys(MODES) as Mode[]).map(k => ({ value: k, label: MODES[k].label }))} />}
          <span className="ml-auto flex gap-2 max-md:ml-0 max-md:flex-wrap">{!m.finished && <><Button variant="secondary" onClick={() => open('tactics')}><Shield />Tactics</Button><Button variant="secondary" onClick={() => open('subs')}><Repeat2 />Substitutions <span className="text-muted-foreground">{me.subsUsed}/5</span></Button>{!both && <Button variant="ghost" disabled={finish.isPending} onClick={() => finish.mutate()}>{finish.isPending ? <Loader2 className="animate-spin" /> : <FastForward />}<span className="land:sr-only">Play to the end</span></Button>}</>}</span>
        </div>
      </section>
      <div className="grid items-start gap-3 xl:grid-cols-[minmax(0,1.5fr)_minmax(360px,1fr)] land:grid-cols-[minmax(0,1.35fr)_minmax(0,1fr)]">
        <div className="flex min-w-0 flex-col gap-3 max-md:contents land:flex!">
          <section className="border border-line bg-card max-md:order-1"><LivePitch m={m} f={f} />
            <p aria-live="polite" className="flex min-h-11 items-center gap-3 border-t border-line px-3 py-2 text-[15px]">{last ? <><span className="num text-lg text-muted-foreground">{minute(last.second, last.period)}'</span>{last.text}</> : <span className="text-muted-foreground">The teams are ready.</span>}</p></section>
          <Panel className="max-md:order-3" title="Momentum" action={<span className="flex gap-4 text-xs text-muted-foreground"><span className="flex items-center gap-1.5"><i className="size-2.5 bg-home" />{f.home}</span><span className="flex items-center gap-1.5"><i className="size-2.5 bg-away" />{f.away}</span></span>}><Momentum values={m.momentum} home={f.home} away={f.away} /></Panel>
          <Panel className="max-md:order-4" title="Your players" flush><SideTable s={me} /></Panel>
        </div>
        <Panel className="max-md:order-2" flush title={<Segmented label="Details" value={tab} onChange={setTab} options={['Commentary', 'Statistics', 'Shots', 'Opponent'].map(v => ({ value: v, label: v }))} />}>
          <div className="max-h-[calc(100dvh-150px)] min-h-96 overflow-y-auto max-md:max-h-[55dvh] max-md:min-h-52 land:max-h-[calc(100dvh-110px)]! land:min-h-52!">
            {tab === 'Commentary' && (m.commentary.length ? <Commentary lines={m.commentary} names={names} level={MODES[mode].level} /> : <p className="p-4 text-muted-foreground">Commentary starts with kick-off. Every line describes something that happened in the simulation.</p>)}
            {tab === 'Statistics' && <div className="p-3"><Stats m={m} /></div>}
            {tab === 'Shots' && <div className="p-3"><ShotMap shots={m.shots} name={nameOf} /></div>}
            {tab === 'Opponent' && <SideTable s={m.sides[1 - m.mySide]} />}
          </div>
        </Panel>
      </div>
      <Dialog open={dialog !== null} onOpenChange={o => !o && shut()}>
        <DialogContent className={cn('max-h-[94dvh] overflow-y-auto', dialog === 'tactics' ? 'sm:max-w-[1180px]' : 'sm:max-w-[860px]')}>
          {dialog === 'tactics' && <TacticDialog id={id} side={me} color={f.homeId === me.clubId ? f.homePrimary : f.awayPrimary} done={v => { update(v); shut() }} />}
          {dialog === 'subs' && <SubDialog id={id} side={me} update={update} />}
        </DialogContent>
      </Dialog>
    </div></NoSections>
  )
}

function Scorers({ m, name }: { m: LiveT; name: (id: number) => string }) {
  const goals = m.shots.filter(s => s.outcome === 'GOAL')
  if (!goals.length) return null
  return <div className="grid grid-cols-2 gap-[9.5rem] px-5 max-md:gap-16 max-md:px-3 pb-2 text-sm text-muted-foreground">{[0, 1].map(s => <p key={s} className={s === 0 ? 'text-right' : ''}>{goals.filter(g => g.side === s).map(g => `${surname(name(g.player))} ${g.minute}'`).join(', ')}</p>)}</div>
}

/** The engine gives every position in that team's own attacking direction; the home team is drawn attacking right. */
function LivePitch({ m, f }: { m: LiveT; f: Fixture }) {
  const fill = kits(f)
  return <Pitch label={`Positions of all players. The ball is with ${m.possessionSide === 0 ? f.home : f.away}.`}>
    {m.sides.flatMap((s, side) => s.players.map(p => <g key={p.id} style={{ transform: `translate(${side ? 105 - p.x : p.x}px, ${side ? 68 - p.y : p.y}px)`, transition: 'transform 700ms linear' }}><circle r="1.75" fill={fill[side]} stroke={side === m.mySide ? '#fff' : '#0a111d'} strokeWidth=".38" /><text y=".8" textAnchor="middle" fontSize="2.1" fontWeight="700" fontFamily="Barlow Condensed" fill={ink(fill[side])}>{p.shirt}</text><text y="4.1" textAnchor="middle" fontSize="1.8" fill="#e6f1ec" stroke="#0f2a24" strokeWidth=".4" paintOrder="stroke">{surname(p.name)}</text></g>))}
    <circle r=".85" fill="#fff" stroke="#0a111d" strokeWidth=".25" style={{ transform: `translate(${m.possessionSide ? 105 - m.ballX : m.ballX}px, ${m.possessionSide ? 68 - m.ballY : m.ballY}px)`, transition: 'transform 500ms linear' }} />
  </Pitch>
}

function Stats({ m }: { m: LiveT }) {
  const [h, a] = m.sides.map(s => s.stats), n = (v: number) => String(Math.round(v))
  return <><div className="mb-1 flex justify-between text-xs text-muted-foreground"><span className="flex items-center gap-1.5"><i className="size-2.5 bg-home" />{m.sides[0].name}</span><span className="flex items-center gap-1.5">{m.sides[1].name}<i className="size-2.5 bg-away" /></span></div>
    <Versus label="Possession" home={h.possession} away={a.possession} format={v => `${Math.round(v)}%`} /><Versus label="Expected goals" home={h.xg} away={a.xg} format={v => v.toFixed(2)} /><Versus label="Shots" home={h.shots} away={a.shots} format={n} /><Versus label="On target" home={h.shotsOnTarget} away={a.shotsOnTarget} format={n} /><Versus label="Big chances" home={h.bigChances} away={a.bigChances} format={n} />
    <Versus label="Pass completion" home={(100 * h.passesCompleted) / (h.passes || 1)} away={(100 * a.passesCompleted) / (a.passes || 1)} format={v => `${Math.round(v)}%`} /><Versus label="Progressive passes" home={h.progressivePasses} away={a.progressivePasses} format={n} /><Versus label="Entries into the box" home={h.boxEntries} away={a.boxEntries} format={n} /><Versus label="High turnovers" home={h.highTurnovers} away={a.highTurnovers} format={n} /><Versus label="PPDA (lower is more pressing)" home={h.ppda} away={a.ppda} format={v => v.toFixed(1)} lowerIsBetter />
    <Versus label="Tackles won" home={h.tackles} away={a.tackles} format={n} /><Versus label="Corners" home={h.corners} away={a.corners} format={n} /><Versus label="Fouls" home={h.fouls} away={a.fouls} format={n} lowerIsBetter /></>
}

function SideTable({ s }: { s: LiveSide }) {
  return <table className="w-full text-[13px]"><thead className="text-xs text-muted-foreground"><tr className="border-b border-line [&>th]:h-7 [&>th]:px-2 [&>th]:text-left [&>th]:font-medium"><th>#</th><th>Player</th><th>Role</th><th>Condition</th><th className="!text-right">Rating</th></tr></thead><tbody>{s.players.map(p => <tr key={p.id} className="border-b border-line/60 [&>td]:h-8 [&>td]:px-2"><td className="num text-[15px] text-muted-foreground">{p.shirt}</td><td className="font-medium">{p.name}{p.goals > 0 && <span className="ml-2 text-xs text-good">{p.goals} {p.goals === 1 ? 'goal' : 'goals'}</span>}{p.yellows > 0 && <span title="Booked" className="ml-2 inline-block h-3 w-2 rounded-[1px] bg-warn align-[-1px]"><span className="sr-only">Booked</span></span>}</td><td className="num text-[15px]">{p.role}</td><td><Condition value={p.condition} /></td><td className="text-right"><Rating value={p.rating} /></td></tr>)}</tbody></table>
}

function SubDialog({ id, side, update }: { id: number; side: LiveSide; update: (v: LiveT) => void }) {
  const [off, setOff] = useState<number | null>(null), [on, setOn] = useState<number | null>(null)
  const go = useMutation({ mutationFn: () => post<LiveT>(`/careers/${id}/live/substitution`, { off, on }), onSuccess: v => { update(v); setOff(null); setOn(null); toast.success('Substitution made') }, onError: e => toast.error(e.message) })
  const Row = ({ p, extra, sel, pick }: { p: { id: number; name: string; condition: number }; extra: string; sel: boolean; pick: () => void }) => <li><button type="button" aria-pressed={sel} onClick={pick} className={cn('flex w-full items-center gap-2.5 border-b border-line/60 px-2 py-1 text-left text-sm hover:bg-accent/60', sel && 'bg-primary/15')}><Face id={p.id} name={p.name} size={26} /><span className="font-medium">{p.name}</span><span className="num text-[15px] text-muted-foreground">{extra}</span><span className="ml-auto"><Condition value={p.condition} /></span></button></li>
  return <><DialogHeader><DialogTitle className="text-2xl">Substitutions</DialogTitle><DialogDescription>{5 - side.subsUsed} of 5 left. The match is paused.</DialogDescription></DialogHeader>
    <div className="grid gap-5 sm:grid-cols-2"><section><h3 className="mb-1 text-lg font-semibold">Coming off</h3><ul>{side.players.map(p => <Row key={p.id} p={p} extra={`${p.role}, ${p.rating.toFixed(1)}`} sel={off === p.id} pick={() => setOff(p.id)} />)}</ul></section><section><h3 className="mb-1 text-lg font-semibold">Coming on</h3>{side.bench.length ? <ul>{side.bench.map(p => <Row key={p.id} p={p} extra={p.position} sel={on === p.id} pick={() => setOn(p.id)} />)}</ul> : <p className="text-muted-foreground">Nobody is left on the bench.</p>}</section></div>
    <Button className="max-md:sticky max-md:bottom-0 max-md:z-10 max-md:h-12 max-md:disabled:opacity-100 max-md:disabled:bg-secondary max-md:disabled:text-muted-foreground" disabled={off === null || on === null || go.isPending} onClick={() => go.mutate()}><Repeat2 />Make substitution</Button></>
}

function TacticDialog({ id, side, color, done }: { id: number; side: LiveSide; color: string; done: (v: LiveT) => void }) {
  const meta = useMeta().data, photos = useMedia().data?.players, [t, setT] = useState<Tactic>(side.tactic), [slot, setSlot] = useState<number | null>(null), [tab, setTab] = useState('Team instructions')
  const preview = usePreview(id, t)
  useEffect(() => { if (preview.data && !preview.isPlaceholderData && meta) setT(x => { const slots = x.slots.map((s, i) => settleRole(meta, s, preview.data.slotPositions[i])); return slots.some((s, i) => s !== x.slots[i]) ? { ...x, slots } : x }) }, [preview.data, preview.isPlaceholderData, meta])
  const go = useMutation({ mutationFn: () => post<LiveT>(`/careers/${id}/live/tactic`, t), onSuccess: v => { done(v); toast.success('New instructions are on') }, onError: e => toast.error(e.message) })
  const bySlot = new Map(side.players.map(p => [p.slot, p]))
  return <><DialogHeader><DialogTitle className="text-2xl">Change tactics</DialogTitle><DialogDescription>The match is paused. The team needs a little time to settle into a new shape.</DialogDescription></DialogHeader>
    <div className="grid gap-4 lg:grid-cols-[1.05fr_1fr]">
      <TacticBoard maxFromTop={250} slots={t.slots} tokens={t.slots.map((_, i) => { const p = bySlot.get(i); return p ? { name: surname(p.name), shirt: p.shirt, photo: photos?.[p.id] } : null })} codes={t.slots.map(s => meta?.roles.find(r => r.id === s.role)?.code ?? '')} shape={null} selected={slot} color={color} onSelect={i => { setSlot(i); setTab('Player') }} onMove={(i, x, y) => setT(v => ({ ...v, formation: 'Custom', slots: v.slots.map((s, k) => (k === i ? { ...s, x, y } : s)) }))} />
      <div className="flex flex-col gap-3"><div className="flex flex-wrap items-center justify-between gap-2"><Segmented label="Edit" value={tab} onChange={setTab} options={['Team instructions', 'Player'].map(v => ({ value: v, label: v }))} /><select aria-label="Formation" className={cn(selectClass, 'w-32')} value={meta?.formations.some(x => x.name === t.formation) ? t.formation : ''} onChange={e => { const x = meta!.formations.find(k => k.name === e.target.value)!; setT(v => ({ ...v, formation: x.name, slots: x.slots })) }}><option value="" disabled>Custom</option>{meta?.formations.map(x => <option key={x.name}>{x.name}</option>)}</select></div>
        <div className="max-h-[62dvh] overflow-y-auto pr-2 max-md:max-h-none max-md:pr-0">{tab === 'Player' ? slot === null ? <p className="text-muted-foreground">Select a player on the pitch.</p> : <><p className="num mb-2 text-xl font-bold">{bySlot.get(slot)?.name ?? 'Empty place'}</p><SlotEditor slot={t.slots[slot]} position={preview.data?.slotPositions[slot] ?? ''} onChange={s => setT(v => ({ ...v, slots: v.slots.map((x, k) => (k === slot ? s : x)) }))} /></> : <Instructions value={t.instructions} onChange={instructions => setT(v => ({ ...v, instructions }))} />}</div>
        <Button className="max-md:sticky max-md:bottom-0 max-md:z-10 max-md:h-12" disabled={go.isPending} onClick={() => go.mutate()}>Apply changes</Button></div>
    </div></>
}
