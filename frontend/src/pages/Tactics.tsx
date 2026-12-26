import { useMutation } from '@tanstack/react-query'
import { AlertTriangle, Check, Plus, Save, Trash2, Wand2 } from 'lucide-react'
import { useEffect, useMemo, useState } from 'react'
import { Link } from 'react-router'
import { toast } from 'sonner'

import { useClub } from '@/components/fixture'
import { Condition, Face, levelColor, Pos } from '@/components/football'
import { Load, Panel, Segmented } from '@/components/ui-kit'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Instructions } from '@/features/tactics/Instructions'
import { settleRole, SlotEditor, selectClass } from '@/features/tactics/SlotEditor'
import { Responsibilities } from '@/features/tactics/Takers'
import { TacticBoard, type Token } from '@/features/tactics/TacticBoard'
import { usePreview } from '@/features/tactics/usePreview'
import { call, post, queryClient, useApi, useMedia, useMeta } from '@/lib/api'
import { pct, surname } from '@/lib/format'
import { cn } from '@/lib/utils'
import type { Meta, Preview, SetPiecePlan, Squad, SquadPlayer, Tactic, TacticView } from '@/types/api'

const PHASES = [['BASE', 'Base'], ['BUILD_UP', 'Build-up'], ['ATTACK', 'Attack'], ['COUNTER', 'Counter'], ['DEFEND', 'Defend'], ['HIGH_PRESS', 'High press']] as const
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
  const c = useClub(), path = `/careers/${c.id}/tactics`, photos = useMedia().data?.players
  const [d, setD] = useState<Draft>(() => unsaved.get(view.id) ?? draftOf(view)), [slot, setSlot] = useState<number | null>(null), [phase, setPhase] = useState('BASE'), [tab, setTab] = useState('Team')
  const dirty = useMemo(() => JSON.stringify(d) !== JSON.stringify(draftOf(view)), [d, view])
  useEffect(() => { if (dirty) unsaved.set(view.id, d); else unsaved.delete(view.id) }, [dirty, d, view.id])
  const preview = usePreview(c.id, d.tactic), byId = useMemo(() => new Map(squad.players.map(p => [p.id, p])), [squad])
  const setTactic = (t: Partial<Tactic>) => setD(x => ({ ...x, tactic: { ...x.tactic, ...t } }))
  const positions = preview.data?.slotPositions ?? []

  // The backend decides which position a place on the pitch is; when that changes line, the role follows.
  useEffect(() => {
    if (!preview.data || preview.isPlaceholderData) return
    setD(x => { const slots = x.tactic.slots.map((s, i) => settleRole(meta, s, preview.data.slotPositions[i])); return slots.some((s, i) => s !== x.tactic.slots[i]) ? { ...x, tactic: { ...x.tactic, slots } } : x })
  }, [preview.data, preview.isPlaceholderData, meta])

  // Scouting reports say whether the active tactic answers the opponent, so they change with it.
  const refresh = () => queryClient.invalidateQueries({ predicate: q => q.queryKey[0] === path || String(q.queryKey[0]).includes('/scouting/') })
  const fail = (e: Error) => { toast.error(e.message) }
  const body = () => ({ name: d.name, tactic: { ...d.tactic, name: d.name }, starters: d.starters, bench: d.bench })
  const save = useMutation({ mutationFn: () => call<TacticView>('PUT', `${path}/${view.id}`, body()), onSuccess: async v => { setD(draftOf(v)); await refresh(); toast.success('Tactic saved') }, onError: fail })
  const copy = useMutation({ mutationFn: () => post<TacticView>(path, { ...body(), name: `${d.name.slice(0, 32)} copy` }), onSuccess: async v => { await refresh(); choose(v.id) }, onError: fail })
  const use = useMutation({ mutationFn: () => post(`${path}/${view.id}/activate`), onSuccess: async () => { await refresh(); toast.success(`${view.name} is now your match tactic`) }, onError: fail })
  const del = useMutation({ mutationFn: () => call('DELETE', `${path}/${view.id}`), onSuccess: async () => { choose(null); await refresh() }, onError: fail })
  const pick = useMutation({ mutationFn: () => post<{ starters: number[]; bench: number[] }>(`${path}/auto-pick`, d.tactic), onSuccess: p => setD(x => ({ ...x, ...p })), onError: fail })
  useEffect(() => { if (!dirty) return; const f = (e: BeforeUnloadEvent) => e.preventDefault(); addEventListener('beforeunload', f); return () => removeEventListener('beforeunload', f) }, [dirty])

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
  const formation = (name: string) => { const f = meta.formations.find(k => k.name === name)!; setTactic({ formation: name, slots: f.slots }); setPhase('BASE') }

  const out = (p?: SquadPlayer) => (p?.injury ? 'Injured' : p && p.suspendedMatches > 0 ? 'Suspended' : p && !p.registered ? 'Not registered' : undefined)
  // The armband goes to the first named captain in the line-up, as in a match.
  const captain = useApi<SetPiecePlan>(`/careers/${c.id}/set-pieces`).data?.captains.find(x => d.starters.includes(x))
  const tokens: (Token | null)[] = d.starters.map((pid, i) => { const p = pid === null ? undefined : byId.get(pid); return p ? { name: surname(p.name), shirt: p.shirt, photo: photos?.[p.id], rating: preview.data?.ratings[i]?.find(r => r.player === p.id)?.rating, warn: out(p), captain: p.id === captain } : null })
  const roleCode = (r: string) => meta.roles.find(x => x.id === r)?.code ?? ''
  const shape = phase === 'BASE' ? null : preview.data?.shapes[phase] ?? null
  const gaps = d.starters.filter(x => x === null).length, bad = d.starters.map(x => (x === null ? undefined : byId.get(x))).filter(p => out(p))
  const warnings = [...(gaps ? [`${gaps} ${gaps === 1 ? 'place is' : 'places are'} still empty.`] : []), ...bad.map(p => `${p!.name} is ${out(p)!.toLowerCase()} and will be replaced on matchday.`), ...(preview.data?.warnings ?? [])]
  return (
    <div className="flex flex-col gap-3">
      <div className="flex flex-wrap items-center gap-2">
        <h1 className="mr-3 text-3xl font-bold">Tactics</h1>
        <Segmented label="Tactic" value={view.id} disabled={dirty} options={all.map(t => ({ value: t.id, label: <span className="inline-flex items-center gap-1.5">{t.active && <Check className="size-3.5" aria-label="In use" />}{t.name}</span> }))} onChange={choose} />
        <Button variant="secondary" disabled={copy.isPending || all.length >= 8} onClick={() => copy.mutate()}><Plus />Copy as new</Button>
        <Link to={`/career/${c.id}/set-pieces`} className="text-sm text-muted-foreground underline underline-offset-4 hover:text-foreground">Set pieces</Link>
        <span className="ml-auto flex items-center gap-2">
          {dirty && <><span className="text-sm text-warn">Unsaved changes</span><Button variant="ghost" onClick={() => setD(draftOf(view))}>Undo all</Button></>}
          {!view.active && <><Button variant="secondary" disabled={dirty} onClick={() => use.mutate()}>Use in matches</Button><Button variant="ghost" size="icon" aria-label="Delete this tactic" onClick={() => del.mutate()}><Trash2 /></Button></>}
          <Button disabled={!dirty || save.isPending || !d.name.trim()} onClick={() => save.mutate()}><Save />Save tactic</Button>
        </span>
      </div>
      <div className="grid items-start gap-3 xl:grid-cols-[minmax(480px,1.12fr)_minmax(0,1fr)]">
        <Panel flush title={<Segmented label="Phase of play" value={phase} onChange={setPhase} options={PHASES.map(([v, l]) => ({ value: v as string, label: l }))} />} action={<span className="num text-2xl font-bold">{shape?.label ?? d.tactic.formation}</span>}>
          <TacticBoard slots={d.tactic.slots} tokens={tokens} codes={d.tactic.slots.map(s => roleCode(s.role))} shape={shape} selected={slot} onSelect={i => { setSlot(i); setTab('Player') }} color={squad.primaryColor}
            onMove={(i, x, y) => setTactic({ formation: 'Custom', slots: d.tactic.slots.map((s, k) => (k === i ? { ...s, x, y } : s)) })} />
          <p className="border-t border-line px-3 py-2 text-xs text-muted-foreground">{shape ? 'Where the engine places your players in this phase. Arrows start at the base position. Roles, duties and instructions change this shape.' : 'Drag a player to a new place. Select one to change the role or pick someone else.'}</p>
          {warnings.length > 0 && <ul className="border-t border-line px-3 py-2 text-sm">{warnings.map(w => <li key={w} className="flex gap-2 py-0.5 text-warn"><AlertTriangle className="mt-0.5 size-4 shrink-0" />{w}</li>)}</ul>}
        </Panel>
        <Panel title={<Segmented label="Edit" value={tab} onChange={setTab} options={['Team', 'Player', 'Bench', 'Captain'].map(v => ({ value: v, label: v === 'Team' ? 'Team instructions' : v === 'Captain' ? 'Captain and takers' : v }))} />} action={<Button size="sm" variant="secondary" disabled={pick.isPending} onClick={() => pick.mutate()}><Wand2 />Pick best team</Button>} className="xl:max-h-[calc(100dvh-140px)]">
          <div className="xl:max-h-[calc(100dvh-205px)] xl:overflow-y-auto xl:pr-2">
            {tab === 'Team' && <div className="flex flex-col gap-4"><div className="grid grid-cols-[1fr_1fr_auto] items-end gap-3"><label className="text-sm">Name<Input className="mt-1 h-8" maxLength={40} value={d.name} onChange={e => setD(x => ({ ...x, name: e.target.value }))} /></label><label className="text-sm">Formation<select className={cn(selectClass, 'mt-1')} value={meta.formations.some(f => f.name === d.tactic.formation) ? d.tactic.formation : ''} onChange={e => formation(e.target.value)}><option value="" disabled>Custom</option>{meta.formations.map(f => <option key={f.name}>{f.name}</option>)}</select></label><div className="text-right"><p className="text-xs text-muted-foreground">Familiarity</p><p className="num text-2xl font-bold leading-8">{pct(view.familiarity)}</p></div></div>
              <Instructions value={d.tactic.instructions} onChange={instructions => setTactic({ instructions })} /></div>}
            {tab === 'Player' && (slot === null ? <p className="text-muted-foreground">Select a player on the pitch.</p> : <SlotPanel i={slot} position={positions[slot] ?? ''} d={d} byId={byId} fits={preview.data?.ratings[slot] ?? []} assign={pid => assign(slot, pid)} out={out}>
              <SlotEditor slot={d.tactic.slots[slot]} position={positions[slot] ?? ''} onChange={s => setTactic({ slots: d.tactic.slots.map((x, k) => (k === slot ? s : x)) })} /></SlotPanel>)}
            {tab === 'Captain' && <Responsibilities squad={squad} />}
            {tab === 'Bench' && <div><p className="mb-2 text-sm text-muted-foreground">{d.bench.length} of {BENCH} places filled.</p><ul>{[...squad.players].filter(p => !d.starters.includes(p.id)).sort((a, b) => Number(d.bench.includes(b.id)) - Number(d.bench.includes(a.id)) || b.ability - a.ability).map(p => { const on = d.bench.includes(p.id); return <li key={p.id}><button type="button" aria-pressed={on} disabled={!on && d.bench.length >= BENCH} onClick={() => toggleBench(p.id)} className={cn('flex w-full items-center gap-2.5 border-b border-line/60 px-2 py-1 text-left text-sm hover:bg-accent/60 disabled:opacity-50', on && 'bg-primary/10')}><Check className={cn('size-4 text-primary', !on && 'invisible')} /><Face id={p.id} name={p.name} size={24} /><span className="font-medium">{p.name}</span><Pos value={p.positions.split(',')[0]} />{out(p) && <span className="text-xs text-bad">{out(p)}</span>}<span className="ml-auto"><Condition value={p.condition} /></span><b className="num w-6 text-right text-[16px]" style={{ color: levelColor(p.ability) }}>{Math.round(p.ability)}</b></button></li> })}</ul></div>}
          </div>
        </Panel>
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
