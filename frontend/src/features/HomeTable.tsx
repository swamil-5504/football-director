import { useLayoutEffect, useRef, useState } from 'react'
import { Link } from 'react-router'

import { useClub } from '@/components/fixture'
import { ClubLink, Crest, FormGuide, zoneColor, ZoneKey } from '@/components/football'
import { Load, Panel, Segmented } from '@/components/ui-kit'
import { useApi } from '@/lib/api'
import { ordinal, signed } from '@/lib/format'
import { nightOf } from '@/lib/night'
import { cn } from '@/lib/utils'
import type { LeagueTable, Portal } from '@/types/api'

interface Row { position: number; clubId: number; club: string; code: string; primary: string; secondary: string; played: number; goalDifference: number; points: number; form: string | string[]; zone?: string | null }

/** The table that matters for the next match: before a European night that competition's, otherwise the league's. The other one is a click away. */
export function HomeTable({ p, base }: { p: Portal; base: string }) {
  const next = p.upcoming[0], europe = [...p.upcoming, ...p.recent].find(f => f.competitionType === 'EUROPE'), wanted = next?.competitionType === 'EUROPE' ? 'EUROPE' : 'LEAGUE'
  // A choice holds until the next match is another one.
  const [chosen, setChosen] = useState<{ match?: number; view: 'LEAGUE' | 'EUROPE' }>(), view = !europe ? 'LEAGUE' : chosen && chosen.match === next?.id ? chosen.view : wanted
  const title = europe ? <Segmented label="Table" value={view} onChange={v => setChosen({ match: next?.id, view: v })} options={(wanted === 'EUROPE' ? ['EUROPE', 'LEAGUE'] as const : ['LEAGUE', 'EUROPE'] as const).map(v => ({ value: v, label: v === 'EUROPE' ? europe.competition : p.standing?.competition ?? 'League' }))} /> : p.standing?.competition ?? 'League'
  if (view === 'EUROPE' && europe) return <div data-night={nightOf(europe)} className="text-foreground"><European season={europe.seasonId} title={title} href={`${base}/competitions/${europe.competitionId}`} /></div>
  return <Panel title={title} flush action={p.standing && p.standing.played > 0 && <Place position={p.standing.position} clubs={p.standing.clubs} />}>
    <Rows rows={p.table.map(r => ({ ...r, club: r.name, primary: r.primaryColor, secondary: r.secondaryColor, points: r.officialPoints, form: r.form ?? '' }))} /></Panel>
}

const Place = ({ position, clubs }: { position: number; clubs: number }) => <span className="whitespace-nowrap text-xs text-muted-foreground">{ordinal(position)} of {clubs}</span>

function European({ season, title, href }: { season: number; title: React.ReactNode; href: string }) {
  const c = useClub(), q = useApi<LeagueTable>(`/seasons/${season}/table`), me = q.data?.rows.find(r => r.clubId === c.clubId)
  return <Panel title={title} flush action={me && me.played > 0 && <Place position={me.position} clubs={q.data!.rows.length} />}><Load q={q}>{t => <>
    <Rows rows={t.rows.map(r => ({ ...r, form: r.form.lastFive }))} />
    <div className="flex flex-wrap items-center justify-between gap-2 border-t border-line px-3 py-2"><ZoneKey zones={t.zones} /><Link to={href} className="text-xs text-muted-foreground hover:text-foreground">Matches and knockout rounds</Link></div></>}</Load></Panel>
}

function Rows({ rows }: { rows: Row[] }) {
  const c = useClub(), box = useRef<HTMLDivElement>(null), mine = useRef<HTMLTableRowElement>(null)
  // A long table opens at the user's own club.
  useLayoutEffect(() => { const b = box.current, r = mine.current; if (b && r) b.scrollTop = Math.max(0, r.offsetTop - b.clientHeight / 2) }, [rows.length])
  return <div ref={box} className="relative max-h-[560px] overflow-y-auto"><table className="w-full text-[13px]"><thead className="sticky top-0 z-10 bg-card text-xs text-muted-foreground"><tr className="border-b border-line [&>th]:h-7 [&>th]:font-medium"><th className="w-8 text-right">#</th><th className="pl-3 text-left">Club</th><th className="text-right">P</th><th className="text-right">GD</th><th className="px-3 text-right">Pts</th><th className="hidden pr-3 text-right sm:table-cell">Form</th></tr></thead>
    <tbody>{rows.map(r => <tr key={r.clubId} ref={r.clubId === c.clubId ? mine : undefined} className={cn('border-b border-line/60 [&>td]:h-[26px]', r.clubId === c.clubId && 'bg-primary/10 font-semibold')}><td className="text-right text-muted-foreground" style={r.zone ? { boxShadow: `inset 3px 0 0 ${zoneColor(r.zone)}` } : undefined}>{r.position}</td><td className="pl-3"><span className="flex items-center gap-2"><Crest id={r.clubId} code={r.code} primary={r.primary} secondary={r.secondary} size={18} /><ClubLink id={r.clubId} className="truncate">{r.club}</ClubLink></span></td><td className="text-right">{r.played}</td><td className="text-right">{signed(r.goalDifference)}</td><td className="px-3 text-right font-bold">{r.points}</td><td className="hidden pr-3 text-right sm:table-cell"><FormGuide form={r.form} /></td></tr>)}</tbody></table></div>
}
