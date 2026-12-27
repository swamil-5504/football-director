import { useState } from 'react'
import { useParams } from 'react-router'

import { useClub } from '@/components/fixture'
import { Crest } from '@/components/football'
import { Empty, Load, Panel, Segmented } from '@/components/ui-kit'
import { useApi, useMedia } from '@/lib/api'
import { PageTitle, SectionPlace } from '@/lib/sections'
import { ordinal, words } from '@/lib/format'
import { MonthList } from '@/pages/Fixtures'
import { SquadTable } from '@/pages/Squad'
import type { CompetitionRow, Credit, Fixture, HistoryRow, Squad, TeamSeason } from '@/types/api'

export function ClubPage() { const { clubId } = useParams(); return <View key={clubId} id={Number(clubId)} /> }

function View({ id }: { id: number }) {
  const c = useClub(), [tab, setTab] = useState('Squad'), media = useMedia().data, credits = useApi<Credit[]>('/media/credits').data
  return <Load q={useApi<Squad>(`/careers/${c.id}/squad?club=${id}`)}>{s => { const credit = (k: string) => credits?.find(x => x.kind === k && x.subject === s.name), ground = media?.stadiums[id]; return <div className="flex flex-col gap-3">
    <PageTitle>{s.name}</PageTitle><header className="relative overflow-hidden border border-line bg-card phone:rounded-xl land:hidden" style={{ borderTop: `4px solid ${s.primaryColor}` }}>{ground && <><img src={ground} alt="" className="absolute inset-0 size-full object-cover" /><div className="absolute inset-0 bg-[#0a111d]/70" /></>}
      <div className="relative flex flex-wrap items-center gap-6 px-6 py-7"><Crest id={id} code={s.code} primary={s.primaryColor} secondary={s.secondaryColor} size={104} /><div><h1 className="text-5xl font-bold leading-none">{s.name}</h1><p className="mt-2 text-[#d5deeb]">{s.stadium ?? 'Ground unknown'}{s.capacity ? `, ${s.capacity.toLocaleString('en-GB')} seats` : ''}{s.founded ? `. Founded ${s.founded}` : ''}</p></div></div>
      {ground && credit('STADIUM') && <p className="absolute bottom-1.5 right-2 bg-background/80 px-1.5 text-[11px] text-muted-foreground">Photo: {credit('STADIUM')!.author}, <a className="underline" target="_blank" rel="noreferrer" href={credit('STADIUM')!.page}>{credit('STADIUM')!.licence}</a></p>}</header>
    <Segmented label="Club section" value={tab} onChange={setTab} options={['Squad', 'Matches', 'Numbers', 'History'].map(v => ({ value: v, label: v }))} />
    <SectionPlace />
    {tab === 'Squad' && <Panel flush><SquadTable squad={s} /></Panel>}
    {tab === 'Matches' && <ClubMatches id={id} />}
    {tab === 'Numbers' && <Numbers id={id} />}
    {tab === 'History' && <History id={id} />}
  </div> }}</Load>
}

function ClubMatches({ id }: { id: number }) { const c = useClub(); return <Load q={useApi<Fixture[]>(`/careers/${c.id}/fixtures?club=${id}`)}>{fs => <MonthList list={fs} club={id} base={`/career/${c.id}`} />}</Load> }

const SHOW: [string, string][] = [['goals', 'Goals'], ['conceded', 'Goals conceded'], ['xg', 'Expected goals'], ['xga', 'Expected goals against'], ['shots', 'Shots'], ['shotsOnTarget', 'Shots on target'], ['possession', 'Possession %'], ['passAccuracy', 'Pass completion %'], ['progressivePasses', 'Progressive passes'], ['progressiveCarries', 'Progressive carries'], ['finalThirdEntries', 'Final-third entries'], ['boxEntries', 'Box entries'], ['highTurnovers', 'High turnovers'], ['ppda', 'PPDA'], ['setPieceXg', 'Set-piece xG'], ['counterXg', 'Counterattack xG'], ['fieldTilt', 'Field tilt %'], ['distanceKm', 'Distance (km)']]
const LOW = ['conceded', 'xga', 'ppda']
function Numbers({ id }: { id: number }) {
  const c = useClub(), list = useApi<CompetitionRow[]>(`/competitions?careerId=${c.id}`).data?.filter(k => k.type === 'LEAGUE') ?? []
  return <>{list.map(k => <LeagueNumbers key={k.id} season={k.seasonId} name={k.name} id={id} />)}</>
}
function LeagueNumbers({ season, name, id }: { season: number; name: string; id: number }) {
  const q = useApi<TeamSeason[]>(`/seasons/${season}/teams`), me = q.data?.find(t => t.clubId === id)
  if (!me) return null
  return <Panel title={`${name}, per match`} flush action={<span className="text-xs text-muted-foreground">{me.matches} matches</span>}><dl className="grid sm:grid-cols-2 xl:grid-cols-3">{SHOW.map(([k, l]) => { const all = q.data!.map(t => Number(t[k])).sort((a, b) => (LOW.includes(k) ? a - b : b - a)), r = all.indexOf(Number(me[k])) + 1; return <div key={k} className="grid grid-cols-[1fr_auto_5.5rem] items-center gap-3 border-b border-line/60 px-3 py-1.5 text-sm"><dt>{l}</dt><dd className="num text-xl font-semibold">{Number(me[k])}</dd><dd className="text-right text-xs text-muted-foreground">{ordinal(r)} of {all.length}</dd></div> })}</dl></Panel>
}
function History({ id }: { id: number }) {
  const c = useClub()
  return <Load q={useApi<{ leagues: HistoryRow[]; cups: { seasonYear: number; competition: string }[] }>(`/clubs/${id}/competition-history?careerId=${c.id}`)}>{h => <Panel title="Seasons in this world" flush>{h.leagues.length ? <table className="w-full text-sm"><thead className="text-xs text-muted-foreground"><tr className="border-b border-line [&>th]:h-8 [&>th]:px-3 [&>th]:text-left [&>th]:font-medium"><th>Season</th><th>League</th><th>Position</th><th>Points</th><th>Goals</th><th>Outcome</th></tr></thead><tbody>{h.leagues.map(r => <tr key={`${r.seasonYear}`} className="border-b border-line/60 [&>td]:h-9 [&>td]:px-3"><td>{r.seasonYear}/{String(r.seasonYear! + 1).slice(2)}</td><td>{r.competition}</td><td className="num text-lg font-semibold">{ordinal(r.finalPosition)}</td><td>{r.points}</td><td>{r.goalsFor}–{r.goalsAgainst}</td><td>{[r.champion && 'Champions', r.promoted && 'Promoted', r.relegated && 'Relegated', r.qualification && words(r.qualification), ...h.cups.filter(x => x.seasonYear === r.seasonYear).map(x => `Won the ${x.competition}`)].filter(Boolean).join(', ') || '–'}</td></tr>)}</tbody></table> : <Empty>History starts with the first completed season of this career.</Empty>}</Panel>}</Load>
}
