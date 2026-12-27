import { Link } from 'react-router'

import { useClub } from '@/components/fixture'
import { Load } from '@/components/ui-kit'
import { TrophyModel } from '@/features/trophies/TrophyModel'
import { useApi } from '@/lib/api'
import { date } from '@/lib/format'
import type { TrophyWon } from '@/types/api'

const PER_TABLE = 5
const label = (y: number) => `${y}/${String((y + 1) % 100).padStart(2, '0')}`

/** Everything the manager has won, at every club, standing on tables. Latest first. */
export default function Trophies() {
  const c = useClub()
  return <Load q={useApi<TrophyWon[]>(`/careers/${c.id}/trophies`)}>{all => {
    const tables = Array.from({ length: Math.max(1, Math.ceil(all.length / PER_TABLE)) }, (_, i) => all.slice(i * PER_TABLE, (i + 1) * PER_TABLE))
    const count = (type: string, one: string, many: string) => { const n = all.filter(t => t.type === type).length; return n ? `${n} ${n === 1 ? one : many}` : null }
    return <div className="flex flex-col gap-3">
      <div><h1 className="text-3xl font-bold">Trophy cabinet</h1><p className="text-sm text-muted-foreground">{all.length ? `${c.managerName} has won ${[count('LEAGUE', 'league title', 'league titles'), count('CUP', 'domestic cup', 'domestic cups'), count('EUROPE', 'European trophy', 'European trophies')].filter(Boolean).join(', ')}.` : 'What you win at any club comes here and stays yours.'}</p></div>
      <div className="flex flex-col gap-14 border border-line px-4 pb-10 pt-12 lg:px-10" style={{ background: 'radial-gradient(60% 70% at 50% 0%, #2b3a55, transparent 75%), var(--card)' }}>
        {tables.map((row, i) => <Table key={i} row={row} career={c.id} />)}
        {!all.length && <p className="-mt-8 text-center text-muted-foreground">The table is empty. Win a league or a cup and the trophy will stand here.</p>}
      </div>
      {all.length > 0 && <p className="text-xs text-muted-foreground">The models are drawings that follow the shapes of the real trophies.</p>}
    </div>
  }}</Load>
}

function Table({ row, career }: { row: TrophyWon[]; career: number }) {
  const place = { width: `${100 / Math.max(3, row.length)}%` }
  return <div className="mx-auto w-full" style={{ maxWidth: Math.max(3, row.length) * 220 }}>
    <ul className="relative z-10 flex items-end justify-center px-[5%]">{row.map(t => <li key={t.seasonId} className="-mb-6 flex justify-center" style={place}><TrophyModel code={t.code} className="h-auto w-full max-w-[150px]" /></li>)}{!row.length && <li aria-hidden className="h-40" />}</ul>
    <div aria-hidden>
      <div className="h-10" style={{ clipPath: 'polygon(4% 0, 96% 0, 100% 100%, 0 100%)', background: 'linear-gradient(#00000055, transparent 60%), repeating-linear-gradient(90deg, #6f4022 0 46px, #7a4827 46px 92px)' }} />
      <div className="h-4" style={{ background: 'linear-gradient(#5a3119, #3a1e0e)', boxShadow: '0 10px 18px -6px #000a' }} />
    </div>
    <div className="relative flex min-h-24 justify-between px-[3%]"><Leg /><ul className="flex flex-1 justify-center px-2 pt-3 text-center text-sm">{row.map(t => <li key={t.seasonId} className="min-w-0 px-1" style={place}>
      <Link to={`/career/${career}/competitions/${t.competitionId}`} className="block font-semibold leading-tight hover:underline">{t.competition}</Link><span className="num block text-[17px] text-[#f0c75e]">{label(t.seasonYear)}</span>
      <span className="block text-xs text-muted-foreground">{t.club}</span><span className="block text-xs text-muted-foreground">{date(t.wonOn)}</span></li>)}</ul><Leg /></div>
  </div>
}

const Leg = () => <span aria-hidden className="w-4 shrink-0" style={{ background: 'linear-gradient(90deg, #2c160a, #5a3119 40%, #2c160a)' }} />
