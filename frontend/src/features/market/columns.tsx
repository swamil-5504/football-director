import type { Col } from '@/components/data-table'
import { ClubLink, Face, PlayerLink, Pos, Range } from '@/components/football'
import { date, money } from '@/lib/format'
import type { MarketPerson } from '@/types/api'

/** What every table of players at other clubs shows. */
export const cols: Col<MarketPerson>[] = [
  { id: 'name', head: 'Player', value: p => p.name, ascending: true, cell: p => <span className="flex items-center gap-2.5"><Face id={p.id} name={p.name} size={27} /><span className="leading-tight"><PlayerLink id={p.id} className="font-semibold">{p.name}</PlayerLink><span className="block text-xs text-muted-foreground">{p.nationality}</span></span></span> },
  { id: 'club', head: 'Club', value: p => p.club, ascending: true, cell: p => p.clubId ? <ClubLink id={p.clubId}>{p.club}</ClubLink> : <span className="text-good">Free agent</span> },
  { id: 'pos', head: 'Pos', title: 'Position', value: p => p.positions, ascending: true, cell: p => <span className="flex gap-1">{p.positions.split(',').slice(0, 3).map(x => <Pos key={x} value={x} />)}</span> },
  { id: 'age', head: 'Age', value: p => p.age, align: 'right', ascending: true },
  { id: 'ability', head: 'Ability', title: 'As your scouts see it', value: p => p.ability, cell: p => <Range low={p.abilityRange.low} high={p.abilityRange.high} /> },
  { id: 'potential', head: 'Potential', title: 'What your scouts think is possible', value: p => p.potential, cell: p => <Range low={p.potentialRange.low} high={p.potentialRange.high} /> },
  { id: 'value', head: 'Value', title: 'Market value (estimated)', value: p => p.value, align: 'right', cell: p => money(p.value) },
  { id: 'wage', head: 'Wage', title: 'Weekly wage (estimated)', value: p => p.wage, align: 'right', cell: p => money(p.wage) },
  { id: 'contract', head: 'Contract', value: p => Number(p.contractUntil.replace(/-/g, '')), align: 'right', ascending: true, cell: p => date(p.contractUntil) },
  { id: 'listed', head: 'Available', value: p => p.listed, cell: p => p.listed === 'SALE' ? <span className="text-good">For sale</span> : p.listed === 'LOAN' ? <span className="text-good">For loan</span> : <span className="text-muted-foreground">On request</span> },
]
