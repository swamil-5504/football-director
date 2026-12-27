import { ChevronRight, Mic } from 'lucide-react'
import { useState, type ReactNode } from 'react'
import { Link } from 'react-router'

import { AwayCrest, Ground, HomeCrest, resultFor, score, useClub } from '@/components/fixture'
import { Crest, morale } from '@/components/football'
import { Empty } from '@/components/ui-kit'
import { buttonVariants } from '@/components/ui/button'
import { Dialog, DialogContent, DialogTitle } from '@/components/ui/dialog'
import { ordinal, pct, shortDate, signed, stageName, time } from '@/lib/format'
import { nightOf } from '@/lib/night'
import { cn } from '@/lib/utils'
import type { Fixture, Portal } from '@/types/api'

const tile = 'flex min-w-0 flex-col rounded-xl bg-card p-3 text-left outline-none active:bg-accent focus-visible:ring-2 focus-visible:ring-ring'
const Head = ({ children, aside }: { children: ReactNode; aside?: ReactNode }) => <span className="mb-1 flex items-center justify-between gap-2 text-xs text-muted-foreground"><span className="truncate">{children}</span><span className="flex shrink-0 items-center">{aside}<ChevronRight className="size-4" /></span></span>
const RESULT = { W: 'bg-good text-primary-foreground', D: 'bg-input', L: 'bg-bad text-[#2b060a]' }

/** Home on a phone: everything a manager looks at first, on one screen without scrolling when the phone is held sideways. */
export function PhoneHome({ p, press }: { p: Portal; press: number }) {
  const c = useClub(), base = `/career/${c.id}`, f = p.upcoming[0], [news, setNews] = useState(false), out = p.absences.length
  const at = p.table.findIndex(r => r.clubId === c.clubId), from = Math.max(0, Math.min(at - 2, p.table.length - 5)), near = p.table.slice(from, from + 5)
  return (
    <div className="grid gap-2.5 land:h-[calc(100dvh-62px-env(safe-area-inset-bottom))] land:min-h-[290px] land:grid-cols-[minmax(0,1.25fr)_minmax(0,1fr)]">
      {f ? <NextMatch f={f} p={p} base={base} due={c.dueFixture?.id === f.id} /> : <section className={cn(tile, 'justify-center')}><Empty>No matches left this season.</Empty></section>}
      <div className="grid min-h-0 grid-cols-2 gap-2.5 land:grid-rows-[minmax(0,1fr)_auto]">
        <Link to={`${base}/competitions`} className={cn(tile, 'col-span-2 min-h-0 overflow-hidden')}>
          <Head aside={p.standing && p.standing.played > 0 && <b className="text-foreground">{ordinal(p.standing.position)}</b>}>{p.standing?.competition ?? 'League'}</Head>
          <ul className="flex min-h-0 flex-1 flex-col justify-evenly">{near.map(r => <li key={r.clubId} className={cn('grid grid-cols-[1.5rem_1fr_2rem_2.25rem_2rem] items-center rounded-md px-1 py-0.5 text-sm', r.clubId === c.clubId && 'bg-[var(--club)] font-semibold text-[var(--club-ink)]')}>
            <span className="tabular-nums opacity-75">{r.position}</span><span className="flex min-w-0 items-center gap-2"><Crest id={r.clubId} code={r.code} primary={r.primaryColor} secondary={r.secondaryColor} size={18} /><span className="truncate">{r.name}</span></span><span className="text-right opacity-75">{r.played}</span><span className="text-right opacity-75">{signed(r.goalDifference)}</span><b className="text-right">{r.officialPoints}</b></li>)}</ul>
        </Link>
        <Link to={`${base}/squad`} className={tile}>
          <Head>Squad</Head>
          <span className="flex items-baseline gap-1.5"><b className="num text-3xl leading-none">{pct(p.squad.condition)}</b><span className="text-xs text-muted-foreground">fit</span></span>
          <span className="mt-1.5 text-sm">Mood: {morale(p.squad.morale).toLowerCase()}</span><span className={cn('text-sm', out ? 'text-bad' : 'text-muted-foreground')}>{out ? `${out} unavailable` : 'All available'}</span>
        </Link>
        <button type="button" onClick={() => setNews(true)} className={tile}>
          <Head>News</Head><span className="line-clamp-3 text-[15px] font-semibold leading-snug">{p.news[0]?.title ?? 'No news yet'}</span>
        </button>
        {press > 0 && <Link to={`${base}/press`} className="col-span-2 flex min-h-10 items-center gap-2 rounded-xl bg-warn px-3 text-sm font-semibold text-[#2b1c02] outline-none focus-visible:ring-2 focus-visible:ring-ring"><Mic className="size-4" />The press is waiting<ChevronRight className="ml-auto size-4" /></Link>}
      </div>
      <Dialog open={news} onOpenChange={setNews}><DialogContent className="sm:max-w-[640px]"><DialogTitle className="text-xl">News</DialogTitle>
        {p.news.length ? <ul>{p.news.map(n => <li key={n.id} className="border-b border-line py-3 last:border-0"><p className="text-xs text-muted-foreground">{n.publication && `${n.publication}, `}{shortDate(n.newsDate)}</p><h3 className="text-[17px] font-semibold leading-snug">{n.fixtureId ? <Link to={`${base}/report/${n.fixtureId}`} className="underline underline-offset-4">{n.title}</Link> : n.title}</h3><p className="mt-0.5 text-sm text-muted-foreground">{n.body}</p></li>)}</ul> : <Empty>No news yet.</Empty>}</DialogContent></Dialog>
    </div>
  )
}

