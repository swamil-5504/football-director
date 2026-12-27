import { useMutation } from '@tanstack/react-query'
import { AlertTriangle, Check, ChevronDown, Pause, Play, Plus, Redo2, Save, Trash2, Undo2, Wand2 } from 'lucide-react'
import { useEffect, useMemo, useRef, useState } from 'react'
import { Link } from 'react-router'
import { toast } from 'sonner'

import { useClub } from '@/components/fixture'
import { Armband, Condition, Face, levelColor, Pos } from '@/components/football'
import { Load, Panel, Segmented } from '@/components/ui-kit'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { FormationPicker, MiniPitch } from '@/features/tactics/Formations'
import { BALL, shapeFacts, tacticChanges } from '@/features/tactics/identity'
import { Instructions } from '@/features/tactics/Instructions'
import { settleRole, SlotEditor } from '@/features/tactics/SlotEditor'
import { Responsibilities } from '@/features/tactics/Takers'
import { useCaptains } from '@/features/tactics/useCaptains'
import { TacticBoard, type Token } from '@/features/tactics/TacticBoard'
import { useHistory } from '@/features/tactics/useHistory'
import { usePreview } from '@/features/tactics/usePreview'
import { call, post, queryClient, useApi, useMedia, useMeta } from '@/lib/api'
import { pct, surname } from '@/lib/format'
import { useLandscape, usePhone } from '@/lib/phone'
import { cn } from '@/lib/utils'
import type { Meta, Preview, Squad, SquadPlayer, Tactic, TacticView } from '@/types/api'

const PHASES = [['BASE', 'Base'], ['BUILD_UP', 'Build-up'], ['ATTACK', 'Attack'], ['COUNTER', 'Counter'], ['DEFEND', 'Defend'], ['HIGH_PRESS', 'High press']] as const
const TOUR = ['BUILD_UP', 'ATTACK', 'COUNTER', 'DEFEND', 'HIGH_PRESS']
const BENCH = 9
interface Draft { name: string; tactic: Tactic; starters: (number | null)[]; bench: number[] }
const draftOf = (t: TacticView): Draft => ({ name: t.name, tactic: t.tactic, starters: t.starters.length === 11 ? t.starters : Array(11).fill(null), bench: t.bench })

/** Unsaved work survives moving to another screen and back. */
const unsaved = new Map<number, Draft>()

export default function Tactics() {
  const c = useClub(), squad = useApi<Squad>(`/careers/${c.id}/squad`), list = useApi<TacticView[]>(`/careers/${c.id}/tactics`), meta = useMeta()
  const [id, setId] = useState<number | null>(null)
  return <Load q={list}>{tactics => <Load q={squad}>{s => <Load q={meta}>{m => { const t = tactics.find(x => x.id === id) ?? tactics.find(x => x.active) ?? tactics[0]; return <Editor key={t.id} view={t} all={tactics} squad={s} meta={m} choose={setId} /> }}</Load>}</Load>}</Load>
}

