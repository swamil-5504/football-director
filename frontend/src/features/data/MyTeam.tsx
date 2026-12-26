import { useMemo, useState } from 'react'

import { AWAY, axis, Chart, HOME, tooltip } from '@/components/chart'
import { useClub } from '@/components/fixture'
import { Pitch } from '@/components/pitch'
import { Empty, Load, Panel, Segmented } from '@/components/ui-kit'
import { HeatMap } from '@/features/match/maps'
import { selectClass } from '@/features/tactics/SlotEditor'
import { useApi } from '@/lib/api'
import { ordinal, shortDate, surname, words } from '@/lib/format'
import { cn } from '@/lib/utils'
import type { MapPoint, SeasonMaps, Squad, TeamView } from '@/types/api'

/** Everything about the user's own team over the season: ranks, advice, trend and pitch maps. */
export function MyTeam() {
  const c = useClub()
  return <Load q={useApi<TeamView>(`/careers/${c.id}/analytics/team`)}>{t => !t.profile?.matches ? <Panel><Empty>Your season analysis starts after your first league match.</Empty></Panel> : <>
    <div className="grid items-start gap-3 xl:grid-cols-[minmax(0,1.35fr)_minmax(0,1fr)]"><Ranks t={t} /><div className="flex flex-col gap-3"><Advice t={t} /><Trend t={t} /></div></div><Maps /></>}</Load>
}

function Ranks({ t }: { t: TeamView }) {
  const groups = Object.entries(Object.groupBy(t.profile.metrics, m => m.area))
  return <Panel title="Where you rank in the league" flush action={<span className="text-xs text-muted-foreground">Average per match, {t.profile.matches} matches</span>}><div className="grid md:grid-cols-2">{groups.map(([area, ms]) => <section key={area} className="border-b border-r border-line/60 px-3 py-2.5"><h3 className="mb-1 text-[17px] font-semibold">{words(area)}</h3><ul className="flex flex-col gap-1.5">{ms!.map(m => { const p = m.teams > 1 ? 1 - (m.rank - 1) / (m.teams - 1) : 0.5; return <li key={m.id} className="grid grid-cols-[1fr_52px_40px] items-center gap-2 text-sm" title={`League average ${m.average}`}><span><span className="block leading-tight">{m.label}</span><span className="mt-0.5 block h-1 bg-input/60"><span className={cn('block h-full', p > 0.66 ? 'bg-good' : p < 0.34 ? 'bg-bad' : 'bg-warn')} style={{ width: `${Math.max(3, 100 * p)}%` }} /></span></span><span className="num text-right text-base">{Math.abs(m.value) < 10 ? m.value.toFixed(2) : m.value.toFixed(1)}</span><b className="num text-right text-base">{ordinal(m.rank)}</b></li> })}</ul></section>)}</div></Panel>
}

function Advice({ t }: { t: TeamView }) {
  return <Panel title="What your analysts see" flush action={<span className="text-xs text-muted-foreground">From {t.profile.matches} {t.profile.matches === 1 ? 'match' : 'matches'}</span>}>{t.profile.advice.length ? <ul>{t.profile.advice.map(a => <li key={a.title} className="border-b border-line/60 px-3 py-2.5"><h3 className="text-[17px] font-semibold leading-snug">{a.title}</h3><p className="text-sm text-[#c4cede]">{a.text}</p><p className="mt-0.5 text-xs text-muted-foreground">{a.evidence}</p></li>)}</ul> : <Empty>Nothing stands out against the rest of the league.</Empty>}</Panel>
}

function Trend({ t }: { t: TeamView }) {
  const option = useMemo(() => {
    const f = t.form, mean = (k: 'xg' | 'xga', i: number) => { const w = f.slice(Math.max(0, i - 4), i + 1); return Number((w.reduce((n, x) => n + x[k], 0) / w.length).toFixed(2)) }
    return { grid: { left: 34, right: 14, top: 30, bottom: 26 }, tooltip: { ...tooltip, trigger: 'axis', formatter: (ps: { dataIndex: number; seriesName: string; value: number }[]) => { const m = f[ps[0].dataIndex]; return `<b>${m.home ? 'Home' : 'Away'} against ${m.opponent}, ${m.goals}–${m.conceded}</b><br>xG ${m.xg.toFixed(2)}, against ${m.xga.toFixed(2)}<br>${ps.map(p => `${p.seriesName}: ${p.value}`).join('<br>')}` } }, legend: { top: 0, left: 0, textStyle: { color: '#c4cede' }, itemWidth: 14, itemHeight: 3, icon: 'rect' },
      xAxis: { type: 'category', data: f.map(m => shortDate(m.date)), ...axis, splitLine: { show: false } }, yAxis: { type: 'value', min: 0, ...axis },
      series: [{ name: 'xG', type: 'line', data: f.map((_, i) => mean('xg', i)), itemStyle: { color: HOME }, lineStyle: { width: 2 }, symbolSize: 8 }, { name: 'xG against', type: 'line', data: f.map((_, i) => mean('xga', i)), itemStyle: { color: AWAY }, lineStyle: { width: 2 }, symbolSize: 8 }] }
  }, [t.form])
  return <Panel title="Chances, average of the last five">{t.form.length > 1 ? <Chart option={option} height={230} label="Expected goals for and against, rolling average" /> : <Empty>The trend needs two matches.</Empty>}</Panel>
}

