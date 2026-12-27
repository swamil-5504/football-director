import { ArrowLeft, ChevronDown, Loader2, LogOut, Menu, ScrollText, type LucideIcon } from 'lucide-react'
import { useState, type ReactNode } from 'react'
import { Link, NavLink, useLocation, useNavigate } from 'react-router'

import { Crest } from '@/components/football'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogTitle } from '@/components/ui/dialog'
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger } from '@/components/ui/dropdown-menu'
import { shortDate } from '@/lib/format'
import { useLandscape } from '@/lib/phone'
import { SectionTabs } from '@/lib/sections'
import { cn } from '@/lib/utils'
import type { Career } from '@/types/api'

export type Item = readonly [to: string, label: string, icon: LucideIcon]
export interface Action { label: string; icon: LucideIcon; run: () => void }

/** The four places a manager goes all the time; the rest is one tap further away. */
const TABS = ['Home', 'Squad', 'Tactics', 'Matches'], WIDE = ['Home', 'Squad', 'Tactics', 'Training', 'Matches', 'Transfers', 'Competitions'], SHORT: Record<string, string> = { Competitions: 'Tables' }

const tab = 'relative flex min-h-[54px] land:min-h-0 flex-1 flex-col items-center justify-center gap-1 text-[11px] text-muted-foreground land:rounded-lg land:gap-0.5 land:text-[10.5px] land:text-[var(--club-ink)] outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-ring'
const lit = 'font-semibold text-foreground before:absolute before:inset-x-3 before:top-0 before:h-[3px] before:bg-primary land:before:hidden land:bg-[var(--club-ink)] land:text-[var(--club)]'

