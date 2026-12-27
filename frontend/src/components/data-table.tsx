import { createColumnHelper, createSortedRowModel, rowSortingFeature, sortFn_alphanumeric, sortFn_basic, sortFn_text, tableFeatures, useTable, type ColumnDef } from '@tanstack/react-table'
import { ArrowDown, ArrowUp } from 'lucide-react'
import { useMemo, type ReactNode } from 'react'

import { cn } from '@/lib/utils'

const features = tableFeatures({ rowSortingFeature, sortedRowModel: createSortedRowModel(), sortFns: { alphanumeric: sortFn_alphanumeric, basic: sortFn_basic, text: sortFn_text } })

export interface Col<T> {
  id: string
  /** Column heading; a long form goes in `title` for screen readers and hover. */
  head: string
  title?: string
  value: (row: T) => string | number | null
  cell?: (row: T) => ReactNode
  align?: 'left' | 'right' | 'center'
  /** Start with the smallest value when sorting, as for names and positions. */
  ascending?: boolean
  className?: string
}

/** Dense sortable table used across the game. Missing values always sort last. */
export function DataTable<T>({ rows, cols, rowKey, sort, rowClass, stripe, caption }: { rows: T[]; cols: Col<T>[]; rowKey: (r: T) => string | number; sort?: { id: string; desc: boolean }; rowClass?: (r: T) => string | undefined; stripe?: (r: T) => string | undefined; caption: string }) {
  const columns = useMemo(() => {
    const h = createColumnHelper<typeof features, { r: T }>()
    return cols.map(c => h.accessor(x => c.value(x.r) ?? undefined, { id: c.id, header: c.head, sortUndefined: 'last', sortDescFirst: !c.ascending, sortFn: 'basic', cell: x => (c.cell ? c.cell(x.row.original.r) : c.value(x.row.original.r) ?? '–') })) as ColumnDef<typeof features, { r: T }>[]
  }, [cols])
  const data = useMemo(() => rows.map(r => ({ r })), [rows])
  const table = useTable({ features, columns, data, initialState: { sorting: sort ? [sort] : [] }, getRowId: x => String(rowKey(x.r)) })
  // On a phone the name stays in sight while the numbers are pushed aside.
  const held = cols.find(c => ['name', 'player', 'club'].includes(c.id))?.id, hold = (id: string) => id === held && 'max-md:sticky max-md:left-0 max-md:z-[1] max-md:shadow-[1px_0_0_var(--line)] land:sticky land:left-0 land:z-[1] land:shadow-[1px_0_0_var(--line)]'
  const meta = useMemo(() => Object.fromEntries(cols.map(c => [c.id, c])), [cols])
  return (
    <div className="overflow-x-auto">
      <table className="w-full border-collapse text-[13.5px]">
        <caption className="sr-only">{caption}</caption>
        <thead className="sticky top-0 z-10 bg-raise">
          {table.getHeaderGroups().map(g => <tr key={g.id}>{g.headers.map(h => {
            const c = meta[h.column.id], s = h.column.getIsSorted()
            return <th key={h.id} scope="col" aria-sort={s ? (s === 'asc' ? 'ascending' : 'descending') : 'none'} className={cn('whitespace-nowrap border-b border-line px-2 py-0 text-left text-xs font-medium text-muted-foreground', c.align === 'right' && 'text-right', c.align === 'center' && 'text-center', hold(c.id), c.id === held && 'max-md:bg-raise')}>
              <button type="button" title={c.title ?? c.head} aria-label={'Sort by ' + (c.title ?? c.head)} onClick={h.column.getToggleSortingHandler()} className={cn('inline-flex min-h-8 items-center gap-0.5 hover:text-foreground', s && 'text-foreground')}>{c.head}{s === 'asc' ? <ArrowUp className="size-3" /> : s === 'desc' ? <ArrowDown className="size-3" /> : null}</button>
            </th>
          })}</tr>)}
        </thead>
        <tbody>
          {table.getRowModel().rows.map(row => <tr key={row.id} className={cn('border-b border-line/70 hover:bg-accent/50', rowClass?.(row.original.r))}>
            {row.getAllCells().map((cell, i) => { const c = meta[cell.column.id]; return <td key={cell.id} className={cn('h-[34px] whitespace-nowrap px-2', c.align === 'right' && 'text-right', c.align === 'center' && 'text-center', c.className, hold(c.id), c.id === held && 'max-md:bg-card land:bg-card')} style={i === 0 && stripe ? { boxShadow: `inset 3px 0 0 ${stripe(row.original.r) ?? 'transparent'}` } : undefined}><table.FlexRender cell={cell} /></td> })}
          </tr>)}
        </tbody>
      </table>
    </div>
  )
}
