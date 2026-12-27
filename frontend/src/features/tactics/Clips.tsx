import { Pause, Play } from 'lucide-react'
import { useEffect, useState } from 'react'

import { along, ballAt, passes, type Key, type Scene } from '@/features/tactics/scenes'
import { cn } from '@/lib/utils'

const SECONDS = 4.5, HIGH = 60
/** Late enough that every movement is finished: what is shown when the clips stand still. */
const END = 0.95

/** One moment of a scene, attacking upwards like the tactic board. Dashed lines show the way each player goes, white lines the passes. */
export function Pitch({ s, t }: { s: Scene; t: number }) {
  const Y = (x: number) => s.from + HIGH - x, [bx, by] = ballAt(s, t)
  const man = (k: Key[], i: number, ours: boolean) => {
    const [x, y] = along(k, t), star = ours && s.star?.includes(i), dim = ours && s.star && !star
    return <g key={(ours ? 'u' : 't') + i}>
      {k.length > 1 && <polyline points={k.map(p => `${p[2]},${Y(p[1])}`).join(' ')} fill="none" stroke={ours ? '#4fd1a5' : '#f0616d'} strokeOpacity={0.45} strokeWidth={0.6} strokeDasharray="1.6 1.4" />}
      <circle cx={y} cy={Y(x)} r={2.3} fill={ours ? '#4fd1a5' : '#f0616d'} fillOpacity={dim ? 0.5 : 1} stroke={star ? '#ffffff' : '#0a111d'} strokeWidth={star ? 0.9 : 0.4} />
    </g>
  }
  return <svg viewBox={`0 0 68 ${HIGH}`} aria-hidden className="block w-full">
    <rect width={68} height={HIGH} fill="#0f2a24" />
    <g fill="none" stroke="#4a7a6b" strokeWidth={0.4}><rect x={0.2} y={Y(105)} width={67.6} height={105} /><path d={`M0 ${Y(52.5)}H68`} /><circle cx={34} cy={Y(52.5)} r={9.15} />
      {[[105, 88.5, 99.5], [16.5, 0, 0]].map(([top, , six], i) => <g key={top}><rect x={13.84} y={Y(top)} width={40.32} height={16.5} /><rect x={24.84} y={i ? Y(5.5) : Y(105)} width={18.32} height={i ? 5.5 : 105 - six} /></g>)}
      <path d={`M30.34 ${Y(105)}h7.32M30.34 ${Y(0)}h7.32`} stroke="#e6ebf3" strokeWidth={1} /></g>
    {s.zone && <rect x={s.zone.y0 ?? 0} y={Y(s.zone.x1)} width={(s.zone.y1 ?? 68) - (s.zone.y0 ?? 0)} height={s.zone.x1 - s.zone.x0} fill="#f2b84b" fillOpacity={0.14} />}
    {passes(s).map(([a, b], i) => <path key={i} d={`M${a[1]} ${Y(a[0])}L${b[1]} ${Y(b[0])}`} stroke="#ffffff" strokeOpacity={0.4} strokeWidth={0.5} />)}
    {s.them.map((k, i) => man(k, i, false))}{s.us.map((k, i) => man(k, i, true))}
    <circle cx={by} cy={Y(bx)} r={1.25} fill="#ffffff" stroke="#0a111d" strokeWidth={0.4} />
  </svg>
}

export interface Clip { id: string; label: string; scene: Scene; on?: boolean; note?: string; pick?: () => void }

/**
 * The choices of one instruction next to each other, playing in step. Choosing a clip chooses the setting.
 * @param film starts from the beginning whenever this changes
 * @param wide text beside each picture, for a low strip
 */
export function Clips({ clips, title, film, wide }: { clips: Clip[]; title: string; film?: string; wide?: boolean }) {
  const [playing, setPlaying] = useState(() => !globalThis.matchMedia?.('(prefers-reduced-motion: reduce)').matches), [t, setT] = useState(playing ? 0 : END)
  useEffect(() => {
    if (!playing) return
    let id = 0, start: number | null = null
    const f = (now: number) => { start ??= now; setT(((now - start) / 1000 / SECONDS) % 1); id = requestAnimationFrame(f) }
    id = requestAnimationFrame(f)
    return () => cancelAnimationFrame(id)
  }, [playing, film])
  return <section aria-label={title} className="w-full border border-line bg-background p-2">
    <div className="grid gap-2" style={{ gridTemplateColumns: `repeat(auto-fit, minmax(${wide ? 210 : clips.length > 2 ? 118 : 150}px, 1fr))` }}>{clips.map(c => {
      const inside = <><span className={cn('block shrink-0', wide ? 'w-[46%] max-w-52' : 'w-full')}><Pitch s={c.scene} t={t} /></span><span className={cn('block min-w-0 flex-1 px-1.5 py-1', !wide && 'w-full')}><span className="flex flex-wrap justify-between gap-x-2 text-[13px] font-semibold"><span>{c.label}</span>{(c.note ?? (c.on && 'Now')) && <span className={cn('text-xs font-normal', c.on ? 'text-primary' : 'text-muted-foreground')}>{c.note ?? 'Now'}</span>}</span><span className="block text-xs leading-snug text-muted-foreground">{c.scene.text}</span></span></>
      const look = cn('flex justify-start border text-left', wide ? 'items-start' : 'max-w-64 flex-col', c.on ? 'border-primary' : 'border-input')
      return c.pick ? <button key={c.id} type="button" aria-pressed={!!c.on} onClick={c.pick} className={cn(look, 'outline-none hover:bg-accent/50 focus-visible:ring-2 focus-visible:ring-ring')}>{inside}</button> : <div key={c.id} className={look}>{inside}</div>
    })}</div>
    <div className="mt-1.5 flex items-center justify-between gap-2 text-xs text-muted-foreground"><span><span className="text-good">Green</span> is your team, <span className="text-bad">red</span> the opponent. Simplified to show the idea.</span>
      <button type="button" onClick={() => { setPlaying(p => !p); if (playing) setT(END) }} className="flex shrink-0 items-center gap-1 hover:text-foreground">{playing ? <Pause className="size-3.5" /> : <Play className="size-3.5" />}{playing ? 'Stop' : 'Play'}</button></div>
  </section>
}
