import { Copy, Pencil, Plus, Share2, UserPlus } from 'lucide-react'
import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import { toast } from 'sonner'

import { useClub } from '@/components/fixture'
import { Crest } from '@/components/football'
import { Load, Panel } from '@/components/ui-kit'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { ClubPicker } from '@/features/ClubPicker'
import { doing, useAway, useFriends, usePlaces } from '@/features/friends'
import { selectClass } from '@/features/tactics/SlotEditor'
import { get, useApi } from '@/lib/api'
import { shortDate } from '@/lib/format'
import { cn } from '@/lib/utils'
import type { Career, ClubChoice, FriendsTable, Invitation } from '@/types/api'

/** Home networks first: other adapters on this computer have addresses too, which friends cannot reach. */
const likely = (a: string) => (a.includes('//192.168.') ? 0 : a.includes('//10.') ? 1 : 2)
const copy = (s: string) => { void (navigator.clipboard?.writeText(s) ?? Promise.reject(new Error())).then(() => toast.success('Link copied. Send it to your friend.'), () => toast.error('Copying is not possible here. Select the text instead.')) }

export function Friends() {
  const c = useClub(), q = useFriends(c), away = useAway(c), room = usePlaces(c), clubs = useApi<ClubChoice[]>('/clubs').data
  return <Load q={q}>{t => {
    const host = t.friends.some(f => f.you && f.host), open = t.places - t.friends.length
    return (
      <div className="flex flex-col gap-4">
        <div className="flex flex-wrap items-baseline gap-x-4"><h1 className="text-3xl font-bold">Friends</h1><p className="text-muted-foreground">{t.places < 2 ? 'You play alone at the moment. Invite a friend whenever you like; your career goes on from today.' : open ? `${t.friends.length} of ${t.places} managers are here. You can play on; a friend starts on the day the career has reached.` : 'Everyone plays at their own pace. You only wait for each other when your teams meet, when a cup draw needs a result, or at the end of the season.'}</p></div>
        <ul aria-label="Managers" className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">{t.friends.map(f => { const k = clubs?.find(x => x.id === f.clubId); return (
          <li key={f.clubId} className="flex flex-col border border-line bg-card" style={{ borderTop: `4px solid ${k?.primaryColor ?? 'var(--line)'}` }}>
            <div className="flex flex-1 flex-col items-center gap-2 px-4 py-5 text-center"><Crest id={f.clubId} code={f.code} primary={k?.primaryColor ?? '#22314c'} secondary={k?.secondaryColor ?? '#93a1b8'} size={72} /><Link to={`/career/${c.id}/club/${f.clubId}`} className="num text-2xl font-bold leading-tight hover:underline">{f.club}</Link><p>{f.manager}<span className="text-muted-foreground">{f.you && ' (you)'}{f.host && ', host'}</span></p></div>
            <div className="flex min-h-11 flex-wrap items-center justify-between gap-2 border-t border-line bg-raise px-3 py-1.5 text-sm"><span className="text-muted-foreground"><b className="num font-semibold text-foreground">{shortDate(f.today)}</b> {doing(f)}</span>
              {t.places > 1 && (f.you || host) && <Button size="sm" variant="ghost" disabled={away.isPending} onClick={() => away.mutate({ clubId: f.clubId, away: !f.away })}>{f.away ? f.you ? 'I am back' : 'Friend is back' : 'Let the assistant manage'}</Button>}</div></li>) })}
          {!host && Array.from({ length: open }, (_, i) => <li key={i} className="flex min-h-48 items-center justify-center border border-dashed border-input p-4 text-center text-muted-foreground">Waiting for a friend</li>)}
          {host && open > 0 && <Places key={t.friends.length} c={c} t={t} open={open} />}
          {host && t.places < 4 && <li className="flex min-h-48 border border-dashed border-input"><button type="button" disabled={room.isPending} onClick={() => room.mutate(t.places + 1)} className="flex flex-1 flex-col items-center justify-center gap-2 p-4 text-muted-foreground outline-none hover:bg-accent/50 focus-visible:ring-2 focus-visible:ring-ring"><Plus className="size-9" /><span className="num text-xl font-semibold text-foreground">{t.places < 2 ? 'Invite a friend' : 'Invite another friend'}</span><span className="text-sm">{t.places < 2 ? 'Choose their club and send them a link' : 'Up to four managers'}</span></button></li>}</ul>
        {host && open > 0 && <div><Button size="sm" variant="secondary" disabled={room.isPending} onClick={() => room.mutate(t.places - 1)}>{t.places === 2 ? 'Play on alone for now' : 'Remove one free place'}</Button></div>}
        {open > 0 ? host ? <p className="text-xs text-muted-foreground">Friends have to be on the same Wi-Fi as this computer. They can also open the address and type the code <b className="num text-sm tracking-wider text-foreground">{t.code}</b>; then they choose a club themselves.</p> : <Panel title="Invite"><p className="text-sm">Your host can send a link for each place that is still free.</p></Panel>
          : t.places > 1 && <p className="text-sm text-muted-foreground">When two of you meet, open the match together: the home side starts it and both can pause.</p>}
      </div>)
  }}</Load>
}