function Editor({ view, all, squad, meta, choose }: { view: TacticView; all: TacticView[]; squad: Squad; meta: Meta; choose: (id: number | null) => void }) {
  const phone = usePhone(), sideways = useLandscape(), editor = useRef<HTMLDivElement>(null)
  const c = useClub(), path = `/careers/${c.id}/tactics`, photos = useMedia().data?.players
  const { now: d, edit: setD, settle, undo, redo, reset } = useHistory<Draft>(() => unsaved.get(view.id) ?? draftOf(view)), [slot, setSlot] = useState<number | null>(null), [phase, setPhase] = useState('BASE'), [tab, setTab] = useState('Team'), [shapes, setShapes] = useState(false), [listing, setListing] = useState(false), [tour, setTour] = useState(false)
  const dirty = useMemo(() => JSON.stringify(d) !== JSON.stringify(draftOf(view)), [d, view])
  useEffect(() => { if (dirty) unsaved.set(view.id, d); else unsaved.delete(view.id) }, [dirty, d, view.id])
  const preview = usePreview(c.id, d.tactic), byId = useMemo(() => new Map(squad.players.map(p => [p.id, p])), [squad])
  const setTactic = (t: Partial<Tactic>) => setD(x => ({ ...x, tactic: { ...x.tactic, ...t } }))
  const positions = preview.data?.slotPositions ?? []

  // The backend decides which position a place on the pitch is; when that changes line, the role follows.
  useEffect(() => {
    if (!preview.data || preview.isPlaceholderData) return
    settle(x => { const slots = x.tactic.slots.map((s, i) => settleRole(meta, s, preview.data.slotPositions[i])); return slots.some((s, i) => s !== x.tactic.slots[i]) ? { ...x, tactic: { ...x.tactic, slots } } : x })
  }, [preview.data, preview.isPlaceholderData, meta, settle])

  // Scouting reports say whether the active tactic answers the opponent, so they change with it.
  const refresh = () => queryClient.invalidateQueries({ predicate: q => q.queryKey[0] === path || String(q.queryKey[0]).includes('/scouting/') })
  const fail = (e: Error) => { toast.error(e.message) }
  const body = () => ({ name: d.name, tactic: { ...d.tactic, name: d.name }, starters: d.starters, bench: d.bench })
  const save = useMutation({ mutationFn: () => call<TacticView>('PUT', `${path}/${view.id}`, body()), onSuccess: async v => { reset(draftOf(v)); setListing(false); await refresh(); toast.success('Tactic saved') }, onError: fail })
  const copy = useMutation({ mutationFn: () => post<TacticView>(path, { ...body(), name: `${d.name.slice(0, 32)} copy` }), onSuccess: async v => { await refresh(); choose(v.id) }, onError: fail })
  const use = useMutation({ mutationFn: () => post(`${path}/${view.id}/activate`), onSuccess: async () => { await refresh(); toast.success(`${view.name} is now your match tactic`) }, onError: fail })
  const del = useMutation({ mutationFn: () => call('DELETE', `${path}/${view.id}`), onSuccess: async () => { choose(null); await refresh() }, onError: fail })
  const pick = useMutation({ mutationFn: () => post<{ starters: number[]; bench: number[] }>(`${path}/auto-pick`, d.tactic), onSuccess: p => setD(x => ({ ...x, ...p })), onError: fail })
  useEffect(() => { if (!dirty) return; const f = (e: BeforeUnloadEvent) => e.preventDefault(); addEventListener('beforeunload', f); return () => removeEventListener('beforeunload', f) }, [dirty])

  useEffect(() => {
    const f = (e: KeyboardEvent) => {
      const k = e.key.toLowerCase()
      if (!(e.ctrlKey || e.metaKey) || (k !== 'z' && k !== 'y') || (e.target instanceof HTMLElement && e.target.closest('input, textarea'))) return
      e.preventDefault()
      if (k === 'y' || e.shiftKey) redo?.(); else undo?.()
    }
    addEventListener('keydown', f)
    return () => removeEventListener('keydown', f)
  }, [undo, redo])
  // One phase after the other, so that the players run from shape to shape.
  useEffect(() => { if (!tour) return; const id = setInterval(() => setPhase(p => TOUR[(TOUR.indexOf(p) + 1) % TOUR.length]), 2400); return () => clearInterval(id) }, [tour])

  /** Puts a player in a place; whoever was there moves to where the player came from. */
  const assign = (i: number, pid: number) => setD(x => {
    const starters = [...x.starters], out = starters[i], from = starters.indexOf(pid)
    let bench = x.bench
    if (from >= 0) starters[from] = out
    else bench = out !== null && bench.includes(pid) ? bench.map(b => (b === pid ? out : b)) : bench.filter(b => b !== pid)
    starters[i] = pid
    return { ...x, starters, bench }
  })
  const toggleBench = (pid: number) => setD(x => (x.bench.includes(pid) ? { ...x, bench: x.bench.filter(b => b !== pid) } : x.bench.length < BENCH ? { ...x, bench: [...x.bench, pid] } : x))
  const formation = (name: string) => { const f = meta.formations.find(k => k.name === name)!; setTactic({ formation: name, slots: f.slots }); setPhase('BASE'); setTour(false) }

  const out = (p?: SquadPlayer) => (p?.injury ? 'Injured' : p && p.suspendedMatches > 0 ? 'Suspended' : p && !p.registered ? 'Not registered' : undefined)
  const lead = useCaptains(c.id, d.starters), captain = lead.ids[0], skipper = captain === undefined ? undefined : byId.get(captain)
  const tokens: (Token | null)[] = d.starters.map((pid, i) => { const p = pid === null ? undefined : byId.get(pid); return p ? { name: surname(p.name), shirt: p.shirt, photo: photos?.[p.id], rating: preview.data?.ratings[i]?.find(r => r.player === p.id)?.rating, warn: out(p), captain: p.id === captain } : null })
  const roleCode = (r: string) => meta.roles.find(x => x.id === r)?.code ?? ''
  const shape = phase === 'BASE' ? null : preview.data?.shapes[phase] ?? null
  const gaps = d.starters.filter(x => x === null).length, bad = d.starters.map(x => (x === null ? undefined : byId.get(x))).filter(p => out(p))
  const warnings = [...(gaps ? [`${gaps} ${gaps === 1 ? 'place is' : 'places are'} still empty.`] : []), ...bad.map(p => `${p!.name} is ${out(p)!.toLowerCase()} and will be replaced on matchday.`), ...(preview.data?.warnings ?? [])]
  const changes = dirty ? tacticChanges(draftOf(view), d) : [], levels = tokens.flatMap(t => (t?.rating === undefined ? [] : [t.rating])), facts = shape ? shapeFacts(phase, shape) : null
  const benched = d.bench.flatMap(id => byId.get(id) ?? [])
  return (
    <div className="flex flex-col gap-3 land:gap-1.5">
      <div className="flex flex-wrap items-center gap-2">
        <h1 className="mr-3 text-3xl font-bold land:sr-only">Tactics</h1>
        {sideways && <Button variant="secondary" aria-expanded={shapes} onClick={() => setShapes(v => !v)}><span className="num text-lg font-bold">{d.tactic.formation}</span><ChevronDown className={cn('transition-transform', shapes && 'rotate-180')} /></Button>}
        <Segmented label="Tactic" value={view.id} disabled={dirty} options={all.map(t => ({ value: t.id, label: <span className="inline-flex items-center gap-1.5">{t.active && <Check className="size-3.5" aria-label="In use" />}{t.name}</span> }))} onChange={choose} />
        <Button variant="secondary" disabled={copy.isPending || all.length >= 8} onClick={() => copy.mutate()}><Plus />Copy as new</Button>
        <Link to={`/career/${c.id}/set-pieces`} className="text-sm text-muted-foreground underline underline-offset-4 hover:text-foreground">Set pieces</Link>
        <span className="ml-auto flex flex-wrap items-center gap-2">
          <span className="flex"><Button variant="ghost" size="icon" aria-label="Undo" title="Undo (Ctrl+Z)" disabled={!undo} onClick={() => undo?.()}><Undo2 /></Button><Button variant="ghost" size="icon" aria-label="Redo" title="Redo (Ctrl+Y)" disabled={!redo} onClick={() => redo?.()}><Redo2 /></Button></span>
          {dirty && <button type="button" aria-expanded={listing} onClick={() => setListing(l => !l)} className="flex items-center gap-1 text-sm text-warn outline-none hover:underline focus-visible:ring-2 focus-visible:ring-ring">{changes.length || 1} unsaved {changes.length === 1 ? 'change' : 'changes'}<ChevronDown className={cn('size-4 transition-transform', listing && 'rotate-180')} /></button>}
          {!view.active && <><Button variant="secondary" disabled={dirty} onClick={() => use.mutate()}>Use in matches</Button><Button variant="ghost" size="icon" aria-label="Delete this tactic" onClick={() => del.mutate()}><Trash2 /></Button></>}
          <Button disabled={!dirty || save.isPending || !d.name.trim()} onClick={() => save.mutate()}><Save />Save tactic</Button>
        </span>
      </div>
      {dirty && listing && <section aria-label="Unsaved changes" className="flex flex-wrap items-center gap-x-6 gap-y-1.5 border border-warn/50 bg-card px-3 py-2 text-sm">{changes.map(x => <span key={x.label}><span className="text-muted-foreground">{x.label}: </span>{x.from && <><span className="line-through opacity-60">{x.from}</span>{' '}</>}<b className="font-semibold">{x.to}</b></span>)}<Button size="sm" variant="ghost" className="ml-auto" onClick={() => { setD(() => draftOf(view)); setListing(false) }}>Undo all</Button></section>}
      <section aria-label="This tactic" className="land:order-last grid grid-cols-2 border border-line bg-card md:grid-cols-[minmax(0,1.3fr)_minmax(0,1.5fr)_minmax(0,1.3fr)_1fr_1fr] [&>*]:border-line [&>*]:px-3 [&>*]:py-2 md:[&>*+*]:border-l" style={{ boxShadow: 'inset 3px 0 0 var(--club)' }}>
        <button type="button" aria-expanded={shapes} onClick={() => setShapes(v => !v)} className="flex items-center gap-3 text-left outline-none hover:bg-accent/50 focus-visible:ring-2 focus-visible:ring-ring"><MiniPitch slots={d.tactic.slots} className="h-14 shrink-0" /><span><span className="block text-xs text-muted-foreground">Formation</span><span className="num block text-[26px] font-bold leading-tight">{d.tactic.formation}</span><span className="flex items-center text-xs text-primary">{shapes ? 'Close' : 'Change'}<ChevronDown className={cn('size-3.5 transition-transform', shapes && 'rotate-180')} /></span></span></button>
        <label className="text-xs text-muted-foreground">Name<Input className="mt-1 h-9 text-base text-foreground" maxLength={40} value={d.name} onChange={e => { const name = e.target.value; setD(x => ({ ...x, name }), 'name') }} /></label>
        <button type="button" onClick={() => setTab('Roles')} className="flex items-center gap-2.5 text-left outline-none hover:bg-accent/50 focus-visible:ring-2 focus-visible:ring-ring">{skipper && <Face id={skipper.id} name={skipper.name} size={40} />}<span className="min-w-0"><span className="block text-xs text-muted-foreground">Captain{skipper && !lead.chosen && ', by the coaches'}</span><span className="flex items-center gap-1.5">{skipper && <Armband />}<b className="truncate text-[15px] font-semibold">{skipper ? surname(skipper.name) : 'Nobody named'}</b></span><span className="block text-xs text-primary">Captain and takers</span></span></button>
        <div><p className="text-xs text-muted-foreground">Line-up level</p><p className="num text-[26px] font-bold leading-tight" style={{ color: levels.length ? levelColor(levels.reduce((a, b) => a + b, 0) / levels.length) : undefined }}>{levels.length ? (levels.reduce((a, b) => a + b, 0) / levels.length).toFixed(1) : '-'}</p><p className="text-xs text-muted-foreground">Average in these positions</p></div>
        <div><p className="text-xs text-muted-foreground">Familiarity</p><p className="num text-[26px] font-bold leading-tight">{pct(view.familiarity)}</p><span className="mt-1 block h-1.5 bg-input"><span className="block h-full" style={{ width: pct(view.familiarity), background: view.familiarity > 0.8 ? 'var(--good)' : view.familiarity > 0.55 ? 'var(--warn)' : 'var(--bad)' }} /></span></div>
      </section>
      {shapes && <Panel flush title="Choose a formation"><FormationPicker formations={meta.formations} current={d.tactic.formation} onPick={formation} /></Panel>}
      <div className="grid items-start gap-3 xl:grid-cols-[minmax(480px,1.05fr)_minmax(0,1fr)] land:grid-cols-2">
        <Panel flush className="land:[&>header]:order-last" title={<Segmented label="Phase of play" value={phase} onChange={p => { setPhase(p); setTour(false) }} options={PHASES.map(([v, l]) => ({ value: v as string, label: l }))} />} action={<Button size="sm" variant="secondary" aria-pressed={tour} onClick={() => { setTour(!tour); if (!tour) setPhase(TOUR[0]) }}>{tour ? <Pause /> : <Play />}<span className="land:sr-only">{tour ? 'Stop' : 'Play phases'}</span></Button>}>
          <div className="land:hidden flex min-h-9 flex-wrap items-center gap-x-5 border-b border-line px-3 py-1 text-sm">{shape && facts ? <><b className="num text-xl">{shape.label}</b><span className={facts.ours ? 'text-good' : 'text-bad'}>{facts.ours ? 'You have the ball' : 'They have the ball'}</span><span className="text-muted-foreground"><b className="num text-base text-foreground">{facts.width} m</b> wide</span><span className="text-muted-foreground"><b className="num text-base text-foreground">{facts.length} m</b> long</span>{facts.side !== null && <span className="text-muted-foreground"><b className="num text-base text-foreground">{facts.side}</b> {facts.ours ? 'ahead of the ball' : 'behind the ball'}</span>}</> : <span className="text-muted-foreground">Drag a player to a new place, or select one to change the role.</span>}</div>
          <TacticBoard slots={d.tactic.slots} tokens={tokens} codes={d.tactic.slots.map(s => roleCode(s.role))} shape={shape} ball={BALL[phase]} selected={slot} onSelect={i => { setSlot(i); setTab('Player') }} color={squad.primaryColor} maxFromTop={330} onDropPlayer={assign}
            onMove={(i, x, y) => setTactic({ formation: 'Custom', slots: d.tactic.slots.map((s, k) => (k === i ? { ...s, x, y } : s)) })} />
          {phone && slot !== null && <div role="status" className="flex items-center gap-3 border-t border-line bg-accent/50 px-3 py-2"><span className="min-w-0 flex-1 text-sm"><b className="block truncate font-semibold">{tokens[slot]?.name ?? 'Empty place'}</b><span className="text-xs text-muted-foreground">Tap a substitute to bring them in here</span></span><Button variant="secondary" onClick={() => editor.current?.scrollIntoView({ behavior: 'smooth', block: 'start' })}>Role and options</Button></div>}
          <div className="border-t border-line bg-raise px-3 py-2"><p className="mb-1.5 text-xs text-muted-foreground"><b className="text-sm font-semibold text-foreground">Bench</b> {d.bench.length} of {BENCH}. {phone ? slot === null ? 'Tap a player on the pitch, then the substitute who should replace them.' : 'Tap one to put them in the selected place.' : `Drag a player onto the pitch${slot === null ? '' : ', or click one to put them in the selected place'}.`}</p>
            <ul className="grid grid-cols-[repeat(auto-fill,minmax(128px,1fr))] gap-1">{benched.map(p => <li key={p.id}><button type="button" draggable onDragStart={e => { e.dataTransfer.setData('text/player', String(p.id)); e.dataTransfer.effectAllowed = 'move' }} onClick={() => (slot === null ? setTab('Squad') : assign(slot, p.id))} title={p.name} className={cn('flex w-full cursor-grab items-center gap-2 border bg-card px-1.5 py-1 text-left outline-none hover:border-primary focus-visible:ring-2 focus-visible:ring-ring active:cursor-grabbing', out(p) ? 'border-bad' : 'border-input')}><Face id={p.id} name={p.name} size={26} /><span className="min-w-0 flex-1"><span className="block truncate text-[13px] font-medium leading-tight">{surname(p.name)}</span><span className={cn('block text-xs', out(p) ? 'text-bad' : 'text-muted-foreground')}>{out(p) ?? p.positions.split(',')[0]}</span></span><b className="num text-[17px]" style={{ color: levelColor(p.ability) }}>{Math.round(p.ability)}</b></button></li>)}
              {d.bench.length < BENCH && <li><button type="button" onClick={() => setTab('Squad')} className="flex h-full min-h-10 w-full items-center justify-center gap-1 border border-dashed border-input text-xs text-muted-foreground outline-none hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring"><Plus className="size-3.5" />Add to bench</button></li>}</ul></div>
          {warnings.length > 0 && <ul className="border-t border-line px-3 py-2 text-sm">{warnings.map(w => <li key={w} className="flex gap-2 py-0.5 text-warn"><AlertTriangle className="mt-0.5 size-4 shrink-0" />{w}</li>)}</ul>}
        </Panel>
        <div ref={editor} className="contents land:sticky! land:top-[46px] land:block! land:min-w-0 max-md:block max-md:min-w-0 max-md:scroll-mt-[calc(env(safe-area-inset-top)+4.5rem)]"><Panel title={<Segmented label="Edit" value={tab} onChange={setTab} options={['Team', 'Player', 'Roles', 'Squad'].map(v => ({ value: v, label: v === 'Team' ? 'Instructions' : v === 'Roles' ? 'Captain and takers' : v }))} />} action={<Button size="sm" variant="secondary" disabled={pick.isPending} onClick={() => pick.mutate()}><Wand2 />Pick best team</Button>} className="xl:sticky xl:top-[66px] xl:max-h-[calc(100dvh-80px)]">
          <div className="land:max-h-[calc(100dvh-140px)] land:overflow-y-auto land:overscroll-contain xl:max-h-[calc(100dvh-145px)] xl:overflow-y-auto xl:pr-2">
            {tab === 'Team' && <Instructions value={d.tactic.instructions} saved={view.tactic.instructions} onChange={instructions => setTactic({ instructions })} />}
            {tab === 'Player' && (slot === null ? <p className="text-muted-foreground">Select a player on the pitch.</p> : <SlotPanel i={slot} position={positions[slot] ?? ''} d={d} byId={byId} fits={preview.data?.ratings[slot] ?? []} assign={pid => assign(slot, pid)} out={out}>
              <SlotEditor key={slot} slot={d.tactic.slots[slot]} position={positions[slot] ?? ''} onChange={s => setTactic({ slots: d.tactic.slots.map((x, k) => (k === slot ? s : x)) })} /></SlotPanel>)}
            {tab === 'Roles' && <Responsibilities squad={squad} xi={d.starters} />}
            {tab === 'Squad' && <div><p className="mb-2 text-sm text-muted-foreground">{phone ? 'Tap a player' : 'Drag a player onto the pitch, or click one'} to add them to the bench or take them off it. {d.bench.length} of {BENCH} places filled.</p><ul>{[...squad.players].filter(p => !d.starters.includes(p.id)).sort((a, b) => Number(d.bench.includes(b.id)) - Number(d.bench.includes(a.id)) || b.ability - a.ability).map(p => { const on = d.bench.includes(p.id); return <li key={p.id} draggable onDragStart={e => { e.dataTransfer.setData('text/player', String(p.id)); e.dataTransfer.effectAllowed = 'move' }}><button type="button" aria-pressed={on} disabled={!on && d.bench.length >= BENCH} onClick={() => toggleBench(p.id)} className={cn('flex w-full items-center gap-2.5 border-b border-line/60 px-2 py-1 text-left text-sm hover:bg-accent/60 disabled:opacity-50', on && 'bg-primary/10')}><Check className={cn('size-4 text-primary', !on && 'invisible')} /><Face id={p.id} name={p.name} size={24} /><span className="font-medium">{p.name}</span><Pos value={p.positions.split(',')[0]} />{out(p) && <span className="text-xs text-bad">{out(p)}</span>}<span className="ml-auto"><Condition value={p.condition} /></span><b className="num w-6 text-right text-[16px]" style={{ color: levelColor(p.ability) }}>{Math.round(p.ability)}</b></button></li> })}</ul></div>}
          </div>
        </Panel></div>
      </div>
    </div>
  )
}

