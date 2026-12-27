import { Trophy } from 'lucide-react'
import { Link } from 'react-router'

import { ClubLink, Crest, PlayerLink, zoneColor, ZoneKey } from '@/components/football'
import { useClub } from '@/components/fixture'
import { Empty, Load, Panel } from '@/components/ui-kit'
import { useApi } from '@/lib/api'
import { ordinal, signed, stageName, words } from '@/lib/format'
import { cn } from '@/lib/utils'
import type { Leader, LeagueTable, SeasonReview } from '@/types/api'

type League = NonNullable<SeasonReview['league']>

const headline = (l: League) => l.champion ? `Champions of the ${l.competition}` : `${ordinal(l.position)} in the ${l.competition}`
const outcome = (l: League) => [
  l.promoted ? 'Promoted.' : l.relegated ? 'Relegated.' : null, l.qualification ? `Qualified for the ${words(l.qualification)}.` : null,
  l.target ? l.position <= l.target ? `The board asked for ${ordinal(l.target)} or better and got it.` : `The board had asked for ${ordinal(l.target)} or better.` : null,
].filter(Boolean).join(' ')

/** The final table, the points and everything that was won. The next season waits for the button above. */
export function Season() {
  const c = useClub(), q = useApi<SeasonReview>(`/careers/${c.id}/season-review`)
  return <Load q={q}>{r => {
    const l = r.league
    return (
      <div className="flex flex-col gap-3">
        <header className="border border-line bg-card px-5 py-4" style={{ boxShadow: `inset 4px 0 0 ${c.primaryColor}` }}>
          <p className="text-sm text-muted-foreground">{r.over ? `Season ${r.label} is over` : `Season ${r.label} so far`}</p>
          <h1 className="text-[40px] font-bold leading-tight">{l ? headline(l) : c.club}</h1>
          {l && <>{r.over && <p className="text-muted-foreground">{outcome(l)}</p>}
            <dl className="mt-3 flex flex-wrap gap-x-8 gap-y-2">{([['Points', l.points], ['Played', l.played], ['Won', l.wins], ['Drawn', l.draws], ['Lost', l.losses], ['Goals', `${l.goalsFor}–${l.goalsAgainst}`], ['Difference', signed(l.goalsFor - l.goalsAgainst)]] as const).map(([k, v]) => <div key={k}><dt className="text-xs text-muted-foreground">{k}</dt><dd className="num text-3xl font-semibold leading-tight">{v}</dd></div>)}</dl></>}
        </header>
        <Trophies won={r.honours.filter(h => h.winnerId === c.clubId)} over={r.over} career={c.id} />
        <div className="grid items-start gap-3 xl:grid-cols-[1.5fr_1fr]">
          {l ? <Final league={l} club={c.clubId} over={r.over} /> : <Empty>Your club has no league table this season.</Empty>}
          <div className="flex flex-col gap-3">
            <Panel title="Your cups" flush>{r.cups.length ? <ul>{r.cups.map(f => <li key={f.id} className="flex items-center gap-3 border-b border-line/60 px-3 py-2 text-sm last:border-0"><span className="min-w-0 flex-1 font-medium">{f.cup}</span><span className={cn('text-muted-foreground', f.won && 'font-semibold text-good')}>{f.won ? 'Winners' : `Last match: ${stageName(f)}`}</span></li>)}</ul> : <Empty>No cup matches this season.</Empty>}</Panel>
            <Panel title="Your best players" flush>{r.players.length ? <table className="w-full text-sm"><thead className="bg-raise text-xs text-muted-foreground"><tr><th className="px-3 py-1.5 text-left font-medium">Player</th><th className="px-2 text-right font-medium">Matches</th><th className="px-2 text-right font-medium">Goals</th><th className="px-2 text-right font-medium">Assists</th><th className="px-3 text-right font-medium">Rating</th></tr></thead><tbody>{r.players.map(p => <tr key={p.id} className="border-t border-line/60"><td className="px-3 py-1.5"><PlayerLink id={p.id}>{p.name}</PlayerLink></td><td className="num px-2 text-right">{p.apps}</td><td className="num px-2 text-right">{p.goals}</td><td className="num px-2 text-right">{p.assists}</td><td className="num px-3 text-right font-semibold">{Number(p.rating).toFixed(2)}</td></tr>)}</tbody></table> : <Empty>Nobody has played yet.</Empty>}</Panel>
            {l && <Scorers season={l.seasonId} />}
            <Panel title="Winners" flush><ul>{r.honours.map(h => <li key={h.seasonId} className="flex items-center gap-3 border-b border-line/60 px-3 py-1.5 text-sm last:border-0"><Link to={`/career/${c.id}/competitions/${h.competitionId}`} className="min-w-0 flex-1 truncate text-muted-foreground hover:underline">{h.competition}</Link>
              {h.winnerId ? <><Crest id={h.winnerId} code={h.code} primary={h.primaryColor} secondary={h.secondaryColor} size={20} /><ClubLink id={h.winnerId} className={cn(h.winnerId === c.clubId && 'font-semibold')}>{h.winner}</ClubLink><span className="num w-14 text-right text-muted-foreground">{h.points != null ? `${h.points} pts` : ''}</span></> : <span className="text-muted-foreground">Not decided</span>}</li>)}</ul></Panel>
          </div>
        </div>
      </div>)
  }}</Load>
}

