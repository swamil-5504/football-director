import { useMutation } from '@tanstack/react-query'
import { useNavigate } from 'react-router'
import { toast } from 'sonner'

import { Load, Panel } from '@/components/ui-kit'
import { Button } from '@/components/ui/button'
import { post, useApi, worldChanged } from '@/lib/api'
import { longDate } from '@/lib/format'
import type { Career, JobOffer } from '@/types/api'

/** Shown instead of every other screen between losing one job and taking the next. */
export function Dismissed({ c }: { c: Career }) {
  const nav = useNavigate(), q = useApi<JobOffer[]>(`/careers/${c.id}/offers`)
  const take = useMutation({ mutationFn: (o: JobOffer) => post<void>(`/careers/${c.id}/vacancies/${o.clubId}/acceptance`), onSuccess: async (_, o) => { await worldChanged(); toast.success(`You are the new manager of ${o.club}`); void nav(`/career/${c.id}`) }, onError: (e: Error) => toast.error(e.message) })
  return <div className="mx-auto max-w-[1000px] py-6">
    <p className="text-sm text-muted-foreground">{longDate(c.dismissed!)}</p>
    <h1 className="mt-1 text-[40px] font-bold leading-tight">{c.club} have dismissed you</h1>
    <p className="mt-2 max-w-[62ch] text-lg text-muted-foreground">{c.dismissal} These clubs would like you to take over. The calendar waits for your choice.</p>
    <div className="mt-6"><Load q={q}>{offers => <Panel flush title="Job offers"><ul>{offers.map(o => <li key={o.clubId} className="grid items-center gap-x-8 gap-y-2 border-b border-line/60 px-4 py-4 last:border-0 sm:grid-cols-[minmax(0,1fr)_auto_auto_auto]" style={{ borderLeft: `4px solid ${o.primaryColor}` }}>
      <span><b className="block text-2xl font-semibold leading-tight">{o.club}</b><span className="text-sm text-muted-foreground">{o.league}, {o.country}</span></span>
      <span className="text-right text-xs text-muted-foreground">Position<b className="num block text-xl text-foreground">{o.position} of {o.clubs}</b></span>
      <span className="text-right text-xs text-muted-foreground">Reputation<b className="num block text-xl text-foreground">{Math.round(o.reputation)}</b></span>
      <Button disabled={take.isPending} onClick={() => take.mutate(o)}>Take the job</Button></li>)}</ul></Panel>}</Load></div>
  </div>
}
