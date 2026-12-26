import { Segmented } from '@/components/ui-kit'
import { useMeta } from '@/lib/api'
import { words } from '@/lib/format'
import { cn } from '@/lib/utils'
import type { Meta, Slot } from '@/types/api'

/** Roles that make sense where the player stands, with the current one always offered. */
export function rolesFor(meta: Meta, position: string, current: string) {
  const line = meta.positionLines[position]
  return meta.roles.filter(r => r.line === line || r.id === current)
}
/** After a move the old role may belong to another line; then the first natural role of the new line is used. */
export function settleRole(meta: Meta, slot: Slot, position: string): Slot {
  const line = meta.positionLines[position], now = meta.roles.find(r => r.id === slot.role)
  return !line || now?.line === line ? slot : { ...slot, role: meta.roles.find(r => r.line === line)?.id ?? slot.role }
}

export const selectClass = 'h-8 w-full border border-input bg-background px-2 text-sm outline-none focus-visible:ring-2 focus-visible:ring-ring'
export function SlotEditor({ slot, position, onChange }: { slot: Slot; position: string; onChange: (s: Slot) => void }) {
  const meta = useMeta().data
  if (!meta) return null
  const toggle = (id: string) => onChange({ ...slot, instructions: slot.instructions.includes(id) ? slot.instructions.filter(i => i !== id) : [...slot.instructions, id] })
  return (
    <div className="flex flex-col gap-3">
      <label className="text-sm">Role<select className={cn(selectClass, 'mt-1')} value={slot.role} onChange={e => onChange({ ...slot, role: e.target.value })}>{rolesFor(meta, position, slot.role).map(r => <option key={r.id} value={r.id}>{r.label}</option>)}</select></label>
      <div className="flex items-center justify-between gap-3"><span className="text-sm">Duty</span><Segmented label="Duty" value={slot.duty} options={meta.duties.map(d => ({ value: d, label: words(d) }))} onChange={duty => onChange({ ...slot, duty })} /></div>
      {position !== 'GK' && <div><p className="mb-1.5 text-sm">Personal instructions</p><div className="flex flex-wrap gap-1">{meta.instructions.map(i => { const on = slot.instructions.includes(i.id); return <button key={i.id} type="button" aria-pressed={on} onClick={() => toggle(i.id)} className={cn('min-h-6 border border-input px-2 text-xs text-muted-foreground hover:text-foreground', on && 'border-primary bg-primary/15 font-semibold text-foreground')}>{i.label}</button> })}</div></div>}
    </div>
  )
}
