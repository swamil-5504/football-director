import { ChevronDown, Loader2, LogOut, Menu, ScrollText, type LucideIcon } from 'lucide-react'
import { useState, type ReactNode } from 'react'
import { Link, NavLink, useLocation } from 'react-router'

import { Crest } from '@/components/football'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogTitle } from '@/components/ui/dialog'
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger } from '@/components/ui/dropdown-menu'
import { shortDate } from '@/lib/format'
import { cn } from '@/lib/utils'
import type { Career } from '@/types/api'

export type Item = readonly [to: string, label: string, icon: LucideIcon]
export interface Action { label: string; icon: LucideIcon; run: () => void }

/** The four places a manager goes all the time; the rest is one tap further away. */
const TABS = ['Home', 'Squad', 'Tactics', 'Matches']

const tab = 'relative flex min-h-[54px] flex-1 flex-col items-center justify-center gap-1 text-[11px] text-muted-foreground outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-ring'
const lit = 'font-semibold text-foreground before:absolute before:inset-x-3 before:top-0 before:h-[3px] before:bg-primary'

/** The phone's own frame: the next step at the top, the way around at the bottom, within reach of a thumb. */
export function PhoneFrame({ c, base, items, main, extra, busy, children }: { c: Career; base: string; items: readonly Item[]; main: Action | null; extra: Action[]; busy: boolean; children: ReactNode }) {
  const [all, setAll] = useState(false), at = useLocation().pathname, to = (i: Item) => (i[0] ? `${base}/${i[0]}` : base)
  const tabs = TABS.map(t => items.find(i => i[1] === t)!), rest = items.filter(i => !TABS.includes(i[1])), elsewhere = !tabs.some(i => (i[0] ? at.startsWith(to(i)) : at === base))
  const tile = 'flex min-h-[74px] flex-col items-center justify-center gap-2 bg-card px-1 text-center text-[13px] leading-tight outline-none active:bg-accent focus-visible:ring-2 focus-visible:ring-ring'
  return (
    <div className="flex min-h-dvh flex-col">
      <header className="sticky top-0 z-30 flex items-center gap-2.5 border-b border-line bg-[var(--chrome)] pb-1.5 pl-[max(0.75rem,env(safe-area-inset-left))] pr-[max(0.75rem,env(safe-area-inset-right))] pt-[calc(env(safe-area-inset-top)+0.375rem)]" style={{ boxShadow: `inset 0 -2px 0 ${c.primaryColor}` }}>
        <Link to={`${base}/club/${c.clubId}`} aria-label={c.club} className="shrink-0"><Crest id={c.clubId} code={c.code} primary={c.primaryColor} secondary={c.secondaryColor} size={34} /></Link>
        <div className="min-w-0 flex-1"><p className="num truncate text-[17px] font-semibold leading-tight">{shortDate(c.today)}</p><p className="truncate text-xs text-muted-foreground">Season {c.seasonLabel}</p></div>
        {main && <div className="flex shrink-0 gap-px">
          <Button className="h-11 max-w-[44vw] px-3" disabled={busy} onClick={main.run}>{busy ? <Loader2 className="animate-spin" /> : <main.icon />}<span className="truncate">{busy ? 'Simulating' : main.label}</span></Button>
          {extra.length > 0 && <DropdownMenu>
            <DropdownMenuTrigger render={<Button className="h-11 w-10" size="icon" disabled={busy} aria-label="More ways to advance time"><ChevronDown /></Button>} />
            <DropdownMenuContent align="end" className="w-auto min-w-56">{extra.map(a => <DropdownMenuItem key={a.label} className="min-h-11" onClick={a.run}><a.icon />{a.label}</DropdownMenuItem>)}</DropdownMenuContent>
          </DropdownMenu>}</div>}
      </header>
      {children}
      <nav aria-label="Main" className="fixed inset-x-0 bottom-0 z-30 flex border-t border-line bg-[var(--chrome)] pb-[env(safe-area-inset-bottom)]">
        {tabs.map(i => { const Icon = i[2]; return <NavLink key={i[1]} to={to(i)} end={!i[0]} className={({ isActive }) => cn(tab, isActive && lit)}><Icon className="size-5" />{i[1]}</NavLink> })}
        <button type="button" aria-haspopup="dialog" aria-expanded={all} onClick={() => setAll(true)} className={cn(tab, elsewhere && lit)}><Menu className="size-5" />More</button>
      </nav>
      <Dialog open={all} onOpenChange={setAll}>
        <DialogContent className="bottom-0 left-0 top-auto max-w-none translate-x-0 translate-y-0 rounded-b-none p-0 pb-[env(safe-area-inset-bottom)]">
          <DialogTitle className="px-4 pt-4 text-xl">{c.club}</DialogTitle>
          <div className="grid grid-cols-3 gap-px border-y border-line bg-line">
            {rest.map(i => { const Icon = i[2]; return <NavLink key={i[1]} to={to(i)} onClick={() => setAll(false)} className={({ isActive }) => cn(tile, isActive && 'bg-accent font-semibold')}><Icon className="size-5 text-primary" />{i[1]}</NavLink> })}
            <NavLink to={`${base}/credits`} onClick={() => setAll(false)} className={tile}><ScrollText className="size-5 text-muted-foreground" />Data and credits</NavLink>
            <Link to="/" className={tile}><LogOut className="size-5 text-muted-foreground" />Save and exit</Link>
          </div>
        </DialogContent>
      </Dialog>
    </div>
  )
}
