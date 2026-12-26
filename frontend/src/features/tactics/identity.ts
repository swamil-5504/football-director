import { choices, SECTIONS } from '@/features/tactics/settings'
import type { Meta, Preview, Tactic, TeamInstructions } from '@/types/api'

type Key = keyof TeamInstructions
const NAMES: { [K in Key]: (v: TeamInstructions[K]) => string | null } = {
  mentality: v => ['Very cautious', 'Cautious', null, 'Bold', 'Very bold'][v + 2], passing: v => (v === 'SHORT' ? 'Short passing' : v === 'DIRECT' ? 'Direct passing' : null),
  tempo: v => (v > 3 ? 'Fast tempo' : v < 3 ? 'Slow tempo' : null), width: v => (v > 3 ? 'Wide attack' : v < 3 ? 'Narrow attack' : null), focus: v => (v === 'CENTRE' ? 'Through the centre' : v === 'BALANCED' ? null : `Down the ${v.toLowerCase()}`),
  playOutFromBack: v => (v ? 'Builds from the back' : null), passIntoSpace: v => (v ? 'Balls into space' : null), workBallIntoBox: v => (v ? 'Works it into the box' : null), earlyCrosses: v => (v ? 'Early crosses' : null), overlap: v => (v ? 'Overlaps' : null), underlap: v => (v ? 'Underlaps' : null),
  onLoss: v => (v === 'COUNTER_PRESS' ? 'Counter-press' : v === 'REGROUP' ? 'Regroups' : null), onWin: v => (v === 'COUNTER' ? 'Fast counters' : v === 'HOLD_SHAPE' ? 'Keeps the ball after winning it' : null), distribution: v => (v === 'MIXED' ? null : v === 'CENTRE_BACKS' ? 'Keeper to centre-backs' : v === 'FULL_BACKS' ? 'Keeper to full-backs' : 'Keeper to striker'), distributeQuickly: v => (v ? 'Quick releases' : null),
  block: v => (v === 'HIGH' ? 'High press' : v === 'LOW' ? 'Low block' : null), line: v => (v === 'HIGH' ? 'High line' : v === 'DEEP' ? 'Deep line' : null), pressing: v => (v > 3 ? 'Intense pressing' : v < 3 ? 'Calm pressing' : null), defensiveWidth: v => (v > 3 ? 'Defends wide' : v < 3 ? 'Defends narrow' : null),
  trap: v => (v === 'OUTSIDE' ? 'Traps on the wing' : v === 'INSIDE' ? 'Traps in the centre' : null), marking: v => (v === 'MAN' ? 'Man-marking' : v === 'ZONAL' ? 'Zonal marking' : null), lineBehaviour: v => (v === 'STEP_UP' ? 'Line steps up' : v === 'DROP_OFF' ? 'Line drops off' : null), triggerPress: v => (v ? 'Pressing triggers' : null), preventShortGk: v => (v ? 'Blocks short goal kicks' : null),
}
/** What stands out about a team: every instruction that is not neutral, in plain words. */
export const traits = (t: TeamInstructions) => (Object.keys(NAMES) as Key[]).flatMap(key => { const text = (NAMES[key] as (v: unknown) => string | null)(t[key]); return text ? [{ key, text }] : [] })

/** The ready-made style a set of instructions is closest to. */
export function closest(styles: Meta['styles'], t: TeamInstructions) {
  return styles.map(s => ({ style: s, changes: (Object.keys(NAMES) as Key[]).filter(k => s.instructions[k] !== t[k]).length })).sort((a, b) => a.changes - b.changes).at(0) ?? null
}

export interface Change { label: string; from: string; to: string; key?: Key }
/** Every difference between two sets of instructions, named as on the screen. */
export const instructionChanges = (from: TeamInstructions, to: TeamInstructions): Change[] => SECTIONS.flatMap(s => s.items).filter(i => from[i.key] !== to[i.key]).map(i => {
  const name = (v: unknown) => choices(i).find(c => c.value === v)?.label ?? String(v)
  return { key: i.key, label: i.label, from: name(from[i.key]), to: name(to[i.key]) }
})
export function tacticChanges(from: { name: string; tactic: Tactic; starters: unknown[]; bench: unknown[] }, to: typeof from): Change[] {
  const out: Change[] = [], a = from.tactic, b = to.tactic, players = (n: number) => `${n} ${n === 1 ? 'player' : 'players'}`
  if (from.name !== to.name) out.push({ label: 'Name', from: from.name, to: to.name })
  if (a.formation !== b.formation) out.push({ label: 'Formation', from: a.formation, to: b.formation })
  const moved = b.slots.filter((s, i) => s.x !== a.slots[i].x || s.y !== a.slots[i].y).length, jobs = b.slots.filter((s, i) => s.role !== a.slots[i].role || s.duty !== a.slots[i].duty || [...s.instructions].sort().join() !== [...a.slots[i].instructions].sort().join()).length
  const picks = to.starters.filter((p, i) => p !== from.starters[i]).length, bench = to.bench.filter(p => !from.bench.includes(p)).length + from.bench.filter(p => !to.bench.includes(p)).length
  if (moved) out.push({ label: 'Positions', from: '', to: `${players(moved)} moved` })
  if (jobs) out.push({ label: 'Roles and duties', from: '', to: `${players(jobs)} changed` })
  if (picks) out.push({ label: 'Line-up', from: '', to: `${picks} ${picks === 1 ? 'place' : 'places'} changed` })
  if (bench) out.push({ label: 'Bench', from: '', to: `${players(bench)} in or out` })
  return [...out, ...instructionChanges(a.instructions, b.instructions)]
}

/** Where the engine puts the ball when it works out each shape (TeamPlan.shape), and who has it. */
export const BALL: Record<string, { x: number; ours: boolean }> = { BUILD_UP: { x: 16, ours: true }, ATTACK: { x: 76, ours: true }, COUNTER: { x: 48, ours: true }, DEFEND: { x: 42, ours: false }, HIGH_PRESS: { x: 88, ours: false } }
/** How much room the ten outfield players cover, and how many stand on the side of the ball that matters. */
export function shapeFacts(phase: string, shape: Preview['shapes'][string]) {
  const out = shape.points.slice(1), xs = out.map(p => p.x), ys = out.map(p => p.y), ball = BALL[phase]
  return { width: Math.round(Math.max(...ys) - Math.min(...ys)), length: Math.round(Math.max(...xs) - Math.min(...xs)), line: Math.round(Math.min(...xs)), side: ball ? (ball.ours ? out.filter(p => p.x > ball.x).length : out.filter(p => p.x < ball.x).length) : null, ours: ball?.ours ?? true }
}