function NextMatch({ f, p, base, due }: { f: Fixture; p: Portal; base: string; due: boolean }) {
  const c = useClub(), line = [...p.recent.slice(0, 2).reverse(), ...p.upcoming.slice(1)].slice(0, 4)
  return (
    <section data-night={nightOf(f)} className="relative flex min-h-[290px] flex-col overflow-hidden rounded-xl bg-card text-foreground land:min-h-0" style={{ backgroundImage: 'var(--sky)' }}>
      <Ground f={f} />
      <div className="relative flex flex-1 flex-col items-center justify-center gap-2.5 px-3 py-2">
        <p className="text-sm">{f.competition}, {stageName(f)}</p>
        <div className="grid w-full grid-cols-[1fr_auto_1fr] items-center gap-2 text-center">
          <span className="flex flex-col items-center gap-1.5"><HomeCrest f={f} size={66} /><b className="num text-xl leading-none">{f.home}</b></span>
          <span><b className="num block text-[40px] leading-none">{time(f.matchTime)}</b><span className="mt-1 block text-sm text-[#c4cede]">{shortDate(f.matchDate)}</span></span>
          <span className="flex flex-col items-center gap-1.5"><AwayCrest f={f} size={66} /><b className="num text-xl leading-none">{f.away}</b></span>
        </div>
        <div className="flex gap-2"><Link to={`${base}/preview/${f.id}`} className={buttonVariants({ size: 'lg', className: 'min-h-11 px-5' })}>{due ? 'Go to the match' : 'Scout them'}</Link><Link to={`${base}/tactics`} className={buttonVariants({ size: 'lg', variant: 'secondary', className: 'min-h-11 px-5' })}>Set the team</Link></div>
      </div>
      {line.length > 0 && <ul className="relative grid auto-cols-fr grid-flow-col bg-background/75 py-1.5">{line.map(m => { const r = resultFor(m, c.clubId), home = m.homeId === c.clubId; return <li key={m.id} className="flex min-w-0 items-center justify-center gap-2 px-1.5">
        {home ? <AwayCrest f={m} size={24} /> : <HomeCrest f={m} size={24} />}{r ? <span className={cn('num rounded px-1.5 text-sm font-bold', RESULT[r])}>{score(m)}</span> : <span className="text-xs leading-tight text-[#c4cede]">{shortDate(m.matchDate).replace(/^\w+,? /, '')}<br />{home ? 'Home' : 'Away'}</span>}</li> })}</ul>}
    </section>
  )
}
