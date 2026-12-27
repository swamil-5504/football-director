import { Minus, TrendingDown, TrendingUp } from 'lucide-react'
import { useMemo, useState } from 'react'
import { useParams } from 'react-router'

import { axis, Chart, DIM, INK, tooltip, HOME, AWAY } from '@/components/chart'
import { DataTable, type Col } from '@/components/data-table'
import { AwayCrest, extra, Ground, HomeCrest, useClub } from '@/components/fixture'
import { ClubLink, Face, PlayerLink, Pos, Rating } from '@/components/football'
import { Empty, Load, Panel, Segmented, Versus } from '@/components/ui-kit'
import { Commentary, DefensiveMap, HeatMap, Momentum, PassNetwork, ShotMap } from '@/features/match/maps'
import { useApi } from '@/lib/api'
import { longDate, stageName, surname, words } from '@/lib/format'
import { MOVES } from '@/features/match/moves'
import { nightOf, useNight } from '@/lib/night'
import { SectionPlace } from '@/lib/sections'
import type { Report as R, RivalPlan, ScoutReview } from '@/types/api'

export default function Report() {
  const { fixtureId } = useParams()
  return <Load q={useApi<R>(`/matches/${fixtureId}`)}>{r => <View key={r.id} r={r} />}</Load>
}
type P = NonNullable<R['players']>[number]
const n = (id: string, head: string, title: string, f: (p: P) => number, cell?: (p: P) => string): Col<P> => ({ id, head, title, value: f, align: 'right', cell: p => (cell ? cell(p) : f(p) || <span className="text-muted-foreground/60">0</span>) })
const cols: Col<P>[] = [
  { id: 'name', head: 'Player', value: p => p.name, ascending: true, cell: p => <span className="flex items-center gap-2"><Face id={p.playerId} name={p.name} size={24} /><PlayerLink id={p.playerId} className="font-medium">{p.name}</PlayerLink><Pos value={p.positions.split(',')[0]} />{!p.started && <span className="text-xs text-muted-foreground">sub</span>}{p.yellows > 0 && <i title="Booked" className="h-3 w-2 rounded-[1px] bg-warn" />}{p.reds > 0 && <i title="Sent off" className="h-3 w-2 rounded-[1px] bg-bad" />}</span> },
  n('min', 'Min', 'Minutes', p => p.minutes), n('gls', 'Gls', 'Goals', p => p.goals), n('ast', 'Ast', 'Assists', p => p.assists), n('xg', 'xG', 'Expected goals', p => Number(p.xg), p => Number(p.xg).toFixed(2)), n('xa', 'xA', 'Expected assists', p => Number(p.xa), p => Number(p.xa).toFixed(2)), n('sh', 'Shots', 'Shots', p => p.shots), n('kp', 'KP', 'Key passes', p => p.keyPasses),
  n('pas', 'Passes', 'Completed and attempted passes', p => p.passesCompleted, p => `${p.passesCompleted}/${p.passes}`), n('pp', 'Prog', 'Progressive passes', p => p.progressivePasses), n('car', 'Carries', 'Progressive carries', p => p.progressiveCarries), n('dr', 'Drib', 'Successful dribbles', p => p.dribblesCompleted, p => `${p.dribblesCompleted}/${p.dribbles}`),
  n('tk', 'Tkl', 'Tackles won', p => p.tackles), n('int', 'Int', 'Interceptions', p => p.interceptions), n('clr', 'Clr', 'Clearances', p => p.clearances), n('air', 'Air', 'Aerial duels won', p => p.aerialsWon, p => `${p.aerialsWon}/${p.aerials}`), n('sv', 'Saves', 'Saves', p => p.saves), n('km', 'km', 'Distance covered', p => Number(p.distance), p => Number(p.distance).toFixed(1)),
  { id: 'rating', head: 'Rating', value: p => Number(p.rating), align: 'right', cell: p => <Rating value={p.rating} /> },
]