/** Every competition the club won this season. A season without one says so only when it is over. */
function Trophies({ won, over, career }: { won: SeasonReview['honours']; over: boolean; career: number }) {
  if (!won.length) return over ? <p className="border border-line bg-card px-5 py-3 text-sm text-muted-foreground">No trophies this season.</p> : null
  return <section aria-labelledby="trophies" className="border border-[#e3b341]/60 bg-[#e3b341]/10 px-5 py-4">
    <h2 id="trophies" className="text-xl font-semibold text-[#f0c75e]">{won.length === 1 ? 'Trophy won' : `${won.length} trophies won`}</h2>
    <ul className="mt-3 flex flex-wrap gap-x-10 gap-y-4">{won.map(h => <li key={h.seasonId} className="flex items-center gap-3">
      <Trophy aria-hidden className="size-10 shrink-0 text-[#f0c75e]" strokeWidth={1.5} />
      <span><Link to={`/career/${career}/competitions/${h.competitionId}`} className="block text-lg font-semibold leading-tight hover:underline">{h.competition}</Link>
        <span className="text-sm text-muted-foreground">{h.type === 'LEAGUE' ? `Champions${h.points != null ? ` with ${h.points} points` : ''}` : 'Winners'}</span></span></li>)}</ul>
  </section>
}

function Final({ league, club, over }: { league: League; club: number; over: boolean }) {
  return <Load q={useApi<LeagueTable>(`/seasons/${league.seasonId}/table`)}>{t => <Panel title={`${league.competition}, ${over ? 'final table' : 'table'}`} flush>
    <div className="overflow-x-auto"><table className="w-full text-sm"><thead className="bg-raise text-xs text-muted-foreground"><tr><th className="w-10 px-3 py-1.5 text-right font-medium">#</th><th className="px-2 text-left font-medium">Club</th>{['P', 'W', 'D', 'L', 'GF', 'GA', 'GD'].map(h => <th key={h} className="px-2 text-right font-medium">{h}</th>)}<th className="px-3 text-right font-medium">Points</th></tr></thead>
      <tbody>{t.rows.map(r => <tr key={r.clubId} aria-current={r.clubId === club || undefined} className={cn('border-t border-line/60', r.clubId === club && 'bg-accent/60 font-semibold')}>
        <td className="num px-3 py-1.5 text-right" style={{ boxShadow: `inset 3px 0 0 ${zoneColor(r.zone)}` }}>{r.position}</td>
        <td className="px-2"><span className="flex items-center gap-2.5"><Crest id={r.clubId} code={r.code} primary={r.primary} secondary={r.secondary} size={22} /><ClubLink id={r.clubId}>{r.club}</ClubLink></span></td>
        {[r.played, r.wins, r.draws, r.losses, r.goalsFor, r.goalsAgainst, signed(r.goalDifference)].map((v, i) => <td key={i} className="num px-2 text-right">{v}</td>)}<td className="num px-3 text-right text-base font-bold">{r.points}</td></tr>)}</tbody></table></div>
    <div className="px-3 py-3"><ZoneKey zones={t.zones} /></div></Panel>}</Load>
}

function Scorers({ season }: { season: number }) {
  return <Load q={useApi<Leader[]>(`/seasons/${season}/top-scorers`)}>{l => <Panel title="Top scorers in the league" flush>{l.length ? <ol>{l.slice(0, 5).map(p => <li key={p.id} className="flex items-center gap-3 border-b border-line/60 px-3 py-1.5 text-sm last:border-0"><span className="min-w-0 flex-1"><PlayerLink id={p.id}>{p.name}</PlayerLink> <span className="text-muted-foreground">{p.club}</span></span><span className="num font-semibold">{p.total}</span></li>)}</ol> : <Empty>No goals yet.</Empty>}</Panel>}</Load>
}
