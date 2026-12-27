import { useMemo } from 'react'

import { DataTable, type Col } from '@/components/data-table'
import { useClub } from '@/components/fixture'
import { PlayerLink } from '@/components/football'
import { Empty, Load, Panel } from '@/components/ui-kit'
import { useApi } from '@/lib/api'
import { date, money, words } from '@/lib/format'
import { cn } from '@/lib/utils'
import type { LedgerRow, Market } from '@/types/api'

const cash = (v: number) => (v < 0 ? '−' : '+') + money(Math.abs(v))
type Row = LedgerRow & { key: number }
const cols: Col<Row>[] = [
  { id: 'day', head: 'Date', value: r => -r.key, cell: r => <span className="text-muted-foreground">{date(r.day)}</span> }, { id: 'kind', head: 'Entry', value: r => r.kind, ascending: true, cell: r => words(r.kind) },
  { id: 'player', head: 'Player', value: r => r.player, ascending: true, cell: r => (r.playerId ? <PlayerLink id={r.playerId}>{r.player}</PlayerLink> : '') }, { id: 'note', head: 'Note', value: r => r.note, cell: r => <span className="text-muted-foreground">{r.note}</span> },
  { id: 'amount', head: 'Amount', value: r => r.amount, align: 'right', cell: r => <span className={cn('num text-[16px] font-semibold', r.amount < 0 ? 'text-bad' : 'text-good')}>{cash(r.amount)}</span> },
]

export default function Finances() {
  const c = useClub(), m = useApi<Market>(`/careers/${c.id}/market`), q = useApi<LedgerRow[]>(`/careers/${c.id}/finances`)
  const rows = useMemo(() => (q.data ?? []).map((r, key) => ({ ...r, key })), [q.data])
  const sums = useMemo(() => Object.entries(rows.filter(r => r.kind !== 'OPENING').reduce<Record<string, number>>((s, r) => ({ ...s, [r.kind]: (s[r.kind] ?? 0) + r.amount }), {})).sort((a, b) => b[1] - a[1]), [rows]), most = Math.max(1, ...sums.map(([, v]) => Math.abs(v)))
  return <div className="flex flex-col gap-3"><h1 className="text-3xl font-bold">Finances</h1>
    <Load q={m}>{x => <dl className="grid grid-cols-2 border border-line bg-card lg:grid-cols-4 land:grid-cols-4 land:rounded-xl land:border-transparent land:[&>div]:px-3! land:[&>div]:py-1.5! land:[&_dd]:text-xl! [&>div]:border-line [&>div]:px-4 [&>div]:py-3 [&>div+div]:border-l [&_dd]:text-3xl [&_dd]:font-bold [&_dt]:text-sm [&_dt]:text-muted-foreground"><div><dt>Balance</dt><dd className={cn('num', x.balance < 0 && 'text-bad')}>{x.balance < 0 ? '−' : ''}{money(Math.abs(x.balance))}</dd></div><div><dt>Transfer budget</dt><dd className="num">{money(x.transferBudget)}</dd></div><div><dt>Weekly wages</dt><dd className={cn('num', x.wages > x.wageBudget && 'text-bad')}>{money(x.wages)}</dd></div><div><dt>Weekly wage budget</dt><dd className="num">{money(x.wageBudget)}</dd></div></dl>}</Load>
    <Load q={q}>{l => l.length ? <div className="grid items-start gap-3 xl:grid-cols-[minmax(0,1fr)_400px]"><Panel flush title="Ledger" action={l.length === 200 && <span className="text-xs text-muted-foreground">Latest 200 entries</span>}><div className="max-h-[calc(100dvh-270px)] overflow-auto"><DataTable rows={rows} cols={cols} rowKey={r => r.key} sort={{ id: 'day', desc: true }} caption="Income and spending" /></div></Panel>
      <Panel title="Where the money goes" action={<span className="text-xs text-muted-foreground">Sum of the entries shown</span>}><ul className="flex flex-col gap-2.5 text-sm">{sums.map(([k, v]) => <li key={k}><span className="flex justify-between"><span>{words(k)}</span><span className="num text-[16px] font-semibold">{cash(v)}</span></span><span className="mt-1 block h-1.5 bg-input/50"><span className={cn('block h-full', v < 0 ? 'bg-bad' : 'bg-good')} style={{ width: `${(100 * Math.abs(v)) / most}%` }} /></span></li>)}</ul></Panel></div> : <Panel><Empty>Nothing has been booked yet. Income and wages are booked as time passes.</Empty></Panel>}</Load>
    <p className="text-xs text-muted-foreground">All amounts are the game's own estimates and say nothing about the real club.</p></div>
}
