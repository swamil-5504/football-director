import { useMemo, useState } from 'react'

import { Crest } from '@/components/football'
import { Segmented } from '@/components/ui-kit'
import { Input } from '@/components/ui/input'
import { plain } from '@/lib/format'
import { cn } from '@/lib/utils'
import type { ClubLite } from '@/types/api'

export interface Pickable extends ClubLite { country: string; league: string; tier: number; players: number; takenBy?: string | null }

/** Clubs by country and league, or by name. Clubs that a friend manages already cannot be chosen. */
export function ClubPicker({ clubs, id, onPick, start = 'England' }: { clubs: Pickable[]; id: number | null; onPick: (id: number | null) => void; start?: string }) {
  const countries = useMemo(() => [...new Set(clubs.map(c => c.country))], [clubs]), [chosen, setCountry] = useState(start), [league, setLeague] = useState(''), [name, setName] = useState('')
  const country = countries.includes(chosen) ? chosen : countries[0], leagues = useMemo(() => [...new Set(clubs.filter(c => c.country === country).sort((a, b) => a.tier - b.tier).map(c => c.league))], [clubs, country])
  const shown = league || leagues[0], s = plain(name.trim()), list = clubs.filter(c => (s ? plain(c.name).includes(s) : c.country === country && c.league === shown)).sort((a, b) => a.name.localeCompare(b.name))
  return <div>
    <div className="flex flex-wrap items-center gap-3">
      {countries.length > 1 && <Segmented label="Country" value={country} options={countries.map(l => ({ value: l, label: l }))} onChange={v => { setCountry(v); setLeague(''); setName(''); onPick(null) }} />}
      <Segmented label="League" value={shown} options={leagues.map(l => ({ value: l, label: l }))} onChange={v => { setLeague(v); setName(''); onPick(null) }} />
      <Input aria-label="Find a club" placeholder="Find a club" className="h-8 w-48" value={name} onChange={e => setName(e.target.value)} /></div>
    {list.length ? <ul aria-label="Clubs" className="mt-3 grid grid-cols-2 gap-px border border-line bg-line sm:grid-cols-3 xl:grid-cols-4">
      {list.map(c => <li key={c.id} className="contents"><button type="button" aria-pressed={c.id === id} disabled={!!c.takenBy} onClick={() => onPick(c.id)} className={cn('relative flex items-center gap-3 bg-card px-3 py-3.5 text-left outline-none focus-visible:ring-2 focus-visible:ring-ring', c.takenBy ? 'opacity-50' : 'hover:bg-accent', c.id === id && 'bg-accent shadow-[inset_0_0_0_2px_var(--primary)]')}>
        <Crest id={c.id} code={c.code} primary={c.primaryColor} secondary={c.secondaryColor} size={42} /><span className="min-w-0"><span className="num block text-[18px] font-semibold leading-tight">{c.name}</span><span className="text-xs text-muted-foreground">{c.takenBy ? `Managed by ${c.takenBy}` : s ? c.league : `${c.players} players`}</span></span></button></li>)}
    </ul> : <p className="mt-3 text-muted-foreground">No club has that name.</p>}
  </div>
}
