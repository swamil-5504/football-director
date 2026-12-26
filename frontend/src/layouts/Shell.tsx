import { useMutation, useQuery } from '@tanstack/react-query'
import { ArrowLeftRight, Binoculars, BarChart3, Wallet, Briefcase, Building2, CalendarDays, ChevronDown, ClipboardList, GraduationCap, Dumbbell, Handshake, Home, Loader2, LogOut, MessagesSquare, Mic, Play, ScrollText, Shield, Trophy, Users } from 'lucide-react'
import { useEffect } from 'react'
import { Link, NavLink, Outlet, useLocation, useNavigate, useParams } from 'react-router'
import { toast } from 'sonner'

import { Crest } from '@/components/football'
import { Load } from '@/components/ui-kit'
import { Button } from '@/components/ui/button'
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger } from '@/components/ui/dropdown-menu'
import { FriendsBar } from '@/features/friends'
import { Dismissed } from '@/pages/Dismissed'
import { get, post, useCareer, worldChanged } from '@/lib/api'
import { ink, longDate } from '@/lib/format'
import { cn } from '@/lib/utils'
import type { Career } from '@/types/api'

type Step = 'DAY' | 'WEEK' | 'NEXT_MATCH' | 'SEASON_END'
interface Advanced { today: string; days: number; matchesPlayed: number; userFixture: number | null; newSeason: boolean; waitingFor: string[] }
const TO_END: [Step, string] = ['SEASON_END', 'To the end of the season (assistant plays your matches)']

export function Shell() {
  const { careerId = '' } = useParams()
  const q = useCareer(careerId)
  useEffect(() => { void post(`/careers/${careerId}/open`).catch(() => {}) }, [careerId])
  return <Load q={q}>{c => <Frame c={c} />}</Load>
}

/** Every simulated day is saved, so the date can be followed while the world moves on. */
function Progress({ id, from, season }: { id: number; from: string; season: boolean }) {
  const now = useQuery({ queryKey: ['progress', id], queryFn: () => get<Career>(`/careers/${id}`), refetchInterval: 1500, gcTime: 0 }).data?.today ?? from
  const start = Date.parse(from), y = Number(from.slice(0, 4)) + (from.slice(5) >= '07-01' ? 1 : 0), done = Math.min(1, (Date.parse(now) - start) / Math.max(1, Date.parse(`${y}-07-01`) - start))
  return <div role="status" className="border-b border-line bg-raise px-4 py-2 text-sm"><span className="text-muted-foreground">Every match in the world is being simulated.</span> {now !== from && <b className="font-semibold">{longDate(now)}</b>}{season && <span className="mt-1.5 block h-1 bg-input/50"><span className="block h-full bg-primary transition-[width] duration-1000" style={{ width: `${100 * done}%` }} /></span>}</div>
}

function Frame({ c }: { c: Career }) {
  const base = `/career/${c.id}`, nav = useNavigate(), loc = useLocation()
  const go = useMutation({
    mutationFn: (step: Step) => post<Advanced>(`/careers/${c.id}/advance`, { step }),
    onSuccess: async r => {
      if (!r.waitingFor.length) void nav(base)
      await worldChanged()
      if (r.newSeason) toast.success('A new season has begun', { description: 'Final tables are in the archive under Competitions.' })
      else if (r.userFixture) toast('Matchday', { description: 'Your team is ready. Check the line-up and play.' })
      else if (r.waitingFor.length) toast('You are ready', { description: `Waiting for ${r.waitingFor.join(', ')}.` })
      else toast(`${r.days} ${r.days === 1 ? 'day' : 'days'} passed`, { description: `${r.matchesPlayed} matches were played.` })
    },
    onError: e => toast.error(e.message),
  })
  const items = [
    ['', 'Home', Home], ['squad', 'Squad', Users], ['tactics', 'Tactics', Shield], ['training', 'Training', Dumbbell], ['dressing-room', 'Dressing room', MessagesSquare], ['scouting', 'Scouting', Binoculars], ['transfers', 'Transfers', ArrowLeftRight], ['matches', 'Matches', CalendarDays],
    ['competitions', 'Competitions', Trophy], ['data', 'Data Hub', BarChart3], ['academy', 'Academy', GraduationCap], ['staff', 'Staff', ClipboardList], ['finances', 'Finances', Wallet], [`club/${c.clubId}`, 'Club', Building2], ['press', 'Press and fans', Mic], ['manager', 'Career', Briefcase], ...(c.places > 1 ? [['friends', 'Friends', Handshake] as const] : []),
  ] as const
  const together = c.places > 1, live = c.liveFixture !== null, onLive = loc.pathname.endsWith('/live')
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
              : c.dueFixture ? <><Button disabled={go.isPending} onClick={() => void nav(`${base}/preview/${c.dueFixture!.id}`)}><Play />Play {c.dueFixture.homeId === c.clubId ? c.dueFixture.away : c.dueFixture.home}</Button><Advance disabled={go.isPending} run={s => go.mutate(s)} steps={together ? [] : [TO_END]} /></>
              : <><Button disabled={go.isPending} onClick={() => go.mutate('NEXT_MATCH')}>{go.isPending ? <Loader2 className="animate-spin" /> : <Play />}{go.isPending ? 'Simulating the world' : 'Continue to next match'}</Button><Advance disabled={go.isPending} run={s => go.mutate(s)} steps={[['DAY', 'One day'], ['WEEK', 'One week'], ...(together ? [] : [TO_END])]} /></>}
          </div>
        </header>
        <FriendsBar c={c} />
        {go.isPending && <Progress id={c.id} from={c.today} season={go.variables === 'SEASON_END'} />}
        <main className="min-w-0 flex-1 p-3 lg:p-4">{c.dismissed ? <Dismissed c={c} /> : <Outlet context={c} />}</main>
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
