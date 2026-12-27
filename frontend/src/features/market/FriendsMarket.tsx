import { useMemo, useState } from 'react'
import { Link } from 'react-router'

import { DataTable, type Col } from '@/components/data-table'
import { useClub } from '@/components/fixture'
import { Empty, Load, Panel, Segmented } from '@/components/ui-kit'
import { Button } from '@/components/ui/button'
import { useFriends } from '@/features/friends'
import { cols } from '@/features/market/columns'
import { Target } from '@/features/market/forms'
import { useApi } from '@/lib/api'
import type { Market, MarketPerson } from '@/types/api'

/** The squads of the other managers in this career, with an offer one click away. */
export function FriendsMarket({ m }: { m: Market }) {
  const c = useClub(), q = useFriends(c), [chosen, setChosen] = useState<number | null>(null), [target, setTarget] = useState<number | null>(null)
  return <Load q={q}>{t => {
    const others = t.friends.filter(f => !f.you), f = others.find(x => x.clubId === chosen) ?? others[0]
    if (!f) return <Panel><Empty>Nobody has joined yet. Invite them under <Link className="underline" to={`/career/${c.id}/friends`}>Friends</Link>.</Empty></Panel>
    return <><Panel flush title={<Segmented label="Friend" value={f.clubId} onChange={setChosen} options={others.map(x => ({ value: x.clubId, label: `${x.manager}, ${x.club}` }))} />} action={<span className="text-xs text-muted-foreground">{f.away ? `${f.manager} is away, but the offer waits a week for an answer` : `Your offer goes to ${f.manager}, who has a week to answer`}</span>}>
      {!m.windowOpen && <p className="border-b border-line px-3 py-2 text-sm text-warn">The transfer window is closed. You can look around, but moves have to wait until it opens.</p>}
      <Squad key={f.clubId} clubId={f.clubId} club={f.club} open={m.windowOpen} offer={setTarget} /></Panel>
      {target !== null && <Target player={target} close={() => setTarget(null)} />}</>
  }}</Load>
}

function Squad({ clubId, club, open, offer }: { clubId: number; club: string; open: boolean; offer: (id: number) => void }) {
  const c = useClub(), q = useApi<MarketPerson[]>(`/careers/${c.id}/market/players?text=${encodeURIComponent(club)}`)
  const table = useMemo<Col<MarketPerson>[]>(() => [...cols.filter(x => x.id !== 'club'), { id: 'offer', head: '', value: () => null, align: 'right', cell: p => <Button size="sm" variant="secondary" disabled={!open} aria-label={`Make an offer for ${p.name}`} onClick={() => offer(p.id)}>Make offer</Button> }], [open, offer])
  return <Load q={q}>{l => <DataTable rows={l.filter(p => p.clubId === clubId)} cols={table} rowKey={p => p.id} sort={{ id: 'ability', desc: true }} caption={`Players of ${club}`} />}</Load>
}
