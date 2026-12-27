import { useMutation, useQuery } from '@tanstack/react-query'
import { ArrowLeftRight, Award, Binoculars, BarChart3, Wallet, Briefcase, Building2, CalendarDays, CalendarPlus, ChevronDown, ClipboardList, GraduationCap, Dumbbell, FastForward, Handshake, Home, Loader2, LogOut, MessagesSquare, Mic, Play, ScrollText, Shield, Trophy, Users } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { Link, NavLink, Outlet, useLocation, useNavigate, useParams } from 'react-router'
import { toast } from 'sonner'

import { Crest } from '@/components/football'
import { Load } from '@/components/ui-kit'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger } from '@/components/ui/dropdown-menu'
import { FriendsBar, lateFor, useTable } from '@/features/friends'
import { PhoneFrame, type Action } from '@/layouts/PhoneFrame'
import { usePhone } from '@/lib/phone'
import { Dismissed } from '@/pages/Dismissed'
import { get, post, useCareer, worldChanged } from '@/lib/api'
import { ink, longDate } from '@/lib/format'
import { cn } from '@/lib/utils'
import type { Career } from '@/types/api'

type Step = 'DAY' | 'WEEK' | 'NEXT_MATCH' | 'SEASON_END' | 'NEW_SEASON'
interface Advanced { today: string; days: number; matchesPlayed: number; userFixture: number | null; newSeason: boolean; seasonOver: boolean; more: boolean; waitingFor: string[]; why: 'MATCH' | 'CUP' | 'SEASON' | null }

export function Shell() {
  const { careerId = '' } = useParams()
  const q = useCareer(careerId)
  useEffect(() => { void post(`/careers/${careerId}/open`).catch(() => {}) }, [careerId])
  return <Load q={q}>{c => <Frame c={c} />}</Load>
}

/** Every simulated day is saved, so the date can be followed while the world moves on. */
function Progress({ id, from, season, stop, stopping }: { id: number; from: string; season: boolean; stop: () => void; stopping: boolean }) {
  const now = useQuery({ queryKey: ['progress', id], queryFn: () => get<Career>(`/careers/${id}`), refetchInterval: 1500, gcTime: 0 }).data?.today ?? from
  const start = Date.parse(from), y = Number(from.slice(0, 4)) + (from.slice(5) >= '07-01' ? 1 : 0), done = Math.min(1, (Date.parse(now) - start) / Math.max(1, Date.parse(`${y}-07-01`) - start))
  return <div role="status" className="border-b border-line bg-raise px-4 py-2 text-sm"><span className="text-muted-foreground">Every match in the world is being simulated.</span> {now !== from && <b className="font-semibold">{longDate(now)}</b>}{season && <Button size="sm" variant="secondary" className="ml-3" disabled={stopping} onClick={stop}>{stopping ? 'Stopping' : 'Stop here'}</Button>}{season && <span className="mt-1.5 block h-1 bg-input/50"><span className="block h-full bg-primary transition-[width] duration-1000" style={{ width: `${100 * done}%` }} /></span>}</div>
}

