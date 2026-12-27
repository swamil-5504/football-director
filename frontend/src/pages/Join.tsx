import { useMutation, useQuery } from '@tanstack/react-query'
import { ArrowLeft, Loader2 } from 'lucide-react'
import { useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router'
import { toast } from 'sonner'

import { Crest } from '@/components/football'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { ClubPicker } from '@/features/ClubPicker'
import { get, post, useMedia, useMeta, worldChanged } from '@/lib/api'
import { NextStep } from '@/features/NextStep'
import { usePhone } from '@/lib/phone'
import { ordinal } from '@/lib/format'
import type { Invitation } from '@/types/api'

/** A friend opens the host's link, which already names a club, or enters the code and chooses one. */
export function Join() {
  const [picked, setPicked] = useState(false), phone = usePhone(), [params] = useSearchParams(), nav = useNavigate(), meta = useMeta(), media = useMedia()
  const [code, setCode] = useState(params.get('code') ?? ''), [asked, setAsked] = useState(code.trim()), [own, setId] = useState<number | null>(null)
  const [manager, setManager] = useState(''), [nationality, setNationality] = useState(''), [style, setStyle] = useState('BALANCED')
  // Only a few codes a minute may be tried, so a wrong one is not asked for again.
  const q = useQuery({ queryKey: ['invitation', asked], queryFn: () => get<Invitation>(`/friends/clubs?code=${encodeURIComponent(asked)}`), enabled: asked !== '', retry: false }), invitation = q.data
  const given = invitation?.clubs.find(c => c.id === Number(params.get('club'))), chosen = given && !given.takenBy ? given : undefined, id = chosen?.id ?? own, club = chosen ?? invitation?.clubs.find(c => c.id === own)
  const join = useMutation({
    mutationFn: () => post<{ careerId: number; club: string }>('/friends/join', { code: asked, manager: manager.trim(), nationality: nationality.trim(), style, clubId: id }),
    onSuccess: async r => { await worldChanged(); toast.success(`You are the new manager of ${r.club}`); void nav(`/career/${r.careerId}/friends`) },
    // Another friend may have been quicker: show who has which club now.
    onError: async e => { toast.error(e.message); const now = await q.refetch(); if (now.data?.clubs.find(c => c.id === id)?.takenBy) setId(null) },
  })
  const back = <Link to="/" className="mb-3 inline-flex items-center gap-1.5 text-sm text-muted-foreground hover:text-foreground"><ArrowLeft className="size-4" />Start</Link>
  if (!invitation) return (
    <div className="mx-auto max-w-md px-6 py-10 max-md:px-4 max-md:pt-[calc(env(safe-area-inset-top)+1rem)]">{back}
      <h1 className="mb-1 text-4xl font-bold">Join a friend</h1><p className="mb-5 text-muted-foreground">Enter the code from your host, then choose your club.</p>
      <form className="flex flex-col gap-3 border border-line bg-card p-4" onSubmit={e => { e.preventDefault(); if (code.trim() === asked) void q.refetch(); else setAsked(code.trim()) }}>
        <label className="text-sm">Code from your host<Input className="num mt-1 text-xl uppercase tracking-[0.2em]" required maxLength={12} value={code} onChange={e => setCode(e.target.value)} autoComplete="off" /></label>
        {q.error && !q.isFetching && <p role="alert" className="text-sm text-bad">{q.error.message}</p>}
        <Button size="lg" type="submit" disabled={q.isFetching}>{q.isFetching && <Loader2 className="animate-spin" />}Choose my club</Button>
      </form>
    </div>)
  const details = <>
    <label className="text-sm">Your name<Input className="mt-1" required maxLength={60} value={manager} onChange={e => setManager(e.target.value)} autoComplete="off" /></label>
    <label className="text-sm">Nationality<Input className="mt-1" required maxLength={60} value={nationality} onChange={e => setNationality(e.target.value)} autoComplete="off" /></label>
    <label className="text-sm">Preferred football<select className="mt-1 block h-9 w-full border border-input bg-background px-2" value={style} onChange={e => setStyle(e.target.value)}>{meta.data?.styles.map(s => <option key={s.id} value={s.id}>{s.label}</option>)}</select></label>
    <Button size="lg" type="submit" disabled={!club || join.isPending}>{join.isPending && <Loader2 className="animate-spin" />}{club ? `Manage ${club.name}` : 'Choose a club first'}</Button></>
  const submit = (e: React.FormEvent) => { e.preventDefault(); join.mutate() }
  if (chosen) return (
    <div className="mx-auto max-w-lg px-6 py-10 max-md:px-4 max-md:pt-[calc(env(safe-area-inset-top)+1rem)]">
      <form className="border border-line bg-card" style={{ borderTop: `6px solid ${chosen.primaryColor}` }} onSubmit={submit}>
        {media.data?.stadiums[chosen.id] && <img src={media.data.stadiums[chosen.id]} alt={chosen.stadium ?? ''} className="h-44 w-full object-cover" />}
        <div className="flex items-center gap-4 border-b border-line p-5"><Crest id={chosen.id} code={chosen.code} primary={chosen.primaryColor} secondary={chosen.secondaryColor} size={84} /><div><p className="text-sm text-muted-foreground">{invitation.host} has chosen your club</p><h1 className="text-4xl font-bold leading-none">{chosen.name}</h1><p className="mt-1 text-sm text-muted-foreground">{chosen.league}{chosen.stadium ? `, ${chosen.stadium}` : ''}</p></div></div>
        <div className="flex flex-col gap-3 p-5">{details}</div>
      </form>
    </div>)
  return (
    <div className="mx-auto max-w-[1400px] px-6 py-6 max-md:px-4 max-md:pb-[calc(env(safe-area-inset-bottom)+6rem)] max-md:pt-[calc(env(safe-area-inset-top)+1rem)]">{back}
      <h1 className="text-4xl font-bold">Choose your club</h1><p className="mb-5 text-muted-foreground">You are joining {invitation.host}. {invitation.joined} of {invitation.places} managers are here.</p>
      {given?.takenBy && <p role="note" className="mb-4 border-l-4 border-warn bg-card px-3 py-2 text-sm">{given.takenBy} manages {given.name} already. Choose another club.</p>}
      <div className="grid gap-5 lg:grid-cols-[1fr_380px]">
        {(!phone || !picked) && <ClubPicker clubs={invitation.clubs} id={id} onPick={setId} start={invitation.clubs.find(c => c.takenBy === invitation.host)?.country} />}
        {phone && <NextStep club={club} chosen={picked} onChange={v => { setPicked(v); window.scrollTo(0, 0) }} />}
        {(!phone || picked) && <form className="flex h-fit flex-col gap-3 border border-line bg-card p-4 lg:sticky lg:top-6" style={club && { borderTop: `4px solid ${club.primaryColor}` }} onSubmit={submit}>
          {club ? <div><h2 className="text-2xl font-bold">{club.name}</h2><p className="text-sm text-muted-foreground">{club.stadium ? `${club.stadium}. ` : ''}{ordinal(club.leagueRank)} strongest reputation in the {club.league}.</p></div> : <p className="text-muted-foreground">Pick a club that nobody manages yet.</p>}
          {details}
        </form>}
      </div>
    </div>)
}