const VIEWS = ['Touches', 'Shots', 'Defending', 'Pressing', 'Entries', 'Positions'], ABOUT: Record<string, string> = { Touches: 'Where the team or player spent time. Brighter means longer.', Shots: 'Circle size is chance quality. Solid with a ring is a goal.', Defending: 'Tackles, interceptions and clearances.', Pressing: 'Balls won in the opponent’s half.', Entries: 'Where the ball arrived in the final third (hollow) or the box (solid).', Positions: 'Average position of players with at least an hour.' }

function Maps() {
  const c = useClub(), [who, setWho] = useState(0), [view, setView] = useState('Shots'), squad = useApi<Squad>(`/careers/${c.id}/squad`)
  return <Panel title={<Segmented label="Map" value={view} onChange={setView} options={VIEWS.map(v => ({ value: v, label: v }))} />} action={view !== 'Positions' && <select aria-label="Player" className={cn(selectClass, 'w-52')} value={who} onChange={e => setWho(Number(e.target.value))}><option value={0}>Whole team</option>{squad.data?.players.filter(p => p.apps > 0).map(p => <option key={p.id} value={p.id}>{p.name}</option>)}</select>}>
    <Load q={useApi<SeasonMaps>(`/careers/${c.id}/analytics/maps${who && view !== 'Positions' ? `?player=${who}` : ''}`)}>{m => <div className="mx-auto max-w-[980px]"><View m={m} view={view} name={id => squad.data?.players.find(p => p.id === id)?.name ?? 'Former player'} /><p className="pt-1.5 text-sm text-muted-foreground">{ABOUT[view]} Attacking to the right, {m.matches} matches{view === 'Shots' && `, ${m.shots.length} shots, ${m.shots.reduce((n, s) => n + s.xg, 0).toFixed(1)} xG, ${m.shots.filter(s => s.outcome === 'GOAL').length} goals`}.</p></div>}</Load></Panel>
}

function View({ m, view, name }: { m: SeasonMaps; view: string; name: (id: number) => string }) {
  if (view === 'Touches') return <HeatMap heat={m.heat} label="Season heat map" />
  if (view === 'Positions') return <Pitch label="Average positions">{m.average.map(a => <g key={a.player} opacity={0.45 + 0.55 * Math.min(1, a.minutes / Math.max(1, ...m.average.map(x => x.minutes)))}><circle cx={a.x} cy={a.y} r="1.7" fill={HOME} stroke="#fff" strokeWidth=".35" /><text x={a.x} y={a.y + 4.2} textAnchor="middle" fontSize="2.2" fill="#fff" stroke="#0f2a24" strokeWidth=".5" paintOrder="stroke">{surname(a.name)}</text><title>{`${a.name}, ${Math.round(a.minutes)} minutes`}</title></g>)}</Pitch>
  const points: MapPoint[] = view === 'Shots' ? [...m.shots].sort((a, b) => Number(a.outcome === 'GOAL') - Number(b.outcome === 'GOAL')) : view === 'Defending' ? m.defending : view === 'Pressing' ? m.pressing : m.entries
  return <Pitch label={`${view}, ${points.length} actions`}>{points.map((p, i) => { const strong = p.outcome === 'GOAL' || p.kind === 'BOX' || view === 'Defending' || view === 'Pressing'; return <circle key={i} cx={p.x} cy={p.y} r={view === 'Shots' ? 0.8 + 2.6 * Math.sqrt(p.xg) : 0.75} fill={HOME} fillOpacity={strong ? 0.85 : 0.2} stroke={p.outcome === 'GOAL' ? '#fff' : HOME} strokeWidth={p.outcome === 'GOAL' ? 0.45 : 0.25}><title>{`${name(p.player)}: ${words(p.kind)}${view === 'Shots' ? `, ${p.xg.toFixed(2)} xG, ${words(p.outcome).toLowerCase()}` : ''}`}</title></circle> })}</Pitch>
}
