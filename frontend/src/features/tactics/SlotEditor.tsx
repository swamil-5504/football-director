import { useState } from 'react'

import { Segmented } from '@/components/ui-kit'
import { Clips } from '@/features/tactics/Clips'
import { dutyScene, playerScene } from '@/features/tactics/scenes'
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
  const meta = useMeta().data, [looked, setShown] = useState<string | null>(null)
  if (!meta) return null
  const shown = looked ?? slot.instructions[0] ?? meta.instructions[0]?.id ?? null
  const off = shown && playerScene(shown, false), on = shown && playerScene(shown, true), has = !!shown && slot.instructions.includes(shown)
  const toggle = (id: string) => { setShown(id); flip(id) }
  const flip = (id: string) => onChange({ ...slot, instructions: slot.instructions.includes(id) ? slot.instructions.filter(i => i !== id) : [...slot.instructions, id] })
  return (
    <div className="flex flex-col gap-3">
      <label className="text-sm">Role<select className={cn(selectClass, 'mt-1')} value={slot.role} onChange={e => onChange({ ...slot, role: e.target.value })}>{rolesFor(meta, position, slot.role).map(r => <option key={r.id} value={r.id}>{r.label}</option>)}</select></label>
      <div className="flex items-center justify-between gap-3"><span className="text-sm">Duty</span><Segmented label="Duty" value={slot.duty} options={meta.duties.map(d => ({ value: d, label: words(d) }))} onChange={duty => onChange({ ...slot, duty })} /></div>
      {position !== 'GK' && <Clips title="Duty on the pitch" clips={meta.duties.map(d => ({ id: d, label: words(d), scene: dutyScene(d), on: d === slot.duty, pick: () => onChange({ ...slot, duty: d }) }))} />}
      {position !== 'GK' && <div><p className="mb-1.5 text-sm">Personal instructions</p><div className="flex flex-wrap gap-1">{meta.instructions.map(i => { const on = slot.instructions.includes(i.id); return <button key={i.id} type="button" aria-pressed={on} onClick={() => toggle(i.id)} onPointerEnter={() => setShown(i.id)} onFocus={() => setShown(i.id)} className={cn('min-h-6 border border-input px-2 text-xs text-muted-foreground hover:text-foreground', on && 'border-primary bg-primary/15 font-semibold text-foreground', i.id === shown && 'outline outline-1 outline-ring')}>{i.label}</button> })}</div>
        {off && on && <div className="mt-2"><Clips film={shown ?? ''} title={`${meta.instructions.find(i => i.id === shown)?.label} on the pitch`} clips={[{ id: 'off', label: 'Without it', scene: off, on: !has, pick: () => { if (has) flip(shown) } }, { id: 'on', label: meta.instructions.find(i => i.id === shown)?.label ?? 'With it', scene: on, on: has, pick: () => { if (!has) flip(shown) } }]} /></div>}</div>}
    </div>
  )
}
