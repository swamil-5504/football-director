import { useMutation } from '@tanstack/react-query'
import { useMemo, useState } from 'react'
import { Link, useParams } from 'react-router'
import { toast } from 'sonner'

import { Chart, axis, HOME, tooltip } from '@/components/chart'
import { useClub } from '@/components/fixture'
import { ClubLink, Condition, Crest, Face, levelColor, morale, Pos, Rating } from '@/components/football'
import { Pitch } from '@/components/pitch'
import { Empty, Load, Panel, Segmented } from '@/components/ui-kit'
import { Button } from '@/components/ui/button'
import { Talks, Target } from '@/features/market/forms'
import { call, useApi, useMedia, useMeta, worldChanged } from '@/lib/api'
import { PageTitle, Section } from '@/lib/sections'
import { between, date, money, shortDate, words } from '@/lib/format'
import { cn } from '@/lib/utils'
import { selectClass } from '@/features/tactics/SlotEditor'
import type { Credit, PlayerProfile, Recruitment } from '@/types/api'

// Where each position plays, for the suitability map (attacking to the right).
const SPOT: Record<string, [number, number]> = { GK: [6, 34], CB: [22, 34], LB: [26, 9], RB: [26, 59], LWB: [40, 8], RWB: [40, 60], DM: [41, 34], CM: [54, 34], LM: [58, 10], RM: [58, 58], AM: [70, 34], LW: [82, 11], RW: [82, 57], ST: [92, 34] }
const src = (s: string) => (s === 'ESTIMATED' ? 'estimated' : s === 'GENERATED' ? 'invented' : null)
const Tag = ({ s }: { s: string }) => (src(s) ? <span className="ml-1.5 text-xs text-warn">{src(s)}</span> : null)

export function Player() {
  const c = useClub(), { playerId } = useParams()
  return <Load q={useApi<PlayerProfile>(`/careers/${c.id}/players/${playerId}`)}>{p => <Profile p={p} today={c.today} base={`/career/${c.id}`} />}</Load>
}

