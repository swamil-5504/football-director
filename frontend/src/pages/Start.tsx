import { useMutation } from '@tanstack/react-query'
import { LogIn, Plus, Trash2, Users } from 'lucide-react'
import { useState } from 'react'
import { Link, Navigate, useNavigate } from 'react-router'
import { toast } from 'sonner'

import { Crest } from '@/components/football'
import { Empty, Load } from '@/components/ui-kit'
import { Button, buttonVariants } from '@/components/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { ApiError, call, useApi, useMedia, worldChanged } from '@/lib/api'
import { native, server } from '@/lib/server'
import { Connect } from '@/features/Connect'
import { date } from '@/lib/format'
import type { CareerCard, ClubChoice } from '@/types/api'

/** The front door: a real ground behind the list of saves. */
export function Start() {
  const ready = !native || server() !== '', saves = useApi<CareerCard[]>(ready ? '/careers' : null), clubs = useApi<ClubChoice[]>(ready ? '/clubs' : null), media = useMedia(), nav = useNavigate()
  const [changing, setChanging] = useState(false), [gone, setGone] = useState<CareerCard | null>(null)
  const del = useMutation({ mutationFn: (id: number) => call('DELETE', `/careers/${id}`), onSuccess: () => { setGone(null); void worldChanged(); toast('Career deleted') }, onError: e => toast.error(e.message) })
  const last = saves.data?.[0]
  const ground = clubs.data?.filter(c => media.data?.stadiums[c.id]).sort((a, b) => Number(b.name === last?.club) - Number(a.name === last?.club) || b.reputation - a.reputation)[0]
  // A visitor from another computer who has not joined yet has nothing to choose here.
  if (saves.error instanceof ApiError && saves.error.status === 401) return <Navigate to="/join" replace />
  if (native && (!server() || changing)) return <Connect onDone={() => setChanging(false)} onCancel={server() ? () => setChanging(false) : undefined} />
  return (
    <div className="grid min-h-dvh lg:grid-cols-[minmax(420px,34rem)_1fr]">
      <main className="land:grid! land:grid-cols-[minmax(0,1fr)_minmax(0,1.25fr)] land:content-start land:gap-x-5! land:gap-y-3! land:px-5! land:pt-4! land:pb-4! z-10 flex flex-col gap-8 border-r border-line bg-background px-8 py-12 max-md:gap-6 max-md:border-r-0 max-md:px-5 max-md:pb-[calc(env(safe-area-inset-bottom)+1.5rem)] max-md:pt-[calc(env(safe-area-inset-top)+1.75rem)] lg:px-12">
        <div className="land:col-span-2"><h1 className="land:text-[34px]! text-[56px] font-bold max-md:text-[44px] leading-[0.95]">Football Director</h1><p className="mt-3 max-w-[44ch] text-muted-foreground land:hidden">Real clubs, real squads and a match engine that plays every pass. Your tactics decide what happens.</p></div>
        <nav aria-label="Start playing" className="grid gap-3 sm:grid-cols-2 land:order-2 land:content-start">
          <section aria-labelledby="solo" className="flex flex-col border border-line bg-card p-4"><h2 id="solo" className="text-2xl font-semibold">Career mode</h2><p className="mb-4 mt-1 text-sm text-muted-foreground">You against the computer. Pick any club and go your own way.</p>
            <Link to="/new" className={buttonVariants({ size: 'lg', className: 'mt-auto w-full' })}><Plus />New career</Link></section>
          <section aria-labelledby="friends" className="flex flex-col border border-line bg-card p-4"><h2 id="friends" className="text-2xl font-semibold">Play with friends</h2><p className="mb-4 mt-1 text-sm text-muted-foreground">Two to four managers in one football world, each with their own club, on the same Wi-Fi.</p>
            <div className="mt-auto flex flex-col gap-2"><Link to="/friends" className={buttonVariants({ size: 'lg', className: 'w-full' })}><Users />Start a shared career</Link><Link to="/join" className={buttonVariants({ size: 'lg', variant: 'secondary', className: 'w-full' })}><LogIn />Join with a code</Link></div></section>
        </nav>
        <section aria-labelledby="saves" className="land:order-1"><h2 id="saves" className="mb-2 text-xl font-semibold">Saved careers</h2>
          <div className="border-t border-line"><Load q={saves}>{list => list.length === 0 ? <Empty>No careers yet. The game saves itself after every action once you start one.</Empty> : <ul>{list.map(c => (
            <li key={c.id} className="flex items-center border-b border-line hover:bg-accent/40">
              <button type="button" onClick={() => nav(`/career/${c.id}`)} className="flex min-w-0 flex-1 items-center gap-3 py-3 pl-2 text-left">
                <Crest id={clubs.data?.find(k => k.name === c.club)?.id ?? 0} code={c.code} primary={c.primaryColor} secondary={c.secondaryColor} size={40} />
                <span className="min-w-0"><span className="num block truncate text-xl font-semibold leading-tight">{c.club}</span><span className="block truncate text-sm text-muted-foreground">{c.managerName}, {date(c.today)}</span></span>
              </button>
              {c.host !== false && <Button variant="ghost" size="icon" aria-label={`Delete ${c.name}`} onClick={() => setGone(c)}><Trash2 /></Button>}
            </li>))}</ul>}</Load></div>
        </section>
        {native && <p className="mt-auto text-sm text-muted-foreground land:order-3 land:col-span-2">Connected to {server().replace(/^https?:\/\//, '')} <button type="button" className="min-h-11 px-2 text-foreground underline underline-offset-4" onClick={() => setChanging(true)}>Change</button></p>}
      </main>
      <div className="relative hidden overflow-hidden lg:block">{ground && <><img src={media.data!.stadiums[ground.id]} alt={ground.stadium ?? ''} className="absolute inset-0 size-full object-cover" /><p className="absolute bottom-4 right-4 bg-background/85 px-3 py-1.5 text-sm">{ground.stadium}, {ground.name}</p></>}</div>
      <Dialog open={gone !== null} onOpenChange={o => !o && setGone(null)}>
        <DialogContent><DialogHeader><DialogTitle>Delete this career?</DialogTitle><DialogDescription>{gone?.managerName} at {gone?.club}, with every match and season played, will be removed. This cannot be undone.</DialogDescription></DialogHeader>
          <DialogFooter><Button variant="secondary" onClick={() => setGone(null)}>Keep it</Button><Button variant="destructive" disabled={del.isPending} onClick={() => del.mutate(gone!.id)}>Delete career</Button></DialogFooter></DialogContent>
      </Dialog>
    </div>
  )
}
