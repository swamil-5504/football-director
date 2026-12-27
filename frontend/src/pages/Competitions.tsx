import { useMutation } from '@tanstack/react-query'
import { Gavel, Trophy } from 'lucide-react'
import { useMemo, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { toast } from 'sonner'

import { DataTable, type Col } from '@/components/data-table'
import { AwayCrest, HomeCrest, MatchRow, useClub } from '@/components/fixture'
import { ClubLink, Crest, Face, FormGuide, PlayerLink, zoneColor, ZoneKey } from '@/components/football'
import { Empty, Load, Panel, Segmented } from '@/components/ui-kit'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { selectClass } from '@/features/tactics/SlotEditor'
import { decide, useApi, worldChanged } from '@/lib/api'
import { date, shortDate, signed, stageName, words } from '@/lib/format'
import { nightOf, useNight } from '@/lib/night'
import { useLandscape, usePhone } from '@/lib/phone'
import { cn } from '@/lib/utils'
import type { CompetitionRow, Fixture, HistoryRow, Leader, LeagueTable, Race, SeasonInfo, TableRow } from '@/types/api'

export function Competitions() {
  const c = useClub(), { competitionId } = useParams(), q = useApi<CompetitionRow[]>(`/competitions?careerId=${c.id}`)
  return <Load q={q}>{list => {
    const k = list.find(x => String(x.id) === competitionId) ?? list.find(x => x.mine && x.type === 'LEAGUE') ?? list[0]
    return <div className="flex flex-col gap-3 land:gap-2"><div className="flex flex-wrap items-center gap-4 land:flex-nowrap land:gap-2"><h1 className="text-3xl font-bold">{k.name}</h1><Chooser list={list} k={k} /></div><Competition key={k.id} k={k} /></div>
  }}</Load>
}

const EUROPEAN = ['UCL', 'UEL', 'UECL']

/** The user's own competitions and the European cups are always one click away; every other league is in one list. */
function Chooser({ list, k }: { list: CompetitionRow[]; k: CompetitionRow }) {
  const c = useClub(), nav = useNavigate(), go = (id: number) => void nav(`/career/${c.id}/competitions/${id}`)
  const mine = list.filter(x => x.mine && x.type !== 'EUROPE'), europe = EUROPEAN.flatMap(code => list.filter(x => x.code === code)), near = [...mine, ...europe], rest = list.filter(x => !near.includes(x)), countries = [...new Set(rest.map(x => x.country))]
  return <><Segmented label="Competition" value={k.id} onChange={go} options={near.map(x => ({ value: x.id, label: x.mine && x.type === 'EUROPE' ? <span className="flex items-center gap-1.5">{x.name}<span className="size-1.5 rounded-full bg-current" title="You play in it" /></span> : x.name }))} />
    <select aria-label="Other competitions" className={cn(selectClass, 'w-56 land:w-44 land:shrink-0', rest.includes(k) ? 'border-primary text-foreground' : 'text-muted-foreground')} value={rest.includes(k) ? k.id : ''} onChange={e => go(Number(e.target.value))}>
      <option value="" disabled>Other leagues and cups</option>{countries.map(v => <optgroup key={v} label={v}>{rest.filter(x => x.country === v).map(x => <option key={x.id} value={x.id}>{x.name}</option>)}</optgroup>)}</select></>
}

function Competition({ k }: { k: CompetitionRow }) {
  const c = useClub(), seasons = useApi<SeasonInfo[]>(`/competitions/${k.id}/seasons?careerId=${c.id}`), [chosen, setChosen] = useState<number | null>(null), season = chosen ?? k.seasonId, league = k.type === 'LEAGUE', europe = k.type === 'EUROPE'
  useNight(nightOf({ competition: k.name, competitionType: k.type }))
  const tabs = league ? ['Table', 'Matches', 'Race', 'Leaders', 'Places', 'Archive'] : europe ? ['Table', 'Knockout rounds', 'Matches', 'Leaders', 'Winners'] : ['Knockout rounds', 'Matches', 'Leaders', 'Winners'], [tab, setTab] = useState(tabs[0]), info = seasons.data?.find(s => s.id === season)
  return <>
    <div className="flex flex-wrap items-center justify-between gap-3"><Segmented label="View" value={tab} onChange={setTab} options={tabs.map(v => ({ value: v, label: v }))} />
      <label className="flex items-center gap-2 text-sm text-muted-foreground">Season<select className={cn(selectClass, 'w-56 text-foreground')} value={season} onChange={e => setChosen(Number(e.target.value))}>{seasons.data?.map(s => <option key={s.id} value={s.id}>{s.name}</option>)}</select></label></div>
    {info?.winner && <p className="flex items-center gap-2 border border-line bg-card px-3 py-2"><Trophy className="size-5 text-warn" /><b className="num text-xl">{info.winner}</b> {league ? 'are champions' : europe ? 'won it' : 'won the cup'} for {info.name}</p>}
    {tab === 'Table' && <Table season={season} key={season} current={season === k.seasonId} />}
    {tab === 'Knockout rounds' && <Bracket season={season} stage={europe ? 'KNOCKOUT' : 'CUP'} />}
    {tab === 'Matches' && <Matches season={season} key={season} />}
    {tab === 'Race' && <RaceView season={season} />}
    {tab === 'Leaders' && <Leaders season={season} />}
    {tab === 'Places' && <Places season={season} />}
    {(tab === 'Archive' || tab === 'Winners') && <Archive seasons={seasons.data ?? []} league={league} />}
  </>
}

const VIEWS = ['Full', 'Home', 'Away', 'Form', 'Goals', 'Clean sheets'] as const
const num = (id: string, head: string, title: string, f: (r: TableRow) => number, cell?: (r: TableRow) => React.ReactNode, ascending?: boolean): Col<TableRow> => ({ id, head, title, value: f, cell, align: 'right', ascending })
const C = {
  pos: { id: 'pos', head: '#', title: 'Position', value: r => r.position, align: 'right', ascending: true, className: 'w-9 pr-2 text-muted-foreground' } as Col<TableRow>,
  club: { id: 'club', head: 'Club', value: r => r.club, ascending: true, cell: r => <span className="flex items-center gap-2.5"><Crest id={r.clubId} code={r.code} primary={r.primary} secondary={r.secondary} size={24} /><ClubLink id={r.clubId} className="font-medium">{r.club}</ClubLink>{r.deducted !== 0 && <span className="text-xs text-bad" title="Points deducted">−{Math.abs(r.deducted)} pts</span>}</span> } as Col<TableRow>,
  p: num('p', 'P', 'Played', r => r.played), w: num('w', 'W', 'Won', r => r.wins), d: num('d', 'D', 'Drawn', r => r.draws), l: num('l', 'L', 'Lost', r => r.losses, undefined, true), gf: num('gf', 'GF', 'Goals for', r => r.goalsFor), ga: num('ga', 'GA', 'Goals against', r => r.goalsAgainst, undefined, true),
  gd: num('gd', 'GD', 'Goal difference', r => r.goalDifference, r => signed(r.goalDifference)), pts: num('pts', 'Pts', 'Points', r => r.points, r => <b className="num text-[18px]">{r.points}</b>),
  form: { id: 'form', head: 'Last five', title: 'Points from the last five matches', value: r => r.form.pointsLastFive, align: 'right', cell: r => <FormGuide form={r.form.lastFive} /> } as Col<TableRow>,
  gpm: num('gpm', 'GF per match', 'Goals scored per match', r => r.goalsPerMatch, r => r.goalsPerMatch.toFixed(2)), cpm: num('cpm', 'GA per match', 'Goals conceded per match', r => r.concededPerMatch, r => r.concededPerMatch.toFixed(2), true), cs: num('cs', 'Clean sheets', 'Matches without conceding', r => r.cleanSheets), csr: num('csr', 'Share', 'Share of matches', r => (r.played ? r.cleanSheets / r.played : 0), r => `${Math.round((100 * r.cleanSheets) / (r.played || 1))}%`),
  winS: num('ws', 'Wins in a row', 'Current winning streak', r => r.form.winningStreak), unb: num('ub', 'Unbeaten', 'Matches unbeaten', r => r.form.unbeatenStreak), los: num('ls', 'Defeats in a row', 'Current losing streak', r => r.form.losingStreak, undefined, true), winP: num('wp', 'Win %', 'Share of matches won', r => r.form.winPercent, r => `${Math.round(r.form.winPercent)}%`),
}
const COLS: Record<string, Col<TableRow>[]> = {
  Full: [C.pos, C.club, C.p, C.w, C.d, C.l, C.gf, C.ga, C.gd, C.pts, C.form], Form: [C.pos, C.club, C.p, C.w, C.d, C.l, C.gf, C.ga, C.gd, C.pts, C.form, C.winS, C.unb, C.los, C.winP],
  Phone: [C.pos, C.club, C.p, C.gd, C.pts, C.form],
  Goals: [C.pos, C.club, C.p, C.gf, C.ga, C.gd, C.gpm, C.cpm], 'Clean sheets': [C.pos, C.club, C.p, C.cs, C.csr, C.ga, C.cpm],
}

function Table({ season, current }: { season: number; current: boolean }) {
  const c = useClub(), [view, setView] = useState<string>('Full'), [last, setLast] = useState(5), [ruling, setRuling] = useState(false), sideways = useLandscape(), phone = usePhone() && !sideways
  const path = view === 'Home' ? '/table/home' : view === 'Away' ? '/table/away' : view === 'Form' ? `/table/form?last=${last}` : '/table'
  return <Panel flush title={<span className="flex flex-wrap items-center gap-2"><Segmented label="Table" value={view} onChange={setView} options={VIEWS.map(v => ({ value: v, label: v }))} />{view === 'Form' && <Segmented label="Matches" value={last} onChange={setLast} options={[{ value: 5, label: 'Last 5' }, { value: 10, label: 'Last 10' }]} />}</span>} action={current && <Button size="sm" variant="ghost" onClick={() => setRuling(true)}><Gavel />Points rulings</Button>}>
    <Load q={useApi<LeagueTable>(`/seasons/${season}${path}`)}>{t => <>
      <DataTable key={view + last} rows={t.rows} cols={(phone && view === 'Full' ? undefined : COLS[view]) ?? (phone ? COLS.Phone : COLS.Full)} rowKey={r => r.clubId} sort={view === 'Goals' ? { id: 'gf', desc: true } : view === 'Clean sheets' ? { id: 'cs', desc: true } : { id: 'pos', desc: false }} rowClass={r => (r.clubId === c.clubId ? 'bg-primary/10' : undefined)} stripe={['Full', 'Goals', 'Clean sheets'].includes(view) ? r => (t.reserveSides?.includes(r.clubId) && r.zone?.startsWith('PROMOTION') ? undefined : zoneColor(r.zone)) : undefined} caption={`${view} table`} />
      <div className="flex flex-col gap-2 px-3 py-3">{view === 'Full' && <ZoneKey zones={t.zones} />}<p className="text-xs text-muted-foreground">{t.pointsRule[0]} points for a win, {t.pointsRule[1]} for a draw. Level clubs are separated by {t.tieBreakers.filter(x => x !== 'POINTS').map(x => words(x).toLowerCase()).join(', then ')}.{!!t.reserveSides?.length && ` ${new Intl.ListFormat('en').format(t.rows.filter(x => t.reserveSides!.includes(x.clubId)).map(x => x.club))} ${t.reserveSides.length > 1 ? 'are reserve sides' : 'is a reserve side'} and cannot be promoted. The place goes to the next club.`}</p>
        {t.adjustments.length > 0 && <div><h3 className="mt-1 text-lg font-semibold">Official points rulings</h3><ul className="text-sm">{t.adjustments.map(a => <li key={a.id} className="border-t border-line/60 py-1.5"><b>{a.club} {signed(a.points)}</b> <span className={a.status === 'ACTIVE' ? 'text-bad' : 'text-muted-foreground'}>({words(a.status).toLowerCase()})</span>. {a.reason}. <span className="text-muted-foreground">{a.authority}, {date(a.decided)}</span></li>)}</ul></div>}</div>
      <Dialog open={ruling} onOpenChange={setRuling}><DialogContent className="sm:max-w-[620px]"><Rulings season={season} t={t} /></DialogContent></Dialog></>}</Load>
  </Panel>
}

/** Commissioner tools: they change official records, so each needs a reason and an authority. */
function Rulings({ season, t }: { season: number; t: LeagueTable }) {
  const [club, setClub] = useState(''), [points, setPoints] = useState('-3'), [reason, setReason] = useState(''), [authority, setAuthority] = useState(''), [status, setStatus] = useState('ACTIVE')
  const fail = (e: Error) => { toast.error(e.message) }, done = async () => { await worldChanged(); toast.success('Ruling recorded and table recalculated') }
  const add = useMutation({ mutationFn: () => decide(`/seasons/${season}/points-adjustments`, { clubId: Number(club), points: Number(points), reason, authority, status }), onSuccess: async () => { await done(); setReason('') }, onError: fail })
  const change = useMutation({ mutationFn: (v: { id: number; status: string }) => decide(`/points-adjustments/${v.id}/status`, { status: v.status }), onSuccess: done, onError: fail })
  return <><DialogHeader><DialogTitle className="text-2xl">Points rulings</DialogTitle><DialogDescription>You act for the competition here, not your club. The table shows every ruling with its reason.</DialogDescription></DialogHeader>
    {t.adjustments.map(a => <div key={a.id} className="flex items-center justify-between gap-3 border-b border-line pb-2 text-sm"><span><b>{a.club} {signed(a.points)}</b>, {a.reason}</span><select aria-label={`Status of ruling on ${a.club}`} className={cn(selectClass, 'w-36')} value={a.status} disabled={change.isPending} onChange={e => change.mutate({ id: a.id, status: e.target.value })}>{['ACTIVE', 'SUSPENDED', 'UNDER_APPEAL', 'REVERSED'].map(s => <option key={s} value={s}>{words(s)}</option>)}</select></div>)}
    <form className="grid grid-cols-2 gap-3 text-sm" onSubmit={e => { e.preventDefault(); add.mutate() }}>
      <label>Club<select required className={cn(selectClass, 'mt-1')} value={club} onChange={e => setClub(e.target.value)}><option value="">Choose</option>{t.rows.map(r => <option key={r.clubId} value={r.clubId}>{r.club}</option>)}</select></label>
      <label>Points (negative deducts)<Input required type="number" min={-60} max={60} className="mt-1" value={points} onChange={e => setPoints(e.target.value)} /></label>
      <label className="col-span-2">Reason<Input required maxLength={200} className="mt-1" value={reason} onChange={e => setReason(e.target.value)} /></label>
      <label>Decided by<Input required maxLength={100} className="mt-1" value={authority} onChange={e => setAuthority(e.target.value)} /></label>
      <label>Takes effect<select className={cn(selectClass, 'mt-1')} value={status} onChange={e => setStatus(e.target.value)}><option value="ACTIVE">Now</option><option value="SUSPENDED">Suspended sentence</option></select></label>
      <Button className="col-span-2" disabled={add.isPending}><Gavel />Record ruling</Button></form></>
}

/** The rounds side by side, each tie with its legs and the club that went through. */
function Bracket({ season, stage }: { season: number; stage: string }) {
  const c = useClub()
  return <Load q={useApi<Fixture[]>(`/seasons/${season}/fixtures?stage=${stage}`)}>{fs => {
    if (!fs.length) return <Panel><Empty>{stage === 'KNOCKOUT' ? 'The knockout rounds are drawn when the league phase is over.' : 'The draw has not been made yet.'}</Empty></Panel>
    const rounds = Object.values(Object.groupBy(fs, f => f.round)).map(r => r!), shown = rounds.slice(-5)
    return <div className="flex flex-col gap-3">{rounds.length > 5 && <p className="text-sm text-muted-foreground">Showing the last five rounds drawn. Earlier rounds are under Matches.</p>}
      <div className="grid items-start gap-3" style={{ gridTemplateColumns: `repeat(auto-fit, minmax(270px, 1fr))` }}>{shown.map(r => <section key={r[0].round} className="border border-line bg-card"><h2 className="border-b border-line px-3 py-2 text-lg font-semibold">{stageName({ ...r[0], leg: 1 }).replace(/, leg 1$/, '')}</h2>
        <ul>{Object.values(Object.groupBy(r, f => f.tie)).map(legs => <Tie key={legs![0].id} legs={legs!} mine={c.clubId} base={`/career/${c.id}`} />)}</ul></section>)}</div></div>
  }}</Load>
}
function Tie({ legs, mine, base }: { legs: Fixture[]; mine: number; base: string }) {
  const sorted = [...legs].sort((a, b) => a.leg - b.leg), first = sorted[0], last = sorted[sorted.length - 1], done = last.homeGoals !== null
  const goals = (f: Fixture, id: number) => (f.homeGoals === null ? null : f.homeId === id ? f.homeGoals : f.awayGoals!), total = (id: number) => sorted.reduce((n, f) => n + (goals(f, id) ?? 0), 0)
  const pens = (id: number) => (last.shootoutHome === null || last.shootoutHome === undefined ? null : last.homeId === id ? last.shootoutHome : last.shootoutAway!)
  const sides = [first.homeId, first.awayId], won = !done ? null : total(sides[0]) !== total(sides[1]) ? (total(sides[0]) > total(sides[1]) ? sides[0] : sides[1]) : (pens(sides[0]) ?? 0) > (pens(sides[1]) ?? 0) ? sides[0] : sides[1]
  return <li className={cn('border-b border-line/60 px-3 py-2 last:border-b-0', sides.includes(mine) && 'bg-primary/[0.07]')}>
    {sides.map((id, i) => <div key={id} className={cn('flex h-7 items-center gap-2 text-sm', won !== null && won !== id && 'text-muted-foreground')}>{i === 0 ? <HomeCrest f={first} size={20} /> : <AwayCrest f={first} size={20} />}<ClubLink id={id} className={cn('min-w-0 flex-1 truncate', won === id && 'font-semibold')}>{i === 0 ? first.home : first.away}</ClubLink>
      {sorted.length > 1 && sorted.map(f => <span key={f.id} className="num w-4 text-center text-muted-foreground">{goals(f, id) ?? ''}</span>)}<b className="num w-6 text-right text-[17px]">{first.homeGoals === null ? '' : total(id)}</b></div>)}
    <p className="mt-0.5 text-xs text-muted-foreground">{sorted.map((f, i) => <span key={f.id}>{i > 0 && ' and '}<Link className="hover:text-foreground hover:underline" to={`${base}/${f.homeGoals === null ? 'preview' : 'report'}/${f.id}`}>{shortDate(f.matchDate)}</Link></span>)}{pens(sides[0]) !== null ? `, ${pens(sides[0])}–${pens(sides[1])} on penalties` : last.extraTime ? ', after extra time' : ''}</p></li>
}

interface Day { stage: string; round: number; starts: string; ends: string; matches: number; played: number }
function Matches({ season }: { season: number }) {
  const c = useClub(), days = useApi<Day[]>(`/seasons/${season}/matchdays`), [pick, setPick] = useState<number | null>(null)
  return <Load q={days}>{d => { if (!d.length) return <Panel><Empty>The draw has not been made yet.</Empty></Panel>; const auto = d.findIndex(x => x.played < x.matches), i = pick ?? (auto < 0 ? d.length - 1 : auto), day = d[Math.min(i, d.length - 1)]; return <Panel flush title={<label className="flex items-center gap-2"><span className="sr-only">Round</span><select className={cn(selectClass, 'w-auto')} value={i} onChange={e => setPick(Number(e.target.value))}>{d.map((x, n) => <option key={x.stage + x.round} value={n}>{stageName({ ...x, leg: 1, ties: x.stage === 'KNOCKOUT' ? Math.ceil(x.matches / 2) : x.matches }).replace(/, leg 1$/, '')}</option>)}</select><span className="font-sans text-xs font-normal text-muted-foreground">{shortDate(day.starts)}{day.ends !== day.starts && ` to ${shortDate(day.ends)}`}</span></label>} action={<span className="flex gap-1"><Button size="sm" variant="secondary" disabled={i === 0} onClick={() => setPick(i - 1)}>Previous</Button><Button size="sm" variant="secondary" disabled={i === d.length - 1} onClick={() => setPick(i + 1)}>Next</Button></span>}><Round season={season} day={day} mine={c.clubId} base={`/career/${c.id}`} /></Panel> }}</Load>
}
function Round({ season, day, mine, base }: { season: number; day: Day; mine: number; base: string }) {
  return <Load q={useApi<Fixture[]>(`/seasons/${season}/fixtures?round=${day.round}&stage=${day.stage}`)}>{fs => <>{Object.entries(Object.groupBy(fs, f => f.matchDate)).map(([d, g]) => <section key={d}><h3 className="border-b border-line bg-raise/60 px-3 py-1 text-center font-sans text-xs font-medium text-muted-foreground">{shortDate(d)}</h3>{g!.map(f => <MatchRow key={f.id} f={f} base={base} mine={mine} />)}</section>)}</>}</Load>
}

const VERDICT: Record<string, [string, string]> = { CONFIRMED: ['Confirmed', 'text-good font-semibold'], LIKELY: ['Likely', 'text-foreground'], POSSIBLE: ['Possible', 'text-muted-foreground'], ELIMINATED: ['Out', 'text-muted-foreground/50'] }
function RaceView({ season }: { season: number }) {
  const c = useClub()
  return <Load q={useApi<Race>(`/seasons/${season}/race`)}>{r => <Panel flush><div className="overflow-x-auto"><table className="w-full text-[13.5px]"><thead className="bg-raise text-xs text-muted-foreground"><tr className="border-b border-line [&>th]:h-9 [&>th]:px-2 [&>th]:text-right [&>th]:font-medium"><th>#</th><th className="!text-left">Club</th><th>Points</th><th title="Points behind the leader">Gap</th><th title="Matches remaining">Left</th><th title="Maximum possible points">Max</th><th>Can finish</th>{r.targets.map(t => <th key={t.name} className="!text-center"><span className="border-b-2 pb-0.5" style={{ borderColor: zoneColor(t.kind) }}>{t.name}</span></th>)}</tr></thead>
    <tbody>{r.rows.map(x => <tr key={x.outlook.club} className={cn('border-b border-line/60 [&>td]:h-8 [&>td]:whitespace-nowrap [&>td]:px-2 [&>td]:text-right', x.outlook.club === c.clubId && 'bg-primary/10')}><td className="text-muted-foreground">{x.position}</td><td className="!text-left font-medium"><ClubLink id={x.outlook.club}>{x.club}</ClubLink></td><td><b className="num text-[17px]">{x.outlook.points}</b></td><td>{r.leaderPoints - x.outlook.points || '–'}</td><td>{x.outlook.remaining}</td><td>{x.outlook.maximum}</td><td>{x.outlook.bestPosition === x.outlook.worstPosition ? x.outlook.bestPosition : `${x.outlook.bestPosition}–${x.outlook.worstPosition}`}</td>{r.targets.map(t => { const v = x.verdicts[t.name], need = x.pointsToGuarantee[t.name]; return <td key={t.name} className={cn('!text-center', VERDICT[v]?.[1])} title={v !== 'CONFIRMED' && v !== 'ELIMINATED' && need > 0 ? `${need} more points guarantee this place or better` : undefined}>{VERDICT[v]?.[0] ?? '–'}</td> })}</tr>)}</tbody></table></div>
    <p className="max-w-[100ch] px-3 py-3 text-xs text-muted-foreground">"Confirmed" and "Out" are mathematically certain, with tie-breakers taken into account. Europa and Conference League places stay open until the domestic cup is decided. "Likely" and "Possible" are judgements from the current table. Point at a cell to see how many points would guarantee it.</p></Panel>}</Load>
}

function Leaders({ season }: { season: number }) {
  const list = (title: string, path: string, unit: string, extra: (l: Leader) => string) => <LeaderList title={title} path={`/seasons/${season}/${path}`} unit={unit} extra={extra} />
  return <div className="grid gap-3 lg:grid-cols-2">{list('Top scorers', 'top-scorers', 'goals', l => `${Number(l.xg).toFixed(1)} xG`)}{list('Most assists', 'top-assists', 'assists', l => `${Number(l.xa).toFixed(1)} xA`)}</div>
}
function LeaderList({ title, path, unit, extra }: { title: string; path: string; unit: string; extra: (l: Leader) => string }) {
  return <Panel title={title} flush><Load q={useApi<Leader[]>(path)}>{ls => ls.length ? <ol>{ls.map((l, i) => <li key={l.id} className="flex items-center gap-3 border-b border-line/60 px-3 py-1.5 text-sm"><span className="num w-5 text-right text-base text-muted-foreground">{i + 1}</span><Face id={l.id} name={l.name} size={i < 3 ? 40 : 28} /><span className="min-w-0"><PlayerLink id={l.id} className="block truncate font-medium">{l.name}</PlayerLink><span className="block truncate text-xs text-muted-foreground">{l.club}, {l.apps} matches, {extra(l)}</span></span><b className="num ml-auto text-2xl" title={unit}>{l.total}</b></li>)}</ol> : <Empty>Nobody yet this season.</Empty>}</Load></Panel>
}

interface Places { final: boolean; places: { club: number; name: string; competition: string; route: string }[] }
interface Moves { final: boolean; clubs: { club: number; name: string; position: number; movement: string }[]; playoffs: Fixture[] }
function Places({ season }: { season: number }) {
  const c = useClub(), q = useApi<Places>(`/seasons/${season}/qualification`), m = useApi<Moves>(`/seasons/${season}/promotion-relegation`)
  const Row = ({ id, name, kind, note }: { id: number; name: string; kind: string; note: string }) => <li className="flex items-center gap-3 border-b border-line/60 px-3 py-2 text-sm" style={{ boxShadow: `inset 3px 0 0 ${zoneColor(kind === 'PROMOTED' ? 'PROMOTION' : kind === 'RELEGATED' ? 'RELEGATION' : kind)}` }}><ClubLink id={id} className="font-medium">{name}</ClubLink><span className="ml-auto text-right">{words(kind)}<span className="block text-xs text-muted-foreground">{note}</span></span></li>
  return <div className="grid items-start gap-3 lg:grid-cols-2">
    <Load q={q}>{d => <Panel flush title={d.final ? 'Qualified for Europe' : 'Europe, if the season ended today'}>{d.places.length ? <ul>{d.places.map(p => <Row key={p.club + p.competition} id={p.club} name={p.name} kind={p.competition} note={words(p.route)} />)}</ul> : <Empty>This league has no European places.</Empty>}<p className="px-3 py-2 text-xs text-muted-foreground">Places are awarded and archived. European matches themselves are not played yet.</p></Panel>}</Load>
    <Load q={m}>{d => <Panel flush title={d.final ? 'Promoted and relegated' : 'Moving, if the season ended today'}>{d.clubs.length ? <ul>{d.clubs.map(p => <Row key={p.club} id={p.club} name={p.name} kind={p.movement} note={`Position ${p.position}`} />)}</ul> : <Empty>No club changes division.</Empty>}{d.playoffs.length > 0 && <><h3 className="border-b border-line bg-raise px-3 py-1.5 text-lg font-semibold">Play-offs</h3>{d.playoffs.map(f => <MatchRow key={f.id} f={f} base={`/career/${c.id}`} mine={c.clubId} dated />)}</>}</Panel>}</Load>
  </div>
}

interface Hist { table: HistoryRow[]; awards: { kind: string; rank: number; total: number; playerId: number; name: string; club: string }[] }
function Archive({ seasons, league }: { seasons: SeasonInfo[]; league: boolean }) {
  const done = useMemo(() => seasons.filter(s => s.status === 'COMPLETED'), [seasons]), [id, setId] = useState<number | null>(null), at = id ?? done[0]?.id
  if (!done.length) return <Panel><Empty>The first season will be archived here when it ends, with its final table and winners.</Empty></Panel>
  return <div className="grid items-start gap-3 lg:grid-cols-[240px_1fr]"><Panel title={league ? 'Champions' : 'Winners'} flush><ul>{done.map(s => <li key={s.id}><button type="button" aria-pressed={s.id === at} onClick={() => setId(s.id)} className={cn('flex w-full justify-between gap-3 border-b border-line/60 px-3 py-2 text-left text-sm hover:bg-accent/50', s.id === at && league && 'bg-accent')}><span className="text-muted-foreground">{s.name}</span><b>{s.winner}</b></button></li>)}</ul></Panel>{league && at && <Final season={at} />}</div>
}
function Final({ season }: { season: number }) {
  const c = useClub()
  return <Load q={useApi<Hist>(`/seasons/${season}/history`)}>{h => <div className="flex flex-col gap-3"><Panel title="Final table" flush><table className="w-full text-[13.5px]"><thead className="text-xs text-muted-foreground"><tr className="border-b border-line [&>th]:h-8 [&>th]:px-2 [&>th]:text-right [&>th]:font-medium"><th>#</th><th className="!text-left">Club</th><th>P</th><th>W</th><th>D</th><th>L</th><th>GF</th><th>GA</th><th>GD</th><th>Pts</th><th className="!text-left">Outcome</th></tr></thead><tbody>{h.table.map(r => <tr key={r.clubId} className={cn('border-b border-line/60 [&>td]:h-8 [&>td]:px-2 [&>td]:text-right', r.clubId === c.clubId && 'bg-primary/10')}><td className="text-muted-foreground">{r.finalPosition}</td><td className="!text-left"><span className="flex items-center gap-2"><Crest id={r.clubId} code={r.code} primary={r.primaryColor} secondary={r.secondaryColor} size={20} /><ClubLink id={r.clubId} className="font-medium">{r.club}</ClubLink></span></td><td>{r.played}</td><td>{r.wins}</td><td>{r.draws}</td><td>{r.losses}</td><td>{r.goalsFor}</td><td>{r.goalsAgainst}</td><td>{signed(r.goalsFor - r.goalsAgainst)}</td><td><b className="num text-[17px]">{r.points}</b></td><td className="!text-left text-xs">{[r.champion && 'Champions', r.promoted && 'Promoted', r.relegated && 'Relegated', r.qualification && words(r.qualification)].filter(Boolean).join(', ')}{r.pointsDeducted !== 0 && <span className="text-bad"> {Math.abs(r.pointsDeducted)} points deducted</span>}</td></tr>)}</tbody></table></Panel>
    <div className="grid gap-3 md:grid-cols-2">{Object.entries(Object.groupBy(h.awards, a => a.kind)).map(([k, as]) => <Panel key={k} title={words(k)} flush><ol>{as!.slice(0, 10).map(a => <li key={a.playerId} className="flex items-center gap-2.5 border-b border-line/60 px-3 py-1.5 text-sm"><Face id={a.playerId} name={a.name} size={26} /><PlayerLink id={a.playerId} className="font-medium">{a.name}</PlayerLink><span className="text-xs text-muted-foreground">{a.club}</span><b className="num ml-auto text-lg">{a.total}</b></li>)}</ol></Panel>)}</div></div>}</Load>
}