function Profile({ p, today, base }: { p: PlayerProfile; today: string; base: string }) {
  const meta = useMeta(), media = useMedia()
  const credit = useApi<Credit[]>('/media/credits').data?.find(x => x.kind === 'PLAYER' && x.subject === p.name && media.data?.players[p.id])
  const groups = useMemo(() => Object.entries(Object.groupBy(meta.data?.attributes ?? [], a => a.group)), [meta.data])
  const keeper = p.positions.startsWith('GK'), form = useMemo(() => [...p.matches].reverse().slice(-12), [p.matches])
  const option = useMemo(() => ({
    grid: { left: 30, right: 10, top: 12, bottom: 22 }, tooltip: { trigger: 'axis', ...tooltip, formatter: (x: { dataIndex: number }[]) => { const m = form[x[0].dataIndex]; return `${m.home} ${m.homeGoals}–${m.awayGoals} ${m.away}<br>Rating ${Number(m.rating).toFixed(1)}, ${m.minutes} minutes` } },
    xAxis: { type: 'category', data: form.map(m => shortDate(m.matchDate).replace(/^\w+,? /, '')), ...axis }, yAxis: { type: 'value', min: 4, max: 10, interval: 2, ...axis },
    series: [{ type: 'line', data: form.map(m => Number(m.rating)), lineStyle: { width: 2, color: HOME }, itemStyle: { color: HOME }, symbolSize: 8 }],
  }), [form])
  const injured = p.injuredUntil && p.injuredUntil > today
  return (
    <div className="flex flex-col gap-3">
      <PageTitle>{p.name}</PageTitle><Section title="Profile">
      <header className="flex flex-wrap gap-5 phone:gap-0 phone:overflow-clip phone:rounded-xl phone:border-x-0 phone:border-b-0 border border-line bg-card" style={{ borderTop: `4px solid ${p.primaryColor ?? '#5b6d8c'}` }}>
        <Face id={p.id} name={p.name} size={148} className="rounded-none phone:m-3 phone:size-24! phone:rounded-lg" />
        <div className="min-w-60 flex-1 py-3 land:py-2.5 land:[&>*]:mt-1.5">
          <h1 className="text-[42px] font-bold leading-none land:hidden">{p.shirt && <span className="mr-3 text-muted-foreground">{p.shirt}</span>}{p.name}</h1>
          <p className="mt-2 flex items-center gap-2">{p.clubId ? <><Crest id={p.clubId} code={p.code!} primary={p.primaryColor!} secondary={p.secondaryColor!} /><ClubLink id={p.clubId} className="font-medium">{p.club}</ClubLink></> : <span className="font-medium text-good">Free agent</span>}<span className="ml-2 flex gap-1">{p.positions.split(',').map(x => <Pos key={x} value={x} />)}</span><Tag s={p.positionsSource} /></p>
          {(injured || p.suspendedMatches > 0) && <p className="mt-2 text-bad">{injured ? `${p.injury}, expected back ${date(p.injuredUntil!)}` : `Suspended for ${p.suspendedMatches} ${p.suspendedMatches === 1 ? 'match' : 'matches'}`}</p>}
          {p.source === 'GENERATED' && <p className="mt-2 text-sm text-warn">This player is invented to complete the squad.</p>}
          <div className="mt-3 flex flex-wrap items-center gap-x-6 gap-y-2 text-sm"><Condition value={p.condition} /><span>Mood <b>{morale(p.morale)}</b></span><span>{p.seasonYellows} league {p.seasonYellows === 1 ? 'booking' : 'bookings'} this season</span></div>
          <Desk p={p} />
          {p.knowledge < 1 && <Watch p={p} />}
          {credit && <p className="mt-3 text-xs text-muted-foreground">Photo: {credit.author}, <a className="underline" href={credit.page} target="_blank" rel="noreferrer">{credit.licence}</a></p>}
        </div>
        <dl className="grid grid-cols-2 content-center gap-x-6 gap-y-1.5 border-l border-line px-5 py-3 text-sm sm:grid-cols-[repeat(4,auto)] land:order-last land:w-full land:border-l-0 land:border-t land:gap-y-1 land:py-2 [&_dt]:text-muted-foreground">
          <dt>Age</dt><dd>{p.age} ({date(p.dob)})</dd><dt>Contract</dt><dd>{date(p.contractUntil)}<Tag s="ESTIMATED" /></dd>
          <dt>Nationality</dt><dd>{p.nationality}{p.nationality2 ? `, ${p.nationality2}` : ''}</dd><dt>Weekly wage</dt><dd>{money(p.wage)}<Tag s="ESTIMATED" /></dd>
          <dt>Height</dt><dd>{p.height ? `${p.height} cm` : 'Unknown'}</dd><dt>Value</dt><dd>{money(p.value)}<Tag s="ESTIMATED" /></dd>
          <dt>Foot</dt><dd>{words(p.foot)}<Tag s={p.footSource} /></dd><dt>International caps</dt><dd>{p.caps}</dd>
        </dl>
        <div className="flex items-center gap-6 border-l border-line px-6 py-3 text-center land:border-l-0 land:px-4">{([['Ability', p.ability, p.abilityRange], ['Potential', p.potential, p.potentialRange]] as const).map(([l, v, r]) => <div key={l}><p className={cn('num font-bold leading-none', r.low === r.high ? 'text-5xl' : 'text-[34px]')} style={{ color: levelColor(v) }}>{between(r)}</p><p className="mt-1 text-xs text-muted-foreground">{l}</p></div>)}</div>
      </header></Section>
      <div className="grid gap-3 xl:grid-cols-[minmax(0,1.5fr)_minmax(0,1fr)]">
        <Panel title="Attributes" action={<span className="text-xs text-muted-foreground">{p.knowledge < 1 ? `As your scouts see them. Confidence: ${words(p.confidence).toLowerCase()}.` : 'Estimated by the game.'} Marked ones matter most in this position.</span>}>
          <div className="grid gap-x-7 gap-y-4 sm:grid-cols-3">{groups.filter(([g]) => keeper || !/keep|^GK/i.test(g)).map(([g, as]) => (
            <section key={g}><h3 className="mb-1 border-b border-line pb-1 text-[16px] font-semibold">{words(g)}</h3><dl>{as!.map(a => { const v = p.attributes[a.id], k = p.keyAttributes.includes(a.id); return <div key={a.id} className={cn('flex h-[25px] items-center justify-between border-l-2 border-transparent pl-2 text-[13.5px]', k && 'border-primary bg-primary/[0.06]')}><dt className={k ? 'font-medium' : 'text-muted-foreground'}>{words(a.id.replace(/^GK_/, ''))}</dt><dd className="num text-[17px] font-semibold" style={{ color: levelColor(v) }}>{v}</dd></div> })}</dl></section>))}</div>
        </Panel>
        <div className="flex flex-col gap-3">
          <Panel title="Best positions">
            <Pitch label={'Suitability by position: ' + p.suitability.filter(s => s.familiarity > 0.7).map(s => `${s.position} ${Math.round(s.rating * s.familiarity)}`).join(', ')}>{p.suitability.map(s => { const [x, y] = SPOT[s.position], v = s.rating * s.familiarity, strong = s.familiarity > 0.85; return <g key={s.position} opacity={strong ? 1 : 0.55}><circle cx={x} cy={y} r={strong ? 4.6 : 3.9} fill={strong ? '#16483a' : '#17303a'} stroke={strong ? '#4fd1a5' : '#53708a'} strokeWidth=".35" /><text x={x} y={y + 1.6} textAnchor="middle" fontSize="4.6" fontWeight="700" fill="#fff" fontFamily="Barlow Condensed">{Math.round(v)}</text><text x={x} y={y + 8} textAnchor="middle" fontSize="2.9" fill="#c4d6cf">{s.position}</text><title>{`${s.position}: ${Math.round(v)}, ${s.familiarity > 0.95 ? 'natural' : s.familiarity > 0.85 ? 'comfortable' : 'unfamiliar'}`}</title></g> })}</Pitch>
          </Panel>
          <Panel title="Recent ratings">{form.length > 1 ? <Chart height={170} option={option} label="Match ratings over the latest matches" /> : <Empty>At least two matches are needed to show a trend.</Empty>}</Panel>
        </div>
      </div>
      <Panel title="Matches this season" flush>{p.matches.length ? <div className="max-h-[420px] overflow-auto"><table className="w-full text-[13px]"><thead className="sticky top-0 bg-raise text-xs text-muted-foreground"><tr className="[&>th]:h-8 [&>th]:px-2 [&>th]:text-right [&>th]:font-medium"><th className="!text-left">Date</th><th className="!text-left">Match</th><th>Min</th><th>Gls</th><th>Ast</th><th>xG</th><th>xA</th><th>Shots</th><th>Key passes</th><th>Passes</th><th>Tackles</th><th>Int.</th><th>Dribbles</th><th>km</th><th>Rating</th></tr></thead>
        <tbody>{p.matches.map(m => <tr key={m.fixtureId} className="border-t border-line/70 hover:bg-accent/50 [&>td]:h-8 [&>td]:whitespace-nowrap [&>td]:px-2 [&>td]:text-right"><td className="!text-left text-muted-foreground">{shortDate(m.matchDate)}</td><td className="!text-left"><Link className="hover:text-primary" to={`${base}/report/${m.fixtureId}`}>{m.home} <b>{m.homeGoals}–{m.awayGoals}</b> {m.away}</Link></td><td>{m.minutes}</td><td>{m.goals}</td><td>{m.assists}</td><td>{Number(m.xg).toFixed(2)}</td><td>{Number(m.xa).toFixed(2)}</td><td>{m.shots}</td><td>{m.keyPasses}</td><td>{m.passesCompleted}/{m.passes}</td><td>{m.tackles}</td><td>{m.interceptions}</td><td>{m.dribblesCompleted}/{m.dribbles}</td><td>{Number(m.distance).toFixed(1)}</td><td><Rating value={m.rating} /></td></tr>)}</tbody></table></div> : <Empty>No matches this season yet.</Empty>}</Panel>
      {p.seasons.length > 0 && <Panel title="Career record in this world" flush><table className="w-full text-[13px]"><thead className="text-xs text-muted-foreground"><tr className="[&>th]:h-8 [&>th]:px-3 [&>th]:text-right [&>th]:font-medium"><th className="!text-left">Season</th><th className="!text-left">Competition</th><th className="!text-left">Club</th><th>Apps</th><th>Minutes</th><th>Goals</th><th>xG</th><th>Assists</th><th>Average</th></tr></thead><tbody>{p.seasons.map(s => <tr key={s.seasonYear + s.competition} className="border-t border-line/70 [&>td]:h-8 [&>td]:px-3 [&>td]:text-right"><td className="!text-left">{s.seasonYear}/{String(s.seasonYear + 1).slice(2)}</td><td className="!text-left">{s.competition}</td><td className="!text-left">{s.club}</td><td>{s.apps}</td><td>{s.minutes}</td><td>{s.goals}</td><td>{Number(s.xg).toFixed(1)}</td><td>{s.assists}</td><td><Rating value={s.rating} /></td></tr>)}</tbody></table></Panel>}
    </div>
  )
}

