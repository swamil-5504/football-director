import { useMutation } from '@tanstack/react-query'
import { ArrowLeft, Loader2 } from 'lucide-react'
import { useMemo, useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { toast } from 'sonner'

import { Crest } from '@/components/football'
import { Load, Segmented } from '@/components/ui-kit'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { post, useApi, useMedia, useMeta } from '@/lib/api'
import { ordinal } from '@/lib/format'
import { cn } from '@/lib/utils'
import type { Career, ClubChoice } from '@/types/api'

const ABOUT: Record<string, string> = {
  POSSESSION: 'Short passing and patience. The ball does the running.', GEGENPRESS: 'Win it back high and at once. Demanding on the legs.', COUNTER: 'Defend compactly, then break into space.',
  DIRECT: 'Get it forward early and fight for the second ball.', BALANCED: 'No extremes. Adapts to each opponent.', WING_PLAY: 'Width, overlaps and crosses.',
}

export function NewCareer({ friends = false }: { friends?: boolean }) {
  const clubs = useApi<ClubChoice[]>('/clubs'), meta = useMeta(), media = useMedia(), nav = useNavigate()
  const [places, setPlaces] = useState(friends ? 2 : 1), [same, setSame] = useState(true)
  const [country, setCountry] = useState('England'), [league, setLeague] = useState(''), [id, setId] = useState<number | null>(null)
  const [manager, setManager] = useState(''), [nationality, setNationality] = useState(''), [style, setStyle] = useState('BALANCED')
  const countries = useMemo(() => [...new Set(clubs.data?.map(c => c.country))], [clubs.data])
  const leagues = useMemo(() => [...new Set(clubs.data?.filter(c => c.country === country).sort((a, b) => a.tier - b.tier).map(c => c.league))], [clubs.data, country])
  const shown = league || leagues[0], club = clubs.data?.find(c => c.id === id)
  const create = useMutation({ mutationFn: () => post<Career>('/careers', { name: friends ? `${manager.trim()} and friends` : `${manager.trim()} at ${club!.name}`, manager: manager.trim(), nationality: nationality.trim(), style, clubId: id, places, league: friends && same ? club!.leagueId : null }), onSuccess: c => nav(friends ? `/career/${c.id}/friends` : `/career/${c.id}`), onError: e => toast.error(e.message) })
  return (
    <div className="mx-auto max-w-[1400px] px-6 py-6">
      <Link to="/" className="mb-3 inline-flex items-center gap-1.5 text-sm text-muted-foreground hover:text-foreground"><ArrowLeft className="size-4" />Saved careers</Link>
      <h1 className="mb-5 text-4xl font-bold">{friends ? 'Play with friends' : 'Choose your club'}</h1>
      {friends && <div className="mb-5 flex flex-wrap items-end gap-x-8 gap-y-3 border border-line bg-card p-4">
        <div><p className="mb-1 text-sm">Managers, you included</p><Segmented label="Number of managers" value={places} options={[2, 3, 4].map(n => ({ value: n, label: String(n) }))} onChange={setPlaces} /></div>
        <div><p className="mb-1 text-sm">Your friends' clubs</p><Segmented label="Where friends play" value={same ? 'same' : 'any'} options={[{ value: 'same', label: 'In my league' }, { value: 'any', label: 'In any league' }]} onChange={v => setSame(v === 'same')} /></div>
        <Button type="button" variant="secondary" disabled={!clubs.data} onClick={() => { const l = clubs.data!.filter(c => c.league === shown); setId(l[Math.floor(Math.random() * l.length)].id) }}>Draw my club at random</Button>
        <p className="basis-full text-sm text-muted-foreground">Friends are given a random club when they join.</p>
      </div>}
      <div className="grid gap-5 lg:grid-cols-[1fr_380px]">
        <Load q={clubs}>{all => (
          <div>
            <div className="flex flex-wrap gap-3"><Segmented label="Country" value={country} options={countries.map(l => ({ value: l, label: l }))} onChange={v => { setCountry(v); setLeague(''); setId(null) }} />
            <Segmented label="League" value={shown} options={leagues.map(l => ({ value: l, label: l }))} onChange={v => { setLeague(v); setId(null) }} /></div>
            <ul className="mt-3 grid grid-cols-2 gap-px border border-line bg-line sm:grid-cols-3 xl:grid-cols-4">
              {all.filter(c => c.league === shown).sort((a, b) => a.name.localeCompare(b.name)).map(c => (
                <li key={c.id} className="contents"><button type="button" aria-pressed={c.id === id} onClick={() => setId(c.id)} className={cn('relative flex items-center gap-3 bg-card px-3 py-3.5 text-left outline-none hover:bg-accent focus-visible:ring-2 focus-visible:ring-ring', c.id === id && 'bg-accent shadow-[inset_0_0_0_2px_var(--primary)]')}>
                  <Crest id={c.id} code={c.code} primary={c.primaryColor} secondary={c.secondaryColor} size={42} /><span className="min-w-0"><span className="num block text-[18px] font-semibold leading-tight">{c.name}</span><span className="text-xs text-muted-foreground">{c.players} players</span></span></button></li>))}
            </ul>
          </div>)}</Load>
        <form className="flex h-fit flex-col gap-4 border border-line bg-card lg:sticky lg:top-6" onSubmit={e => { e.preventDefault(); create.mutate() }}>
          {club ? <div style={{ borderTop: `4px solid ${club.primaryColor}` }}>
            {media.data?.stadiums[club.id] && <img src={media.data.stadiums[club.id]} alt={club.stadium ?? ''} className="h-40 w-full object-cover" />}
            <div className="px-4 pt-3"><h2 className="text-2xl font-bold">{club.name}</h2>
              <dl className="mt-2 grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 text-sm [&_dt]:text-muted-foreground"><dt>Ground</dt><dd>{club.stadium ?? 'Unknown'}{club.capacity ? `, ${club.capacity.toLocaleString('en-GB')} seats` : ''}</dd>{club.founded && <><dt>Founded</dt><dd>{club.founded}</dd></>}<dt>Standing</dt><dd>{ordinal(club.leagueRank)} strongest reputation in the {club.league}</dd></dl></div>
          </div> : <p className="px-4 pt-4 text-muted-foreground">Pick a club to see its details.</p>}
          <div className="flex flex-col gap-3 border-t border-line p-4">
            <label className="text-sm">Your name<Input className="mt-1" required maxLength={60} value={manager} onChange={e => setManager(e.target.value)} autoComplete="off" /></label>
            <label className="text-sm">Nationality<Input className="mt-1" required maxLength={60} value={nationality} onChange={e => setNationality(e.target.value)} autoComplete="off" /></label>
            <fieldset><legend className="mb-1 text-sm">Preferred football</legend><div className="flex flex-col">{meta.data?.styles.map(s => (
              <label key={s.id} className={cn('flex cursor-pointer gap-2.5 border-l-[3px] border-transparent px-2.5 py-1.5 hover:bg-accent/50', s.id === style && 'border-primary bg-accent')}><input type="radio" name="style" value={s.id} checked={s.id === style} onChange={() => setStyle(s.id)} className="mt-1 accent-[var(--primary)]" /><span><span className="block text-sm font-semibold">{s.label}</span><span className="block text-xs text-muted-foreground">{ABOUT[s.id]}</span></span></label>))}</div></fieldset>
            <Button size="lg" type="submit" disabled={!club || create.isPending}>{create.isPending && <Loader2 className="animate-spin" />}{create.isPending ? 'Setting up the football world' : club ? `Manage ${club.name}` : 'Choose a club first'}</Button>
          </div>
        </form>
      </div>
    </div>
  )
}
