import { useState, type ReactNode } from 'react'
import { Link, useParams } from 'react-router'

import { useMedia } from '@/lib/api'
import { ink, pct, words } from '@/lib/format'
import { cn } from '@/lib/utils'

/** A club's freely licensed badge, or a shield in its own colours when there is none. */
export function Crest({ id, code, primary, secondary, size = 22, className }: { id: number; code: string; primary: string; secondary: string; size?: number; className?: string }) {
  const src = useMedia().data?.badges[id]
  const [broken, setBroken] = useState(false)
  if (src && !broken) return <img src={src} alt="" width={size} height={size} onError={() => setBroken(true)} className={cn('shrink-0 object-contain', className)} style={{ width: size, height: size }} />
  return (
    <svg width={size} height={size} viewBox="0 0 40 40" aria-hidden className={cn('shrink-0', className)}>
      <path d="M4 4h32v17c0 9-8 14-16 16C12 35 4 30 4 21z" fill={primary} stroke={secondary} strokeWidth="2.5" />
      <text x="20" y="23.5" textAnchor="middle" fontSize="12.5" fontWeight="700" fontFamily="Barlow Condensed, sans-serif" fill={ink(primary)}>{code}</text>
    </svg>
  )
}

/** A real photograph where a free one exists, otherwise a neutral silhouette with initials. */
export function Face({ id, name, size = 30, className }: { id: number; name: string; size?: number; className?: string }) {
  const src = useMedia().data?.players[id]
  const [broken, setBroken] = useState(false)
  const box = cn('shrink-0 overflow-hidden rounded-[3px] bg-secondary', className)
  if (src && !broken) return <img src={src} alt="" loading="lazy" onError={() => setBroken(true)} className={cn(box, 'object-cover object-[50%_12%]')} style={{ width: size, height: size * 1.15 }} />
  const initials = name.split(/[\s-]+/).filter(Boolean).map(w => w[0]).filter((_, i, a) => i === 0 || i === a.length - 1).join('')
  return (
    <svg className={box} width={size} height={size * 1.15} viewBox="0 0 40 46" aria-hidden>
      <circle cx="20" cy="17" r="8.5" fill="#2c3f61" /><path d="M3 46c0-12 8-17 17-17s17 5 17 17z" fill="#2c3f61" />
      <text x="20" y="42" textAnchor="middle" fontSize="11" fontWeight="600" fill="#b6c3d9" fontFamily="Barlow Condensed, sans-serif">{initials.toUpperCase()}</text>
    </svg>
  )
}

export function useBase() { return `/career/${useParams().careerId}` }
export function PlayerLink({ id, children, className }: { id: number; children: ReactNode; className?: string }) { return <Link to={`${useBase()}/player/${id}`} className={cn('hover:text-primary hover:underline underline-offset-2', className)}>{children}</Link> }
export function ClubLink({ id, children, className }: { id: number; children: ReactNode; className?: string }) { return <Link to={`${useBase()}/club/${id}`} className={cn('hover:text-primary hover:underline underline-offset-2', className)}>{children}</Link> }

const RESULT = { W: ['bg-good text-primary-foreground', 'Win'], D: ['bg-input text-foreground', 'Draw'], L: ['bg-bad text-[#2a0509]', 'Loss'] } as const
/** Oldest on the left, latest on the right, everywhere in the game. */
export function FormGuide({ form, max = 5 }: { form: string | string[]; max?: number }) {
  const f = [...form].slice(-max) as (keyof typeof RESULT)[]
  if (!f.length) return <span className="text-muted-foreground">–</span>
  return <span className="inline-flex gap-[3px]" aria-label={'Form, oldest first: ' + f.map(x => RESULT[x][1]).join(', ')}>{f.map((x, i) => <span key={i} aria-hidden title={RESULT[x][1]} className={cn('num grid size-[17px] place-items-center rounded-[2px] text-[11px] font-bold', RESULT[x][0], i === f.length - 1 && 'outline outline-1 outline-offset-1 outline-muted-foreground/60')}>{x}</span>)}</span>
}