/** What the manager can do about this player's future. */
function Desk({ p }: { p: PlayerProfile }) {
  const c = useClub(), [open, setOpen] = useState(false), ours = (p.parentId ?? p.clubId) === c.clubId, borrowed = p.clubId === c.clubId && !ours
  const list = useMutation({ mutationFn: (listed: string) => call('PUT', `/careers/${c.id}/market/listings/${p.id}`, { listed }), onSuccess: worldChanged, onError: e => toast.error(e.message) })
  if (borrowed) return <p className="mt-3 text-sm text-muted-foreground">On loan at your club.</p>
  return <div className="mt-3 flex flex-wrap items-center gap-3 text-sm">
    <Button size="sm" variant="secondary" onClick={() => setOpen(true)}>{ours ? 'New contract' : 'Approach'}</Button>
    {ours && !p.parentId && <Segmented label="Availability to other clubs" value={p.listed} disabled={list.isPending} onChange={v => list.mutate(v)} options={[{ value: 'NO', label: 'Not listed' }, { value: 'SALE', label: 'For sale' }, { value: 'LOAN', label: 'For loan' }]} />}
    {ours && p.parentId && <span className="text-muted-foreground">Out on loan at {p.club}.</span>}
    {p.clubId === c.clubId && !p.registered && <span className="text-warn">Not registered, so cannot play in the league or cup.</span>}
    {open && (ours ? <Talks player={p} close={() => setOpen(false)} /> : <Target player={p.id} close={() => setOpen(false)} />)}
  </div>
}

/** Puts one scout on this player for as long as it takes. */
function Watch({ p }: { p: PlayerProfile }) {
  const c = useClub(), q = useApi<Recruitment>(`/careers/${c.id}/recruitment`), scouts = q.data?.scouts ?? [], on = scouts.find(s => s.playerId === p.id)
  const send = useMutation({ mutationFn: (id: number) => call('PUT', `/careers/${c.id}/recruitment/scouts/${id}/player/${p.id}`), onSuccess: async () => { await worldChanged(); toast.success(`A scout now watches ${p.name}`) }, onError: (e: Error) => toast.error(e.message) })
  if (!scouts.length) return null
  if (on) return <p className="mt-3 text-sm text-muted-foreground">{on.name} is watching {p.name}.</p>
  return <label className="mt-3 flex flex-wrap items-center gap-2 text-sm">Have a scout watch this player<select className={cn(selectClass, 'w-auto')} value="" disabled={send.isPending} onChange={e => e.target.value && send.mutate(Number(e.target.value))}><option value="">Choose a scout</option>{scouts.map(s => <option key={s.id} value={s.id}>{s.name} ({s.since ? 'busy' : 'free'})</option>)}</select></label>
}