function Frame({ c }: { c: Career }) {
  const base = `/career/${c.id}`, nav = useNavigate(), loc = useLocation(), stop = useRef(false), [asking, setAsking] = useState(false), [stopping, setStopping] = useState(false), phone = usePhone()
  const go = useMutation({
    // A whole season comes back in parts, so it can be stopped between two days.
    mutationFn: async (step: Step) => {
      stop.current = false
      let r = await post<Advanced>(`/careers/${c.id}/advance`, { step }), days = r.days, matches = r.matchesPlayed
      while (r.more && !stop.current) { r = await post<Advanced>(`/careers/${c.id}/advance`, { step }); days += r.days; matches += r.matchesPlayed }
      return { ...r, days, matchesPlayed: matches }
    },
    onSuccess: async r => {
      if (!r.waitingFor.length) void nav(r.seasonOver ? `${base}/season` : base)
      await worldChanged()
      if (r.newSeason) toast.success('A new season has begun', { description: 'Final tables are in the archive under Competitions.' })
      else if (r.seasonOver) toast.success('The season is over', { description: `${r.matchesPlayed} matches were played.` })
      else if (r.userFixture) toast('Matchday', { description: 'Your team is ready. Check the line-up and play.' })
      else if (r.waitingFor.length) toast(`Waiting for ${r.waitingFor.join(' and ')}`, { description: r.why === 'MATCH' ? 'Your teams meet today. Play the match together, or let your friend simulate up to it as well.' : r.why === 'CUP' ? 'The next cup draw needs the result of their match.' : 'They still have matches to play before the season can end.' })
      else toast(`${r.days} ${r.days === 1 ? 'day' : 'days'} passed`, { description: `${r.matchesPlayed} matches were played.` })
    },
    onError: e => toast.error(e.message), onSettled: () => setStopping(false),
  })
  // In a shared career the season can end on somebody else's screen.
  const wasOver = useRef(c.seasonOver)
  useEffect(() => { if (c.seasonOver && !wasOver.current) void nav(`${base}/season`); wasOver.current = c.seasonOver }, [c.seasonOver, base, nav])
  const items = [
    ['', 'Home', Home], ['squad', 'Squad', Users], ['tactics', 'Tactics', Shield], ['training', 'Training', Dumbbell], ['dressing-room', 'Dressing room', MessagesSquare], ['scouting', 'Scouting', Binoculars], ['transfers', 'Transfers', ArrowLeftRight], ['matches', 'Matches', CalendarDays],
    ['competitions', 'Competitions', Trophy], ['data', 'Data Hub', BarChart3], ['academy', 'Academy', GraduationCap], ['staff', 'Staff', ClipboardList], ['finances', 'Finances', Wallet], [`club/${c.clubId}`, 'Club', Building2], ['press', 'Press and fans', Mic], ['manager', 'Career', Briefcase], ['trophies', 'Trophy cabinet', Award], ['friends', 'Friends', Handshake],
  ] as const
  const together = c.places > 1, late = lateFor(c, useTable(c).data), live = c.liveFixture !== null, onLive = loc.pathname.endsWith('/live')
  const simulate = <Button variant="secondary" className="mr-2" disabled={go.isPending} onClick={() => setAsking(true)}><FastForward />Simulate season</Button>
  const day = <Button variant="secondary" className="mr-2" disabled={go.isPending} onClick={() => go.mutate('DAY')}><CalendarPlus />One day</Button>
  const play = c.dueFixture && `${late ? 'Prepare for' : 'Play'} ${c.dueFixture.homeId === c.clubId ? c.dueFixture.away : c.dueFixture.home}`
  const inside = <>
        <FriendsBar c={c} />
        {go.isPending && <Progress id={c.id} from={c.today} season={go.variables === 'SEASON_END'} stopping={stopping} stop={() => { stop.current = true; setStopping(true) }} />}
        <main className="min-w-0 flex-1 p-3 max-md:pb-[calc(env(safe-area-inset-bottom)+5.5rem)] lg:p-4 land:px-2.5! land:pt-1! land:pb-[calc(env(safe-area-inset-bottom)+0.75rem)]!">{c.dismissed ? <Dismissed c={c} /> : <Outlet context={c} />}</main>
        <Dialog open={asking} onOpenChange={setAsking}><DialogContent>
          <DialogHeader><DialogTitle className="text-2xl">Simulate the season?</DialogTitle><DialogDescription>Your assistant picks the team and plays all your remaining matches. You see the final table at the end, and the next season waits until you start it.{together && ' It stops when you meet a friend, unless they simulate the season too.'} This takes several minutes. You can stop on the way.</DialogDescription></DialogHeader>
          <DialogFooter><Button variant="secondary" onClick={() => setAsking(false)}>Cancel</Button><Button onClick={() => { setAsking(false); go.mutate('SEASON_END') }}><FastForward />Simulate season</Button></DialogFooter>
        </DialogContent></Dialog>
  </>
  if (phone) {
    const to = (label: string, icon: Action['icon'], path: string): Action => ({ label, icon, run: () => void nav(`${base}/${path}`) }), move = (label: string, icon: Action['icon'], step: Step): Action => ({ label, icon, run: () => go.mutate(step) })
    const main = c.dismissed || live && onLive || c.dueFixture && loc.pathname.endsWith(`/preview/${c.dueFixture.id}`) ? null : live ? to('Return to match', Play, 'live') : c.seasonOver ? move('Next season', Play, 'NEW_SEASON') : c.dueFixture ? to(play!, Play, `preview/${c.dueFixture.id}`) : move('Continue', Play, 'NEXT_MATCH')
    const extra = c.dismissed || live ? [] : [...(c.seasonOver ? [to('Season review', Trophy, 'season')] : []), ...(c.dueFixture ? [] : [move('One day', CalendarPlus, 'DAY'), move('One week', CalendarDays, 'WEEK')]), ...(c.seasonOver ? [] : [{ label: 'Simulate season', icon: FastForward, run: () => setAsking(true) }])]
    return <div style={{ '--club': c.primaryColor, '--club-ink': ink(c.primaryColor) } as React.CSSProperties}><PhoneFrame c={c} base={base} items={items} main={main} extra={extra} busy={go.isPending}>{inside}</PhoneFrame></div>
  }
  return (
    <div className="grid min-h-dvh grid-cols-[60px_minmax(0,1fr)] lg:grid-cols-[196px_minmax(0,1fr)]" style={{ '--club': c.primaryColor, '--club-ink': ink(c.primaryColor) } as React.CSSProperties}>
      <aside className="sticky top-0 flex h-dvh flex-col border-r border-line bg-[var(--chrome)]">
        <Link to={base} className="flex items-center gap-2.5 border-b border-line px-3 py-3" style={{ boxShadow: `inset 0 -3px 0 ${c.primaryColor}` }}>
          <Crest id={c.clubId} code={c.code} primary={c.primaryColor} secondary={c.secondaryColor} size={34} />
          <span className="hidden min-w-0 lg:block"><span className="num block truncate text-[18px] font-bold leading-tight">{c.club}</span><span className="block truncate text-xs text-muted-foreground">{c.managerName}</span></span>
        </Link>
        <nav aria-label="Main" className="flex-1 overflow-y-auto py-2">
          {items.map(([to, label, Icon]) => <NavLink key={label} to={to ? `${base}/${to}` : base} end={!to} title={label} className={({ isActive }) => cn('flex h-10 items-center gap-3 border-l-[3px] border-transparent px-4 text-sm text-muted-foreground hover:bg-accent/50 hover:text-foreground', isActive && 'border-primary bg-accent/70 font-semibold text-foreground')}><Icon className="size-[18px] shrink-0" /><span className="hidden lg:inline">{label}</span></NavLink>)}
        </nav>
        <NavLink to={`${base}/credits`} title="Data and credits" className="flex h-9 items-center gap-3 px-4 text-xs text-muted-foreground hover:text-foreground"><ScrollText className="size-4 shrink-0" /><span className="hidden lg:inline">Data and credits</span></NavLink>
        <Link to="/" title="Save and exit" className="mb-2 flex h-9 items-center gap-3 px-4 text-xs text-muted-foreground hover:text-foreground"><LogOut className="size-4 shrink-0" /><span className="hidden lg:inline">Save and exit</span></Link>
      </aside>
      <div className="flex min-w-0 flex-col">
        <header className="sticky top-0 z-30 flex min-h-[54px] flex-wrap items-center justify-between gap-2 border-b border-line bg-[var(--chrome)] px-4 py-1.5">
          <div><p className="num text-[19px] font-semibold leading-tight">{longDate(c.today)}</p><p className="text-xs text-muted-foreground">Season {c.seasonLabel}</p></div>
          <div className="flex items-center gap-px">
            {c.dismissed ? null : live ? !onLive && <Button onClick={() => void nav(`${base}/live`)}><Play />Return to match</Button>
              : c.seasonOver ? <><Button variant="secondary" className="mr-2" onClick={() => void nav(`${base}/season`)}><Trophy />Season review</Button>{day}<Button disabled={go.isPending} onClick={() => go.mutate('NEW_SEASON')}>{go.isPending ? <Loader2 className="animate-spin" /> : <Play />}Start next season</Button><Advance disabled={go.isPending} run={s => go.mutate(s)} steps={[['WEEK', 'One week']]} /></>
              : c.dueFixture ? <>{simulate}<Button disabled={go.isPending} onClick={() => void nav(`${base}/preview/${c.dueFixture!.id}`)}><Play />{play}</Button></>
              : <>{simulate}{day}<Button disabled={go.isPending} onClick={() => go.mutate('NEXT_MATCH')}>{go.isPending ? <Loader2 className="animate-spin" /> : <Play />}{go.isPending ? 'Simulating the world' : 'Continue to next match'}</Button><Advance disabled={go.isPending} run={s => go.mutate(s)} steps={[['WEEK', 'One week']]} /></>}
          </div>
        </header>
        {inside}
      </div>
    </div>
  )
}

function Advance({ steps, run, disabled }: { steps: [Step, string][]; run: (s: Step) => void; disabled: boolean }) {
  if (!steps.length) return null
  return (
    <DropdownMenu>
      <DropdownMenuTrigger render={<Button size="icon" disabled={disabled} aria-label="More ways to advance time"><ChevronDown /></Button>} />
      <DropdownMenuContent align="end" className="w-auto min-w-52">{steps.map(([s, l]) => <DropdownMenuItem key={s} onClick={() => run(s)}>{l}</DropdownMenuItem>)}</DropdownMenuContent>
    </DropdownMenu>
  )
}
