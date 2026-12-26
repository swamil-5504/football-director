import { HeartPulse, Mic, Newspaper } from 'lucide-react'
import { Link } from 'react-router'

import { AwayCrest, ClubMatchRow, HomeCrest, useClub } from '@/components/fixture'
import { ClubLink, Condition, Crest, FormGuide, morale, PlayerLink, Pos, Rating, Face } from '@/components/football'
import { Empty, Load, Panel } from '@/components/ui-kit'
import { Button } from '@/components/ui/button'
import { useApi, useMedia } from '@/lib/api'
import { date, longDate, ordinal, shortDate, signed, stageName, time } from '@/lib/format'
import { cn } from '@/lib/utils'
import { usePress } from '@/lib/press'
import type { Fixture, Portal } from '@/types/api'

export function Home() {
  const c = useClub(), base = `/career/${c.id}`, press = usePress(c.id)
  return <Load q={useApi<Portal>(`/careers/${c.id}/portal`)}>{p => (
    <div className="grid gap-3 xl:grid-cols-[minmax(0,1.55fr)_minmax(0,1fr)]">
      <div className="flex min-w-0 flex-col gap-3">
        {p.upcoming[0] ? <Next f={p.upcoming[0]} base={base} due={c.dueFixture?.id === p.upcoming[0].id} /> : <Panel title="Next match"><Empty>No matches left this season. Advance to start the next one.</Empty></Panel>}
        {press.data && !press.data.answers?.length && <Link to={`${base}/press`} className="flex items-center gap-3 border border-line bg-card px-3 py-2.5 text-sm hover:bg-raise"><Mic className="size-4 text-warn" /><span><b className="font-semibold">The press is waiting.</b> <span className="text-muted-foreground">{press.data.questions.length} questions {press.data.stage === 'BEFORE' ? 'before the match' : 'about the match'}</span></span></Link>}
        <div className="grid gap-3 lg:grid-cols-2">
          <Panel title="Latest results" flush action={<Link className="text-xs text-muted-foreground hover:text-foreground" to={`${base}/matches`}>All matches</Link>}>{p.recent.length ? p.recent.map(f => <ClubMatchRow key={f.id} f={f} club={c.clubId} base={base} />) : <Empty>Your first match is still to come.</Empty>}</Panel>
          <Panel title="Coming up" flush>{p.upcoming.slice(1).map(f => <ClubMatchRow key={f.id} f={f} club={c.clubId} base={base} />)}{p.upcoming.length < 2 && <Empty>Nothing else is scheduled yet.</Empty>}</Panel>
        </div>
        <Panel title={<span className="flex items-center gap-2"><Newspaper className="size-4 text-muted-foreground" />News</span>} flush>
          {p.news.length ? <ul className="max-h-[420px] overflow-y-auto">{p.news.map((n, i) => (
            <li key={n.id} className={cn('border-b border-line/70 px-3 py-2.5', i === 0 && 'bg-raise/50')}><div className="flex items-baseline justify-between gap-3"><h3 className={cn('font-semibold leading-snug', i === 0 ? 'text-xl' : 'text-[16px]')}>{n.fixtureId ? <Link className="hover:text-primary" to={`${base}/report/${n.fixtureId}`}>{n.title}</Link> : n.title}</h3><span className="shrink-0 text-xs text-muted-foreground">{n.publication && `${n.publication}, `}{shortDate(n.newsDate)}</span></div><p className="mt-0.5 max-w-[75ch] text-[13px] text-muted-foreground">{n.body}</p></li>))}</ul> : <Empty>No news yet.</Empty>}
        </Panel>
      </div>
      <div className="flex min-w-0 flex-col gap-3">
        <Panel title={p.standing?.competition ?? 'League'} flush action={p.standing && p.standing.played > 0 && <span className="text-xs text-muted-foreground">{ordinal(p.standing.position)} of {p.standing.clubs}</span>}>
          <table className="w-full text-[13px]"><thead className="text-xs text-muted-foreground"><tr className="border-b border-line [&>th]:h-7 [&>th]:font-medium"><th className="w-8 text-right">#</th><th className="pl-3 text-left">Club</th><th className="text-right">P</th><th className="text-right">GD</th><th className="px-3 text-right">Pts</th><th className="hidden pr-3 text-right sm:table-cell">Form</th></tr></thead>
            <tbody>{p.table.map(r => <tr key={r.clubId} className={cn('border-b border-line/60 [&>td]:h-[26px]', r.clubId === c.clubId && 'bg-primary/10 font-semibold')}><td className="text-right text-muted-foreground">{r.position}</td><td className="pl-3"><span className="flex items-center gap-2"><Crest id={r.clubId} code={r.code} primary={r.primaryColor} secondary={r.secondaryColor} size={18} /><ClubLink id={r.clubId} className="truncate">{r.name}</ClubLink></span></td><td className="text-right">{r.played}</td><td className="text-right">{signed(r.goalDifference)}</td><td className="px-3 text-right font-bold">{r.officialPoints}</td><td className="hidden pr-3 text-right sm:table-cell"><FormGuide form={r.form ?? ''} /></td></tr>)}</tbody></table>
        </Panel>
        <Panel title="Squad condition"><dl className="grid grid-cols-3 gap-3 text-sm [&_dt]:text-xs [&_dt]:text-muted-foreground"><div><dt>Average condition</dt><dd className="mt-1"><Condition value={p.squad.condition} /></dd></div><div><dt>Mood</dt><dd className="num text-xl font-semibold">{morale(p.squad.morale)}</dd></div><div><dt>Needing rest</dt><dd className="num text-xl font-semibold">{p.squad.tired} of {p.squad.players}</dd></div></dl></Panel>
        <Panel title={<span className="flex items-center gap-2"><HeartPulse className="size-4 text-muted-foreground" />Unavailable</span>} flush>{p.absences.length ? <ul>{p.absences.map(a => <li key={a.id} className="flex items-center gap-2.5 border-b border-line/70 px-3 py-1.5 text-sm"><Face id={a.id} name={a.name} size={26} /><PlayerLink id={a.id} className="font-medium">{a.name}</PlayerLink><Pos value={a.positions.split(',')[0]} /><span className="ml-auto text-right text-xs text-bad">{a.injuredUntil && a.injuredUntil > c.today ? `${a.injury}, back ${date(a.injuredUntil)}` : `Suspended for ${a.suspendedMatches} ${a.suspendedMatches === 1 ? 'match' : 'matches'}`}</span></li>)}</ul> : <Empty>Everyone is fit and available.</Empty>}</Panel>
        <Panel title="In form" flush>{p.leaders.length ? <ul>{p.leaders.map(l => <li key={l.id} className="flex items-center gap-2.5 border-b border-line/70 px-3 py-1.5 text-sm"><Face id={l.id} name={l.name} size={30} /><PlayerLink id={l.id} className="font-medium">{l.name}</PlayerLink><span className="ml-auto text-xs text-muted-foreground">{l.goals} goals, {l.assists} assists in {l.apps}</span><Rating value={l.rating} /></li>)}</ul> : <Empty>Ratings appear after the first match.</Empty>}</Panel>
      </div>
    </div>)}</Load>
}