function SlotPanel({ i, position, d, byId, fits, assign, out, children }: { i: number; position: string; d: Draft; byId: Map<number, SquadPlayer>; fits: Preview['ratings'][number]; assign: (id: number) => void; out: (p?: SquadPlayer) => string | undefined; children: React.ReactNode }) {
  const now = d.starters[i] === null ? undefined : byId.get(d.starters[i]!)
  return (
    <div className="flex flex-col gap-4">
      <div className="flex items-center gap-3">{now && <Face id={now.id} name={now.name} size={54} />}<div><p className="num text-2xl font-bold leading-tight">{now?.name ?? 'Empty place'}</p><p className="flex items-center gap-2 text-sm text-muted-foreground"><Pos value={position} />{now ? `${now.age} years, natural ${now.positions.split(',').join(', ')}` : 'Choose a player below'}</p></div></div>
      {children}
      <div><h3 className="mb-1 border-b border-line pb-1 text-[17px] font-semibold">Best options for this place</h3><ul>{fits.slice(0, 14).map(f => { const p = byId.get(f.player); if (!p) return null; const at = d.starters.indexOf(p.id), on = at === i; return (
        <li key={p.id}><button type="button" aria-pressed={on} onClick={() => !on && assign(p.id)} className={cn('flex w-full items-center gap-2.5 border-b border-line/60 px-1 py-1 text-left text-sm hover:bg-accent/60', on && 'bg-primary/10')}><Face id={p.id} name={p.name} size={24} /><span className="font-medium">{p.name}</span><Pos value={p.positions.split(',')[0]} /><span className={cn('text-xs', out(p) ? 'text-bad' : 'text-muted-foreground')}>{out(p) ?? (on ? 'Here now' : at >= 0 ? 'Starts elsewhere' : d.bench.includes(p.id) ? 'Bench' : f.familiarity < 0.8 ? 'Unfamiliar position' : '')}</span><span className="ml-auto"><Condition value={p.condition} /></span><b className="num w-7 text-right text-[17px]" style={{ color: levelColor(f.rating) }}>{Math.round(f.rating)}</b></button></li>) })}</ul></div>
    </div>
  )
}
