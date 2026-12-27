import { useMemo, useState } from 'react'

import { ClubMatchRow, useClub } from '@/components/fixture'
import { Load, Panel, Segmented } from '@/components/ui-kit'
import { useApi } from '@/lib/api'
import { SectionPlace } from '@/lib/sections'
import type { Fixture } from '@/types/api'

export function MonthList({ list, club, base }: { list: Fixture[]; club: number; base: string }) {
  const months = useMemo(() => Object.entries(Object.groupBy(list, f => f.matchDate.slice(0, 7))), [list])
  if (!list.length) return <p className="p-4 text-muted-foreground">No matches here.</p>
  return <div className="grid gap-3 lg:grid-cols-2 2xl:grid-cols-3">{months.map(([m, fs]) => <Panel key={m} flush first={m === (list.find(f => f.homeGoals === null) ?? list.at(-1)!).matchDate.slice(0, 7)} title={new Date(m + '-15').toLocaleDateString('en-GB', { month: 'long', year: 'numeric' })}>{fs!.map(f => <ClubMatchRow key={f.id} f={f} club={club} base={base} />)}</Panel>)}</div>
}

export function Fixtures() {
  const c = useClub(), [show, setShow] = useState('All')
  return <><div className="mb-3 flex flex-wrap items-center justify-between gap-3 land:mb-2"><h1 className="text-3xl font-bold">Matches</h1><Segmented label="Show" value={show} onChange={setShow} options={['All', 'Results', 'To play'].map(v => ({ value: v, label: v }))} /></div>
    <SectionPlace /><Load q={useApi<Fixture[]>(`/careers/${c.id}/fixtures`)}>{all => <MonthList club={c.clubId} base={`/career/${c.id}`} list={all.filter(f => show === 'All' || (show === 'Results') === (f.homeGoals !== null))} />}</Load></>
}