function Next({ f, base, due }: { f: Fixture; base: string; due: boolean }) {
  const img = useMedia().data?.stadiums[f.homeId]
  return (
    <section className="relative overflow-hidden border border-line bg-card">
      {img && <><img src={img} alt="" className="absolute inset-0 size-full object-cover" /><div className="absolute inset-0 bg-[#0a111d]/75" /></>}
      <div className="relative px-5 py-6">
        <p className="text-center text-sm">{f.competition}, {stageName(f)}</p>
        <div className="my-4 grid grid-cols-[1fr_auto_1fr] items-center gap-4">
          <Link to={`${base}/club/${f.homeId}`} className="flex flex-col items-center gap-2 text-center"><HomeCrest f={f} size={76} /><span className="num text-2xl font-bold leading-none">{f.home}</span></Link>
          <div className="text-center"><p className="num text-4xl font-bold">{time(f.matchTime)}</p></div>
          <Link to={`${base}/club/${f.awayId}`} className="flex flex-col items-center gap-2 text-center"><AwayCrest f={f} size={76} /><span className="num text-2xl font-bold leading-none">{f.away}</span></Link>
        </div>
        <p className="text-center text-sm text-[#c4cede]">{longDate(f.matchDate)}{f.stadium && !f.neutral ? `, ${f.stadium}` : ''}</p>
        <div className="mt-4 flex justify-center gap-2"><Button size="lg" nativeButton={false} render={<Link to={`${base}/preview/${f.id}`} />}>{due ? 'Go to the match' : 'Opposition report'}</Button><Button size="lg" variant="secondary" nativeButton={false} render={<Link to={`${base}/tactics`} />}>Tactics</Button></div>
      </div>
    </section>
  )
}
