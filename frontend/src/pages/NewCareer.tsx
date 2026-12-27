import { useMutation } from '@tanstack/react-query'
import { ArrowLeft, Loader2 } from 'lucide-react'
import { useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { toast } from 'sonner'

import { Load, Segmented } from '@/components/ui-kit'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { ClubPicker } from '@/features/ClubPicker'
import { post, useApi, useMedia, useMeta } from '@/lib/api'
import { ordinal } from '@/lib/format'
import { NextStep } from '@/features/NextStep'
import { usePhone } from '@/lib/phone'
import { cn } from '@/lib/utils'
import type { Career, ClubChoice } from '@/types/api'

const ABOUT: Record<string, string> = {
  POSSESSION: 'Short passing and patience. The ball does the running.', GEGENPRESS: 'Win it back high and at once. Demanding on the legs.', COUNTER: 'Defend compactly, then break into space.',
  DIRECT: 'Get it forward early and fight for the second ball.', BALANCED: 'No extremes. Adapts to each opponent.', WING_PLAY: 'Width, overlaps and crosses.',
}

export function NewCareer({ friends = false }: { friends?: boolean }) {
  const clubs = useApi<ClubChoice[]>('/clubs'), meta = useMeta(), media = useMedia(), nav = useNavigate()
  const [id, setId] = useState<number | null>(null), [chosen, setChosen] = useState(false), phone = usePhone(), form = !phone || chosen
  const [places, setPlaces] = useState(friends ? 2 : 1), [same, setSame] = useState(false)
  const [manager, setManager] = useState(''), [nationality, setNationality] = useState(''), [style, setStyle] = useState('BALANCED')
  const club = clubs.data?.find(c => c.id === id)
  const create = useMutation({ mutationFn: () => post<Career>('/careers', { name: friends ? `${manager.trim()} and friends` : `${manager.trim()} at ${club!.name}`, manager: manager.trim(), nationality: nationality.trim(), style, clubId: id, places, league: friends && same ? club!.leagueId : null }), onSuccess: c => nav(friends ? `/career/${c.id}/friends` : `/career/${c.id}`), onError: e => toast.error(e.message) })
  return (
    <div className={cn('mx-auto max-w-[1400px] px-6 py-6 land:px-4 land:pt-3 max-md:px-4 max-md:pb-[calc(env(safe-area-inset-bottom)+6rem)] max-md:pt-[calc(env(safe-area-inset-top)+1rem)]', phone && chosen ? 'land:pb-0' : 'land:pb-20')}>
      <Link to="/" className="mb-3 inline-flex items-center gap-1.5 text-sm text-muted-foreground hover:text-foreground"><ArrowLeft className="size-4" />Saved careers</Link>
      <h1 className={cn('mb-5 text-4xl font-bold land:mb-2 land:text-2xl', phone && chosen && 'land:sr-only')}>{friends ? 'Play with friends' : 'Choose your club'}</h1>
      {friends && (!phone || !chosen) && <div className="mb-5 flex flex-wrap items-end gap-x-8 gap-y-3 border border-line bg-card p-4">
        <div><p className="mb-1 text-sm">Managers, you included</p><Segmented label="Number of managers" value={places} options={[2, 3, 4].map(n => ({ value: n, label: String(n) }))} onChange={setPlaces} /></div>
        <div><p className="mb-1 text-sm">Your friends' clubs</p><Segmented label="Where friends play" value={same ? 'same' : 'any'} options={[{ value: 'any', label: 'From any league' }, { value: 'same', label: 'Only from my league' }]} onChange={v => setSame(v === 'same')} /></div>
        <p className="basis-full text-sm text-muted-foreground">Start with your own club. On the next screen you choose a club for each friend and get a link to send.</p>
      </div>}
      <div className="grid gap-5 lg:grid-cols-[1fr_380px] land:grid-cols-1 land:gap-2">
        {(!phone || !chosen) && <Load q={clubs}>{all => <ClubPicker clubs={all} id={id} onPick={setId} />}</Load>}
        {phone && <NextStep club={club} chosen={chosen} onChange={v => { setChosen(v); window.scrollTo(0, 0) }} />}
        {form && <form className="flex h-fit flex-col gap-4 border border-line bg-card lg:sticky lg:top-6" onSubmit={e => { e.preventDefault(); create.mutate() }}>
          {club ? <div style={{ borderTop: `4px solid ${club.primaryColor}` }}>
            {media.data?.stadiums[club.id] && <img src={media.data.stadiums[club.id]} alt={club.stadium ?? ''} className="h-40 w-full object-cover land:hidden" />}
            <div className="px-4 pt-3 land:pt-1.5"><h2 className="text-2xl font-bold land:text-xl">{club.name}</h2>
              <dl className="land:hidden mt-2 grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 text-sm [&_dt]:text-muted-foreground"><dt>Ground</dt><dd>{club.stadium ?? 'Unknown'}{club.capacity ? `, ${club.capacity.toLocaleString('en-GB')} seats` : ''}</dd>{club.founded && <><dt>Founded</dt><dd>{club.founded}</dd></>}<dt>Standing</dt><dd>{ordinal(club.leagueRank)} strongest reputation in the {club.league}</dd></dl></div>
          </div> : <p className="px-4 pt-4 text-muted-foreground">Pick a club to see its details.</p>}
          <div className="flex flex-col gap-3 border-t border-line p-4 land:grid land:grid-cols-2 land:gap-2.5 land:border-t-0 land:px-4 land:pb-0 land:pt-1.5">
            <label className="text-sm">Your name<Input className="mt-1" required maxLength={60} value={manager} onChange={e => setManager(e.target.value)} autoComplete="off" /></label>
            <label className="text-sm">Nationality<Input className="mt-1" required maxLength={60} value={nationality} onChange={e => setNationality(e.target.value)} autoComplete="off" /></label>
            <fieldset className="land:col-span-2"><legend className="mb-1 text-sm">Preferred football</legend><div className="flex flex-col land:grid land:grid-cols-3">{meta.data?.styles.map(s => (
              <label key={s.id} className={cn('flex cursor-pointer gap-2.5 border-l-[3px] border-transparent px-2.5 py-1.5 hover:bg-accent/50', s.id === style && 'border-primary bg-accent')}><input type="radio" name="style" value={s.id} checked={s.id === style} onChange={() => setStyle(s.id)} className="mt-1 accent-[var(--primary)]" /><span><span className="block text-sm font-semibold">{s.label}</span><span className="block text-xs text-muted-foreground land:hidden">{ABOUT[s.id]}</span></span></label>))}</div></fieldset>
            <div className="grid land:sticky land:bottom-0 land:z-10 land:col-span-2 land:-mx-4 land:border-t land:border-line land:bg-card land:px-4 land:py-2"><Button size="lg" type="submit" disabled={!club || create.isPending}>{create.isPending && <Loader2 className="animate-spin" />}{create.isPending ? 'Setting up the football world' : club ? `Manage ${club.name}` : 'Choose a club first'}</Button></div>
          </div>
        </form>}
      </div>
    </div>
  )
}