const ZONE: Record<string, string> = { CHAMPIONS_LEAGUE: '#3987e5', EUROPA_LEAGUE: '#c9781d', CONFERENCE_LEAGUE: '#19a874', PROMOTION: '#3987e5', PROMOTION_PLAYOFF: '#c9781d', RELEGATION_PLAYOFF: '#d98a92', RELEGATION: '#f0616d', KNOCKOUT: '#3987e5', KNOCKOUT_PLAYOFF: '#c9781d' }
export const zoneColor = (z: string | null) => (z ? ZONE[z] ?? '#93a1b8' : 'transparent')
export function ZoneKey({ zones }: { zones: { from: number; to: number; kind: string }[] }) {
  return <ul className="flex flex-wrap gap-x-5 gap-y-1 text-xs text-muted-foreground">{zones.map(z => <li key={z.kind} className="flex items-center gap-1.5"><span className="h-3 w-[3px]" style={{ background: zoneColor(z.kind) }} />{words(z.kind)} <span className="opacity-70">{z.from === z.to ? z.from : `${z.from}–${z.to}`}</span></li>)}</ul>
}

/** 1-100 values: brightness carries the level, so strong attributes stand out in a dense grid. */
export const levelColor = (v: number) => (v >= 85 ? '#5ff0bd' : v >= 78 ? '#4fd1a5' : v >= 70 ? '#c9e0a0' : v >= 60 ? '#dbe3ef' : v >= 48 ? '#93a1b8' : '#66748c')
export function Rating({ value, className }: { value: number | null; className?: string }) {
  if (value === null || value === undefined) return <span className="text-muted-foreground">–</span>
  const v = Number(value)
  return <span className={cn('num inline-block min-w-9 rounded-[2px] px-1 text-center text-[15px] font-semibold', v >= 7.5 ? 'bg-good/25 text-good' : v >= 6.7 ? 'bg-good/10 text-[#b9ecd9]' : v >= 6 ? 'bg-warn/12 text-warn' : 'bg-bad/15 text-bad', className)}>{v.toFixed(1)}</span>
}
export function Condition({ value }: { value: number }) {
  return <span className="inline-flex items-center gap-1.5" title={`Condition ${pct(value)}`}><span className="h-1.5 w-10 overflow-hidden rounded-full bg-input"><span className="block h-full rounded-full" style={{ width: pct(value), background: value > 0.85 ? 'var(--good)' : value > 0.7 ? 'var(--warn)' : 'var(--bad)' }} /></span><span className="w-8 text-right text-xs tabular-nums">{pct(value)}</span></span>
}
export const morale = (m: number) => (m > 0.85 ? 'Superb' : m > 0.74 ? 'Good' : m > 0.62 ? 'Fine' : m > 0.48 ? 'Low' : 'Poor')

const GROUPS: [RegExp, string][] = [[/^GK/, '#c9a13b'], [/^(CB|LB|RB|LWB|RWB)/, '#3987e5'], [/^(DM|CM|LM|RM)/, '#19a874'], [/./, '#d1605f']]
export function Pos({ value }: { value: string }) {
  const c = GROUPS.find(([r]) => r.test(value))![1]
  return <span className="num inline-block min-w-8 rounded-[2px] border-l-[3px] bg-secondary px-1 text-center text-[13px] font-semibold leading-[18px]" style={{ borderColor: c }}>{value}</span>
}

/** An uncertain level: the bar runs from 40 to 99 and shows how far apart the estimates are. */
export function Range({ low, high }: { low: number; high: number }) {
  const at = (v: number) => (100 * (Math.max(40, v) - 40)) / 59, mid = (low + high) / 2
  return <span className="inline-flex items-center gap-2"><span className="num w-[52px] text-[17px] font-semibold" style={{ color: levelColor(mid) }}>{low === high ? Math.round(low) : `${Math.round(low)}–${Math.round(high)}`}</span>
    <span aria-hidden className="relative h-1.5 w-20 bg-line"><span className="absolute inset-y-0" style={{ left: `${at(low)}%`, width: `max(3px, ${at(high) - at(low)}%)`, background: levelColor(mid) }} /></span></span>
}

/** The captain's armband, or the vice-captain's. */
export const Armband = ({ vice }: { vice?: boolean }) => <span role="img" aria-label={vice ? 'Vice-captain' : 'Captain'} title={vice ? 'Vice-captain' : 'Captain'} className={cn('num inline-grid h-[18px] min-w-[18px] shrink-0 place-items-center border px-0.5 text-[13px] font-bold leading-none', vice ? 'border-warn text-warn' : 'border-warn bg-warn text-background')}>{vice ? 'VC' : 'C'}</span>