function View({ r }: { r: R }) {
  useNight(nightOf(r))
  const c = useClub(), [tab, setTab] = useState('Overview'), [side, setSide] = useState(r.mySide ?? 0), [who, setWho] = useState<number | null>(null), [level, setLevel] = useState<'KEY' | 'HIGHLIGHT' | 'DETAIL'>('HIGHLIGHT')
  const h = r.homeStats, a = r.awayStats, players = useMemo(() => new Map(r.players?.map(p => [p.playerId, p])), [r.players]), name = (id: number) => players.get(id)?.name ?? 'Unknown player', int = (v: number) => String(Math.round(v))
  const goals = r.shots?.filter(s => s.outcome === 'GOAL') ?? [], club = [r.homeId, r.awayId][side], tracks = r.tracks?.filter(t => t.side === side) ?? [], heat = tracks.find(t => t.player === who) ?? tracks.filter(t => t.started)[1] ?? tracks[0]
  const line = useMemo(() => {
    const t = r.timeline ?? [], end = Math.max(90, t.at(-1)?.minute ?? 90), g = r.shots?.filter(s => s.outcome === 'GOAL') ?? []
    const at = (m: number, k: 'home' | 'away') => t.findLast(x => x.minute <= m)?.[k] ?? 0
    const s = (k: 'home' | 'away', i: number, label: string, color: string) => ({ name: label, type: 'line', step: 'end', showSymbol: false, data: [[0, 0], ...t.map(x => [x.minute, x[k]]), [end, at(end, k)]], lineStyle: { width: 2, color }, itemStyle: { color }, endLabel: { show: true, formatter: () => at(end, k).toFixed(2), color: INK, fontSize: 12, fontWeight: 600 }, emphasis: { disabled: true }, z: i })
    return { grid: { left: 34, right: 46, top: 30, bottom: 26 }, legend: { top: 0, left: 0, data: [r.home, r.away], icon: 'roundRect', itemWidth: 12, itemHeight: 4, textStyle: { color: DIM } }, tooltip: { trigger: 'axis', ...tooltip, formatter: (p: { axisValue: number }[]) => { const m = Number(p[0].axisValue); return `${Math.round(m)}'<br>${r.home} ${at(m, 'home').toFixed(2)} xG<br>${r.away} ${at(m, 'away').toFixed(2)} xG` } },
      xAxis: { type: 'value', min: 0, max: end, interval: 15, ...axis, splitLine: { show: false }, axisLabel: { ...axis.axisLabel, formatter: "{value}'" } }, yAxis: { type: 'value', min: 0, ...axis },
      series: [s('home', 1, r.home, HOME), s('away', 2, r.away, AWAY), { type: 'scatter', name: 'Goals', symbolSize: 11, z: 5, data: g.map(x => [x.minute, at(x.minute, x.side === 0 ? 'home' : 'away')]), itemStyle: { color: (p: { dataIndex: number }) => (g[p.dataIndex].side === 0 ? HOME : AWAY), borderColor: '#fff', borderWidth: 2 } }] }
  }, [r])
  const who2 = <Segmented label="Team" value={side} onChange={v => { setSide(v); setWho(null) }} options={[{ value: 0, label: r.home }, { value: 1, label: r.away }]} />
  const tabs = ['Overview', 'Players', ...(r.fullRecord ? ['Positions', 'Commentary'] : [])]
  return <div className="flex flex-col gap-3">
    <header className="relative overflow-hidden border border-line bg-card text-center"><Ground f={r} /><div className="relative px-5 py-4"><p className="text-sm text-muted-foreground">{r.competition}, {stageName(r)}. {longDate(r.matchDate)}{r.stadium && !r.neutral ? `, ${r.stadium}` : ''}</p>
      <h1 className="my-2 grid grid-cols-[1fr_auto_1fr] items-center gap-5 max-md:gap-2"><span className="flex items-center justify-end gap-4 text-right max-md:flex-col-reverse max-md:justify-center max-md:gap-2 max-md:text-center"><ClubLink id={r.homeId} className="text-3xl leading-none max-md:text-xl max-md:leading-none">{r.home}</ClubLink><HomeCrest f={r} size={62} /></span><span className="num whitespace-nowrap text-6xl font-bold leading-none">{r.homeGoals}–{r.awayGoals}</span><span className="flex items-center gap-4 text-left max-md:flex-col max-md:gap-2 max-md:text-center"><AwayCrest f={r} size={62} /><ClubLink id={r.awayId} className="text-3xl leading-none max-md:text-xl max-md:leading-none">{r.away}</ClubLink></span></h1>
      {extra(r) && <p className="text-sm">{words(extra(r)!)}</p>}
      {goals.length > 0 && <div className="grid grid-cols-2 gap-40 text-sm max-md:gap-16 text-muted-foreground">{[0, 1].map(s => <p key={s} className={s ? 'text-left' : 'text-right'}>{goals.filter(g => g.side === s).map(g => `${surname(name(g.player))} ${g.minute}'`).join(', ')}</p>)}</div>}
      {r.occasion && <p className="mt-2 text-xs text-muted-foreground">{[r.occasion.attendance > 0 && `${r.occasion.attendance.toLocaleString('en-GB')} spectators`, weather(r.occasion.conditions), `Referee ${r.occasion.referee} (invented)`].filter(Boolean).join('. ')}</p>}
      {r.corrections.map((x, i) => <p key={i} className="mt-2 text-sm text-warn">Official correction: {x.oldHome}–{x.oldAway} became {x.newHome}–{x.newAway}. {x.reason}</p>)}</div></header>
    {!h || !a ? <Panel><Empty>This result was awarded officially, so there is no match record.</Empty></Panel> : <>
      <div className="flex flex-wrap items-center justify-between gap-2"><Segmented label="Report section" value={tab} onChange={setTab} options={tabs.map(v => ({ value: v, label: v }))} />{tab !== 'Overview' && tab !== 'Commentary' && who2}</div>
      <SectionPlace />
      {tab === 'Overview' && <div className="grid items-start gap-3 xl:grid-cols-[minmax(0,1.5fr)_minmax(340px,1fr)]"><div className="flex flex-col gap-3">
        {r.insights && <Panel title={r.homeGoals === r.awayGoals ? 'Why the match ended level' : (r.homeGoals! > r.awayGoals!) === (r.mySide === 0) ? `Why ${c.club} won` : `Why ${c.club} lost`} flush>{r.insights.length ? <ul>{r.insights.map(i => { const Icon = i.tone === 'GOOD' ? TrendingUp : i.tone === 'BAD' ? TrendingDown : Minus; return <li key={i.title} className="flex gap-3 border-b border-line/60 px-3 py-2.5"><Icon aria-label={i.tone === 'GOOD' ? 'Helped' : i.tone === 'BAD' ? 'Hurt' : 'Neutral'} className={'mt-0.5 size-5 shrink-0 ' + (i.tone === 'GOOD' ? 'text-good' : i.tone === 'BAD' ? 'text-bad' : 'text-muted-foreground')} /><div><h3 className="text-[17px] font-semibold leading-snug">{i.title}</h3><p className="max-w-[80ch] text-sm text-[#c4cede]">{i.text}</p></div></li> })}</ul> : <Empty>No single factor stood out in this match.</Empty>}</Panel>}
        {r.insights && (r.mySide ?? -1) >= 0 && <><PlanReview id={r.id} /><RivalNotes id={r.id} /></>}
        {r.timeline && <Panel title="Expected goals over time"><Chart option={line} height={230} label={`Expected goals: ${r.home} ${h.xg.toFixed(2)}, ${r.away} ${a.xg.toFixed(2)}`} /></Panel>}
        {r.shots && <Panel title="Shots"><ShotMap shots={r.shots} name={name} /></Panel>}
        {r.momentum && <Panel title="Momentum"><Momentum values={r.momentum} home={r.home} away={r.away} /></Panel>}
        {!r.fullRecord && <Panel><Empty>Matches between other clubs keep their statistics and player ratings. Maps and commentary are stored for your own matches.</Empty></Panel>}
      </div>
        <Panel title="Statistics"><div className="mb-1 flex justify-between text-xs text-muted-foreground"><span className="flex items-center gap-1.5"><i className="size-2.5 bg-home" />{r.home}</span><span className="flex items-center gap-1.5">{r.away}<i className="size-2.5 bg-away" /></span></div>
          <Versus label="Possession" home={h.possession} away={a.possession} format={v => `${Math.round(v)}%`} /><Versus label="Expected goals" home={h.xg} away={a.xg} format={v => v.toFixed(2)} /><Versus label="xG per shot" home={h.xg / (h.shots || 1)} away={a.xg / (a.shots || 1)} format={v => v.toFixed(2)} />
          {([['Shots', 'shots'], ['On target', 'shotsOnTarget'], ['Big chances', 'bigChances']] as const).map(([l, k]) => <Versus key={k} label={l} home={h[k]} away={a[k]} format={int} />)}
          <Versus label="Pass completion" home={(100 * h.passesCompleted) / (h.passes || 1)} away={(100 * a.passesCompleted) / (a.passes || 1)} format={v => `${Math.round(v)}%`} />
          {([['Passes', 'passes'], ['Progressive passes', 'progressivePasses'], ['Final-third entries', 'finalThirdEntries'], ['Penalty-area entries', 'boxEntries'], ['High turnovers', 'highTurnovers']] as const).map(([l, k]) => <Versus key={k} label={l} home={h[k]} away={a[k]} format={int} />)}
          <Versus label="PPDA (lower is more pressing)" home={h.ppda} away={a.ppda} format={v => v.toFixed(1)} lowerIsBetter /><Versus label="Field tilt" home={h.fieldTilt} away={a.fieldTilt} format={v => `${Math.round(v)}%`} /><Versus label="Set-piece xG" home={h.setPieceXg} away={a.setPieceXg} format={v => v.toFixed(2)} /><Versus label="Counterattack xG" home={h.counterXg} away={a.counterXg} format={v => v.toFixed(2)} />
          {([['Tackles won', 'tackles'], ['Interceptions', 'interceptions'], ['Clearances', 'clearances'], ['Saves', 'saves'], ['Corners', 'corners'], ['Offsides', 'offsides'], ['Fouls', 'fouls'], ['Yellow cards', 'yellows'], ['Red cards', 'reds']] as const).map(([l, k]) => <Versus key={k} label={l} home={h[k]} away={a[k]} format={int} lowerIsBetter={['offsides', 'fouls', 'yellows', 'reds'].includes(k)} />)}
          <Versus label="Distance (km)" home={h.distanceKm} away={a.distanceKm} format={v => v.toFixed(1)} /></Panel></div>}
      {tab === 'Players' && <Panel flush><DataTable rows={r.players!.filter(p => p.clubId === club)} cols={cols} rowKey={p => p.playerId} sort={{ id: 'rating', desc: true }} caption="Player statistics" /></Panel>}
      {tab === 'Positions' && r.networks && r.tracks && <><div className="grid gap-3 xl:grid-cols-2">
        <Panel title="Passing network"><PassNetwork links={r.networks[side]} tracks={r.tracks} side={side} info={id => ({ name: name(id), shirt: players.get(id)?.shirt ?? null })} /><p className="pt-1.5 text-xs text-muted-foreground">Average positions, attacking right. Thicker lines mean more passes between two players.</p></Panel>
        <Panel title="Defensive actions"><DefensiveMap actions={r.defensive ?? []} side={side} name={name} /></Panel>
        <Panel title="Heat map" action={<select aria-label="Player" className="h-7 border border-input bg-background px-2 text-sm" value={heat?.player ?? ''} onChange={e => setWho(Number(e.target.value))}>{tracks.map(t => <option key={t.player} value={t.player}>{name(t.player)}</option>)}</select>}>{heat && <><HeatMap heat={heat.heat} label={`Where ${name(heat.player)} spent the match`} /><p className="pt-1.5 text-xs text-muted-foreground">{heat.distanceKm.toFixed(1)} km covered, {heat.sprintKm.toFixed(2)} km sprinting, {Math.round(heat.endCondition * 100)}% condition at the end.</p></>}</Panel>
        {r.shapes && <Panel title="Shapes by phase" flush><table className="w-full text-sm"><thead className="text-xs text-muted-foreground"><tr className="border-b border-line [&>th]:h-8 [&>th]:px-3 [&>th]:text-left [&>th]:font-medium"><th>Phase</th><th>{r.home}</th><th>{r.away}</th></tr></thead><tbody><tr className="border-b border-line/60 [&>td]:h-9 [&>td]:px-3"><td>Formation</td>{r.tactics!.map((t, i) => <td key={i} className="num text-lg font-semibold">{t.formation}</td>)}</tr>{Object.keys(r.shapes[0]).map(p => <tr key={p} className="border-b border-line/60 [&>td]:h-9 [&>td]:px-3"><td>{words(p)}</td>{r.shapes!.map((s, i) => <td key={i} className="num text-lg font-semibold">{s[p]}</td>)}</tr>)}</tbody></table></Panel>}</div></>}
      {tab === 'Commentary' && r.commentary && <Panel flush title={<Segmented label="Detail" value={level} onChange={setLevel} options={[{ value: 'KEY', label: 'Key moments' }, { value: 'HIGHLIGHT', label: 'Highlights' }, { value: 'DETAIL', label: 'Everything' }]} />}><div className="max-h-[75dvh] overflow-y-auto"><Commentary lines={r.commentary} names={[r.home, r.away]} level={level} /></div></Panel>}
    </>}
  </div>
}

