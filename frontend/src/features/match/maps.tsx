import { useState } from 'react'

import { Pitch } from '@/components/pitch'
import { surname } from '@/lib/format'
import type { Report, Shot, Track } from '@/types/api'

const COLOR = ['#3987e5', '#c9781d']
const OUT: Record<string, string> = { GOAL: 'Goal', SAVED: 'Saved', BLOCKED: 'Blocked', OFF_TARGET: 'Off target', WOODWORK: 'Hit the woodwork' }

/** Home shots attack right, away shots attack left. Size is xG; goals are solid. */
export function ShotMap({ shots, name }: { shots: Shot[]; name: (id: number) => string }) {
  const [on, setOn] = useState<Shot | null>(null)
  return <div><Pitch label={`Shot map with ${shots.length} shots`}>{[...shots].sort((a, b) => Number(a.outcome === 'GOAL') - Number(b.outcome === 'GOAL') || b.xg - a.xg).map(s => {
    const x = s.side === 0 ? s.x : 105 - s.x, y = s.side === 0 ? s.y : 68 - s.y, goal = s.outcome === 'GOAL'
    return <g key={s.seq} tabIndex={0} role="button" aria-label={`${s.minute}' ${name(s.player)}, ${s.xg.toFixed(2)} xG, ${OUT[s.outcome] ?? s.outcome}`} onMouseEnter={() => setOn(s)} onFocus={() => setOn(s)} className="cursor-pointer outline-none"><circle cx={x} cy={y} r="3" fill="transparent" /><circle cx={x} cy={y} r={0.9 + Math.sqrt(s.xg) * 3} fill={COLOR[s.side]} fillOpacity={goal ? 1 : 0.28} stroke={goal ? '#fff' : COLOR[s.side]} strokeWidth={on?.seq === s.seq ? 0.8 : 0.35} />{goal && <circle cx={x} cy={y} r=".55" fill="#fff" />}</g>
  })}</Pitch><p className="min-h-6 pt-1.5 text-sm">{on ? <><b>{on.minute}' {name(on.player)}</b>, {on.xg.toFixed(2)} xG, {(OUT[on.outcome] ?? on.outcome).toLowerCase()}</> : <span className="text-muted-foreground">Circle size is chance quality. Solid with a white ring is a goal. Point at a shot for details.</span>}</p></div>
}

/** Average positions with a line for every pair that found each other often enough. */
export function PassNetwork({ links, tracks, side, info }: { links: { from: number; to: number; passes: number }[]; tracks: Track[]; side: number; info: (id: number) => { name: string; shirt: number | null } }) {
  const at = new Map(tracks.filter(t => t.side === side && t.started).map(t => [t.player, t]))
  const shown = links.filter(l => at.has(l.from) && at.has(l.to)), max = Math.max(1, ...shown.map(l => l.passes)), total = (id: number) => shown.reduce((n, l) => n + (l.from === id || l.to === id ? l.passes : 0), 0), most = Math.max(1, ...[...at.keys()].map(total))
  return <Pitch label="Passing network of the starting eleven">
    {shown.map(l => { const a = at.get(l.from)!, b = at.get(l.to)!; return <line key={`${l.from}-${l.to}`} x1={a.avgX} y1={a.avgY} x2={b.avgX} y2={b.avgY} stroke={COLOR[side]} strokeOpacity={0.15 + (0.65 * l.passes) / max} strokeWidth={0.3 + (2 * l.passes) / max}><title>{`${info(l.from).name} and ${info(l.to).name}: ${l.passes} passes`}</title></line> })}
    {[...at.values()].map(t => { const i = info(t.player); return <g key={t.player}><circle cx={t.avgX} cy={t.avgY} r={1.7 + 1.9 * Math.sqrt(total(t.player) / most)} fill={COLOR[side]} stroke="#0f2a24" strokeWidth=".5" /><text x={t.avgX} y={t.avgY + 0.95} fontSize="2.7" fontWeight="700" textAnchor="middle" fill="#fff" fontFamily="Barlow Condensed">{i.shirt}</text><text x={t.avgX} y={t.avgY + 5.9} fontSize="2.2" textAnchor="middle" fill="#dbe9e3" stroke="#0f2a24" strokeWidth=".5" paintOrder="stroke">{surname(i.name)}</text><title>{`${i.name}: ${total(t.player)} passes given and received in these links`}</title></g> })}
  </Pitch>
}

/** Seconds spent in each part of the pitch, attacking right. One hue, brighter means longer. */
export function HeatMap({ heat, label }: { heat: number[]; label: string }) {
  const max = Math.max(1, ...heat)
  return <Pitch label={label}>{heat.map((v, i) => v > 0 && <rect key={i} x={(i % 21) * 5} y={Math.floor(i / 21) * (68 / 14)} width="5.03" height={68 / 14 + 0.03} fill="#5ff0bd" opacity={0.85 * Math.pow(v / max, 0.7)}><title>{`${Math.round(v)} seconds`}</title></rect>)}<path d="M44 66h17m-3-1.6 3 1.6-3 1.6" stroke="#dbe9e3" strokeWidth=".4" fill="none" /></Pitch>
}

const MARK: Record<string, [string, string]> = { TACKLE: ['Tackle', 'M-1.1-1.1 1.1 1.1M1.1-1.1-1.1 1.1'], INTERCEPTION: ['Interception', 'M0-1.4 1.4 0 0 1.4-1.4 0z'], CLEARANCE: ['Clearance', 'M-1.2 1.1 0-1.3 1.2 1.1z'] }
export function DefensiveMap({ actions, side, name }: { actions: NonNullable<Report['defensive']>; side: number; name: (id: number) => string }) {
  const mine = actions.filter(a => a.side === side)
  return <div><Pitch label={`${mine.length} defensive actions`}>{mine.map((a, i) => <g key={i} transform={`translate(${a.x} ${a.y})`}><circle r="2.2" fill="transparent" /><path d={MARK[a.type][1]} fill={a.type === 'TACKLE' ? 'none' : COLOR[side]} fillOpacity=".45" stroke={COLOR[side]} strokeWidth=".55" /><title>{`${MARK[a.type][0]}, ${name(a.player)}`}</title></g>)}</Pitch>
    <ul className="flex gap-5 pt-1.5 text-xs text-muted-foreground">{Object.entries(MARK).map(([k, [l, p]]) => <li key={k} className="flex items-center gap-1.5"><svg viewBox="-2 -2 4 4" className="size-4"><path d={p} fill="none" stroke={COLOR[side]} strokeWidth=".6" /></svg>{l} {mine.filter(a => a.type === k).length}</li>)}</ul></div>
}

export function Momentum({ values, home, away }: { values: number[]; home: string; away: string }) {
  const max = Math.max(0.1, ...values.map(Math.abs)), n = Math.max(values.length, 18)
  return <svg viewBox={`0 0 ${n * 10} 60`} preserveAspectRatio="none" className="h-16 w-full" role="img" aria-label={`Momentum by five-minute period. Bars above the line favour ${home}, below favour ${away}.`}><line x2={n * 10} y1="30" y2="30" stroke="#2a3b5a" vectorEffect="non-scaling-stroke" />{values.map((v, i) => { const h = (Math.abs(v) / max) * 27; return <rect key={i} x={i * 10 + 1} width="8" y={v > 0 ? 30 - h : 30} height={h} fill={COLOR[v > 0 ? 0 : 1]}><title>{`${i * 5}–${i * 5 + 5} minutes: ${v > 0 ? home : away}`}</title></rect> })}</svg>
}

export function Commentary({ lines, names, level }: { lines: { seq: number; period: number; second: number; side: number; level: string; type: string; text: string }[]; names: string[]; level: 'KEY' | 'HIGHLIGHT' | 'DETAIL' }) {
  const rank = { KEY: 0, HIGHLIGHT: 1, DETAIL: 2 } as Record<string, number>
  const shown = lines.filter(l => rank[l.level] <= rank[level])
  return <ol reversed>{[...shown].reverse().slice(0, 400).map(l => <li key={l.seq + l.text} className={'flex gap-3 border-b border-line/60 px-3 py-1.5 text-[13.5px] ' + (l.type === 'GOAL' || /goal!/i.test(l.text) ? 'bg-good/15 font-semibold' : l.level === 'KEY' ? 'bg-raise font-medium' : '')} style={{ boxShadow: `inset 3px 0 0 ${l.side === 0 ? COLOR[0] : l.side === 1 ? COLOR[1] : 'transparent'}` }}><span className="num w-10 shrink-0 text-right text-[15px] text-muted-foreground">{clockOf(l)}</span><span>{l.text}<span className="sr-only">{names[l.side] ? ` (${names[l.side]})` : ''}</span></span></li>)}</ol>
}
const clockOf = (l: { second: number; period: number }) => { const m = Math.floor(l.second / 60) + 1, cap = [45, 90, 105, 120][l.period - 1] ?? 120; return m > cap ? `${cap}+${m - cap}'` : `${m}'` }