/** The phone's own frame: the next step at the top, and the way around within reach of a thumb. That is on the left when the phone is held sideways and at the bottom otherwise. */
export function PhoneFrame({ c, base, items, main, extra, busy, children }: { c: Career; base: string; items: readonly Item[]; main: Action | null; extra: Action[]; busy: boolean; children: ReactNode }) {
  const wide = useLandscape(), [all, setAll] = useState(false), [title, setTitle] = useState<string | null>(null), at = useLocation().pathname, to = (i: Item) => (i[0] ? `${base}/${i[0]}` : base)
  const places = wide ? WIDE : TABS, tabs = places.map(t => items.find(i => i[1] === t)!), rest = items.filter(i => !places.includes(i[1])), elsewhere = !tabs.some(i => (i[0] ? at.startsWith(to(i)) : at === base))
  // The app has no browser around it, so every page below the menu needs its own way back.
  const nav = useNavigate(), page = items.find(i => (i[0] ? at === to(i) || at.startsWith(`${to(i)}/`) : at === base))?.[1]
  const tile = 'flex min-h-[74px] land:min-h-[64px] flex-col items-center justify-center gap-2 bg-card px-1 text-center text-[13px] leading-tight outline-none active:bg-accent focus-visible:ring-2 focus-visible:ring-ring'
  return (
    <div data-titled={page ? '' : undefined} className="flex min-h-dvh flex-col land:pl-[60px]">
      <header className="sticky top-0 z-30 flex items-center gap-2.5 bg-background/95 pb-1.5 pl-[max(0.75rem,env(safe-area-inset-left))] pr-[max(0.75rem,env(safe-area-inset-right))] pt-[calc(env(safe-area-inset-top)+0.375rem)] land:px-3 land:py-1" >
        <Link to={`${base}/club/${c.clubId}`} aria-label={c.club} className="shrink-0 land:hidden"><Crest id={c.clubId} code={c.code} primary={c.primaryColor} secondary={c.secondaryColor} size={34} /></Link>
        {!page && <button type="button" aria-label="Back" onClick={() => void nav(-1)} className="-ml-1 grid size-10 shrink-0 place-items-center rounded-lg outline-none active:bg-accent focus-visible:ring-2 focus-visible:ring-ring"><ArrowLeft className="size-5" /></button>}
        <div className="min-w-0 flex-1 land:flex land:items-baseline land:gap-3">{(page ?? title) && <p className="num truncate text-[22px] font-bold leading-tight">{page === 'Home' ? c.club : page ?? title}</p>}<p className="truncate text-sm text-muted-foreground">{shortDate(c.today)}</p></div>
        {main && <div className="flex shrink-0 gap-px">
          <Button className="h-11 max-w-[44vw] px-3 land:h-[34px]! land:min-h-0 land:px-4" disabled={busy} onClick={main.run}>{busy ? <Loader2 className="animate-spin" /> : <main.icon />}<span className="truncate">{busy ? 'Simulating' : main.label}</span></Button>
          {extra.length > 0 && <DropdownMenu>
            <DropdownMenuTrigger render={<Button className="h-11 w-10 land:h-[34px]! land:min-h-0" size="icon" disabled={busy} aria-label="More ways to advance time"><ChevronDown /></Button>} />
            <DropdownMenuContent align="end" className="w-auto min-w-56">{extra.map(a => <DropdownMenuItem key={a.label} className="min-h-11" onClick={a.run}><a.icon />{a.label}</DropdownMenuItem>)}</DropdownMenuContent>
          </DropdownMenu>}</div>}
      </header>
      <SectionTabs key={at} onTitle={setTitle}>{children}</SectionTabs>
      <nav aria-label="Main" className="fixed inset-x-0 bottom-0 z-40 flex border-t border-line bg-[var(--chrome)] pb-[env(safe-area-inset-bottom)] land:left-[env(safe-area-inset-left)] land:right-auto land:top-0 land:w-[60px] land:p-1 land:gap-0 land:flex-col land:border-r-0 land:border-t-0 land:bg-[linear-gradient(var(--club),color-mix(in_oklab,var(--club),#000_22%))]">
        {wide && <Link to={`${base}/club/${c.clubId}`} aria-label={c.club} className="flex h-[38px] shrink-0 items-center justify-center"><Crest id={c.clubId} code={c.code} primary={c.primaryColor} secondary={c.secondaryColor} size={28} /></Link>}
        {tabs.map(i => { const Icon = i[2]; return <NavLink key={i[1]} to={to(i)} end={!i[0]} className={({ isActive }) => cn(tab, isActive && lit)}><Icon className="size-5 land:size-[17px]" />{wide ? SHORT[i[1]] ?? i[1] : i[1]}</NavLink> })}
        <button type="button" aria-haspopup="dialog" aria-expanded={all} onClick={() => setAll(true)} className={cn(tab, elsewhere && lit)}><Menu className="size-5 land:size-[17px]" />More</button>
      </nav>
      <Dialog open={all} onOpenChange={setAll}>
        <DialogContent className="bottom-0 left-0 top-auto max-w-none translate-x-0 translate-y-0 rounded-b-none p-0 pb-[env(safe-area-inset-bottom)] land:bottom-auto land:left-1/2 land:top-1/2 land:w-[min(760px,calc(100vw-2rem))]! land:max-w-none! land:-translate-x-1/2 land:-translate-y-1/2">
          <DialogTitle className="px-4 pt-4 text-xl">{c.club}</DialogTitle>
          <div className="grid grid-cols-3 gap-px land:grid-cols-5 border-y border-line bg-line">
            {rest.map(i => { const Icon = i[2]; return <NavLink key={i[1]} to={to(i)} onClick={() => setAll(false)} className={({ isActive }) => cn(tile, isActive && 'bg-accent font-semibold')}><Icon className="size-5 text-primary" />{i[1]}</NavLink> })}
            <NavLink to={`${base}/credits`} onClick={() => setAll(false)} className={tile}><ScrollText className="size-5 text-muted-foreground" />Data and credits</NavLink>
            <Link to="/" className={tile}><LogOut className="size-5 text-muted-foreground" />Save and exit</Link>
          </div>
        </DialogContent>
      </Dialog>
    </div>
  )
}