/** What the scouts and the match plan got right. Nothing is shown when there was neither. */
function PlanReview({ id }: { id: number }) {
  const c = useClub(), v = useApi<ScoutReview>(`/careers/${c.id}/scouting/${id}/review`).data?.review
  if (!v || (!v.moves.length && !v.findings.length)) return null
  return <Panel title="Did the preparation work?" flush><p className="border-b border-line px-3 py-2 text-sm">{v.summary}</p>
    <ul>{v.moves.map(m => <li key={m.move} className="flex gap-3 border-b border-line/60 px-3 py-2 text-sm"><span className={'num w-20 shrink-0 text-base font-semibold ' + (m.helped === null ? 'text-muted-foreground' : m.helped ? 'text-good' : 'text-bad')}>{m.helped === null ? 'Unclear' : m.helped ? 'Helped' : 'No help'}</span><span><b className="font-medium">{MOVES[m.move]?.[0]}</b><span className="block text-xs text-muted-foreground">{m.result}</span></span></li>)}
      {v.findings.map(x => <li key={x.finding.measure + String(x.finding.high)} className="flex gap-3 border-b border-line/60 px-3 py-2 text-sm"><span className={'num w-20 shrink-0 text-base font-semibold ' + (x.verdict === 'RIGHT' ? 'text-good' : x.verdict === 'WRONG' ? 'text-bad' : 'text-muted-foreground')}>{x.verdict === 'RIGHT' ? 'Right' : x.verdict === 'WRONG' ? 'Wrong' : 'Unclear'}</span><span>{x.finding.text}<span className="block text-xs text-muted-foreground">{x.actual}</span></span></li>)}</ul></Panel>
}

/** What the other bench had planned. The backend only tells after the match. */
function RivalNotes({ id }: { id: number }) {
  const c = useClub(), v = useApi<RivalPlan>(`/careers/${c.id}/managers/plans/${id}`).data
  if (!v?.changes.length) return null
  return <Panel title={`What ${v.manager} prepared for you`} flush action={<span className="text-xs text-muted-foreground">Watched {v.matchesWatched} of your matches</span>}><ul>{v.changes.map(x => <li key={x.title} className="border-b border-line/60 px-3 py-2 text-sm last:border-0"><b className="font-medium">{x.title}</b><span className="block text-xs text-muted-foreground">{x.why}</span></li>)}</ul></Panel>
}

const weather = (w: { temperatureC: number; rain: number; snow: number; windMs: number }) => `${Math.round(w.temperatureC)}°C, ${w.snow > 0.1 ? 'snow' : w.rain > 0.6 ? 'heavy rain' : w.rain > 0.1 ? 'rain' : 'dry'}${w.windMs > 10 ? ', strong wind' : w.windMs > 6 ? ', windy' : ''}`
