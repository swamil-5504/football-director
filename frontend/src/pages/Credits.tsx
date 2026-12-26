import { useMemo, useState } from 'react'

import { DataTable, type Col } from '@/components/data-table'
import { Load, Panel, Segmented } from '@/components/ui-kit'
import { useApi, useMeta } from '@/lib/api'
import { date } from '@/lib/format'
import type { Credit } from '@/types/api'

const cols: Col<Credit>[] = [
  { id: 'subject', head: 'Shown for', value: c => c.subject, ascending: true },
  { id: 'author', head: 'Author', value: c => c.author, ascending: true, cell: c => <span className="block max-w-[46ch] truncate" title={c.author}>{c.author}</span> },
  { id: 'licence', head: 'Licence', value: c => c.licence, ascending: true, cell: c => (c.licenceUrl ? <a className="underline underline-offset-2 hover:text-primary" href={c.licenceUrl} target="_blank" rel="noreferrer">{c.licence}</a> : c.licence) },
  { id: 'page', head: 'Original', value: c => c.page, cell: c => <a className="underline underline-offset-2 hover:text-primary" href={c.page} target="_blank" rel="noreferrer">Wikimedia Commons</a> },
]
const KIND: Record<string, string> = { PLAYER: 'Players', BADGE: 'Badges', STADIUM: 'Stadiums' }

export function Credits() {
  const meta = useMeta(), credits = useApi<Credit[]>('/media/credits'), [kind, setKind] = useState('PLAYER')
  const rows = useMemo(() => credits.data?.filter(c => c.kind === kind) ?? [], [credits.data, kind])
  return <div className="flex flex-col gap-3"><h1 className="text-3xl font-bold">Data and credits</h1>
    <Panel title="Where the football data comes from" flush><Load q={meta}>{m => <table className="w-full text-sm"><tbody>{m.sources.map(s => <tr key={s.name} className="border-b border-line/70 [&>td]:px-3 [&>td]:py-2"><td><a className="font-medium underline underline-offset-2 hover:text-primary" href={s.url} target="_blank" rel="noreferrer">{s.name}</a></td><td>{s.licence}</td><td className="text-muted-foreground">Imported {date(s.fetched)}</td></tr>)}</tbody></table>}</Load>
      <p className="max-w-[90ch] px-3 py-3 text-sm text-muted-foreground">Attributes, ability, potential, wages, contracts and values are the game's own estimates and say nothing official about any player. Details marked "estimated" or "invented" were not found in a public source. This game is not affiliated with any club, league or player.</p></Panel>
    <Panel title="Pictures" flush action={<Segmented label="Kind" value={kind} onChange={setKind} options={Object.entries(KIND).map(([value, label]) => ({ value, label }))} />}><Load q={credits}>{() => <><p className="max-w-[90ch] px-3 py-2 text-sm text-muted-foreground">Only freely licensed pictures are used. Where none exists you see a silhouette or a drawn shield. Pictures are scaled and cropped, otherwise unchanged.</p><div className="max-h-[70vh] overflow-auto"><DataTable rows={rows} cols={cols} rowKey={c => c.page + c.subject} caption="Picture credits" /></div></>}</Load></Panel></div>
}
