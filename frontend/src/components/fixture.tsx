import { useOutletContext } from 'react-router'
import { Link } from 'react-router'

import { Crest } from '@/components/football'
import { shortDate, stageName, time } from '@/lib/format'
import { useMedia } from '@/lib/api'
import { cn } from '@/lib/utils'
import type { Career, Fixture } from '@/types/api'

export const useClub = () => useOutletContext<Career>()
export const HomeCrest = ({ f, size }: { f: Fixture; size?: number }) => <Crest id={f.homeId} code={f.homeCode} primary={f.homePrimary} secondary={f.homeSecondary} size={size} />
export const AwayCrest = ({ f, size }: { f: Fixture; size?: number }) => <Crest id={f.awayId} code={f.awayCode} primary={f.awayPrimary} secondary={f.awaySecondary} size={size} />
export const score = (f: Fixture) => (f.homeGoals === null ? null : `${f.homeGoals}–${f.awayGoals}`)
export const extra = (f: Fixture) => (f.shootoutHome !== null && f.shootoutHome !== undefined ? `${f.shootoutHome}–${f.shootoutAway} on penalties` : f.extraTime ? 'after extra time' : f.resultType && !['NORMAL', 'PLAYED', 'SIMULATED'].includes(f.resultType) ? f.resultType.toLowerCase() : null)
export function resultFor(f: Fixture, club: number): 'W' | 'D' | 'L' | null {
  if (f.homeGoals === null) return null
  const d = (f.homeGoals - f.awayGoals!) * (f.homeId === club ? 1 : -1)
  return d > 0 ? 'W' : d < 0 ? 'L' : 'D'
}

/** One match from the point of view of the whole competition. */
export function MatchRow({ f, base, mine, dated }: { f: Fixture; base: string; mine?: number; dated?: boolean }) {
  const s = score(f), us = f.homeId === mine || f.awayId === mine, e = extra(f)
  return (
    <Link to={s ? `${base}/report/${f.id}` : `${base}/preview/${f.id}`} className={cn('grid grid-cols-[1fr_5rem_1fr] items-center gap-2 border-b border-line/70 px-3 py-1.5 text-sm hover:bg-accent/50', us && 'bg-primary/[0.07]')}>
      <span className="flex min-w-0 items-center justify-end gap-2 text-right"><span className={cn('truncate', f.homeId === mine && 'font-semibold')}>{f.home}</span><HomeCrest f={f} size={20} /></span>
      <span className="text-center">{s ? <span className="num text-lg font-bold">{s}</span> : f.status === 'POSTPONED' ? <span className="text-xs text-warn">Postponed</span> : f.status === 'CANCELLED' || f.status === 'ABANDONED' ? <span className="text-xs text-bad">{f.status === 'CANCELLED' ? 'Cancelled' : 'Abandoned'}</span> : <span className="text-xs text-muted-foreground">{dated ? shortDate(f.matchDate) : time(f.matchTime)}</span>}{e && <span className="block text-[11px] leading-tight text-muted-foreground">{e}</span>}</span>
      <span className="flex min-w-0 items-center gap-2"><AwayCrest f={f} size={20} /><span className={cn('truncate', f.awayId === mine && 'font-semibold')}>{f.away}</span></span>
    </Link>
  )
}

/** One match from the point of view of one club. */
export function ClubMatchRow({ f, club, base }: { f: Fixture; club: number; base: string }) {
  const home = f.homeId === club, r = resultFor(f, club), s = score(f)
  return (
    <Link to={s ? `${base}/report/${f.id}` : `${base}/preview/${f.id}`} className="grid grid-cols-[5.6rem_1.4rem_1fr_auto] items-center gap-2 border-b border-line/70 px-3 py-1.5 text-sm hover:bg-accent/50">
      <span className="text-xs text-muted-foreground">{shortDate(f.matchDate)}</span>
      <span className="num text-center font-semibold text-muted-foreground" title={home ? 'Home' : 'Away'}>{home ? 'H' : 'A'}</span>
      <span className="flex min-w-0 items-center gap-2">{home ? <AwayCrest f={f} size={20} /> : <HomeCrest f={f} size={20} />}<span className="truncate">{home ? f.away : f.home}</span><span className="hidden truncate text-xs text-muted-foreground xl:inline">{f.competition}{f.stage === 'LEAGUE' ? '' : ', ' + stageName(f).toLowerCase()}</span></span>
      {s ? <span className={cn('num min-w-14 rounded-[2px] px-1.5 text-center text-[16px] font-bold', r === 'W' ? 'bg-good/20 text-good' : r === 'L' ? 'bg-bad/15 text-bad' : 'bg-input/70')} title={r === 'W' ? 'Won' : r === 'L' ? 'Lost' : 'Drawn'}>{s}</span> : <span className="text-xs text-muted-foreground">{f.status === 'POSTPONED' ? 'Postponed' : time(f.matchTime)}</span>}
    </Link>
  )
}

/** The ground behind a match header, darkened with the colour of the competition so text stays readable. */
export function Ground({ f }: { f: Fixture }) {
  const img = useMedia().data?.stadiums[f.homeId]
  return !img || f.neutral ? null : <><img src={img} alt="" className="absolute inset-0 size-full object-cover" /><div className="absolute inset-0 bg-background/80" /></>
}