/** The free places: the host chooses a club for each friend and sends a link that belongs to it. */
function Places({ c, t, open }: { c: Career; t: FriendsTable; open: number }) {
  const q = useQuery({ queryKey: ['invitation', t.code, t.friends.length], queryFn: () => get<Invitation>(`/friends/clubs?code=${t.code}`), retry: false }), clubs = q.data?.clubs ?? []
  const store = `friends-clubs-${c.id}`, [picks, setPicks] = useState<number[]>(() => { try { return (JSON.parse(localStorage.getItem(store) ?? '[]') as number[]).filter(x => !t.friends.some(f => f.clubId === x)) } catch { return [] } })
  const [editing, setEditing] = useState<number | null>(null), [draft, setDraft] = useState<number | null>(null)
  const addresses = [...t.addresses].sort((a, b) => likely(a) - likely(b)), [address, setAddress] = useState(addresses[0] ?? '')
  const choose = (i: number, id: number) => { const n = picks.slice(0, open); n[Math.min(i, n.length)] = id; setPicks(n); try { localStorage.setItem(store, JSON.stringify(n)) } catch { /* the choice then lasts until the page closes */ } setEditing(null) }
  const link = (id: number) => `${address}/join?code=${t.code}&club=${id}`
  // A club promised to one friend is not offered for another.
  const offered = clubs.map(k => (!k.takenBy && picks.some((x, i) => x === k.id && i !== editing) ? { ...k, takenBy: 'another friend' } : k))
  return <>
    {Array.from({ length: open }, (_, i) => { const k = clubs.find(x => x.id === picks[i]); return <li key={i} className={cn('flex flex-col border bg-card', k ? 'border-line' : 'border-dashed border-input')} style={k && { borderTop: `4px solid ${k.primaryColor}` }}>
      {k ? <><div className="flex flex-1 flex-col items-center gap-2 px-4 py-5 text-center"><Crest id={k.id} code={k.code} primary={k.primaryColor} secondary={k.secondaryColor} size={72} /><p className="num text-2xl font-bold leading-tight">{k.name}</p><p className="text-sm text-warn">Waiting for your friend</p>
        {address && <p className="num w-full select-all break-all bg-background px-2 py-1 text-sm">{link(k.id)}</p>}</div>
        <div className="flex min-h-11 flex-wrap items-center gap-2 border-t border-line bg-raise px-3 py-1.5">{address && <Button size="sm" onClick={() => copy(link(k.id))}><Copy />Copy link</Button>}
          {address && 'share' in navigator && <Button size="sm" variant="secondary" onClick={() => void navigator.share({ title: 'Football Director', text: `Manage ${k.name} in my career`, url: link(k.id) }).catch(() => undefined)}><Share2 />Share</Button>}
          <Button size="sm" variant="ghost" className="ml-auto" onClick={() => { setDraft(k.id); setEditing(i) }}><Pencil />Change club</Button></div></>
        : <button type="button" disabled={!q.data} onClick={() => { setDraft(null); setEditing(i) }} className="flex min-h-48 flex-1 flex-col items-center justify-center gap-2 p-4 text-muted-foreground outline-none hover:bg-accent/50 hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring"><UserPlus className="size-9" /><span className="num text-xl font-semibold text-foreground">Choose a club for your friend</span><span className="text-sm">Then send them the link</span></button>}
    </li> })}
    {!address && <li role="note" className="col-span-full border-l-4 border-warn bg-card px-3 py-2 text-sm">Links do not work yet, because other computers cannot reach the game. Close it and start it with <code>friends.ps1</code>. The clubs you choose are kept.</li>}
    {addresses.length > 1 && <li className="col-span-full"><label className="flex flex-wrap items-center gap-2 text-sm text-muted-foreground">Address in the links<select className={cn(selectClass, 'w-64 text-foreground')} value={address} onChange={e => setAddress(e.target.value)}>{addresses.map(a => <option key={a}>{a}</option>)}</select>If a link does not open for your friend, try another address.</label></li>}
    {q.error && <li role="alert" className="col-span-full text-sm text-bad">{q.error.message}</li>}
    <Dialog open={editing !== null} onOpenChange={o => !o && setEditing(null)}><DialogContent className="max-h-[92dvh] overflow-y-auto sm:max-w-5xl"><DialogHeader><DialogTitle className="text-2xl">Choose a club for your friend</DialogTitle><DialogDescription>Your friend manages this club after opening the link.</DialogDescription></DialogHeader>
      <ClubPicker clubs={offered} id={draft} onPick={setDraft} start={clubs.find(k => k.id === (draft ?? c.clubId))?.country} />
      <div className="sticky bottom-0 flex justify-end gap-2 bg-popover py-2"><Button variant="secondary" onClick={() => setEditing(null)}>Cancel</Button><Button disabled={draft === null} onClick={() => choose(editing!, draft!)}>{draft === null ? 'Choose a club first' : `Give them ${clubs.find(k => k.id === draft)?.name}`}</Button></div></DialogContent></Dialog>
  </>
}
