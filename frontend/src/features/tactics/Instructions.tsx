import { ChevronDown, Eye, RotateCcw } from 'lucide-react'
import { useState } from 'react'

import { Segmented } from '@/components/ui-kit'
import { Switch } from '@/components/ui/switch'
import { Clips, type Clip } from '@/features/tactics/Clips'
import { closest, traits } from '@/features/tactics/identity'
import { teamScene, type Value } from '@/features/tactics/scenes'
import { choices, SECTIONS, type Item, type Key } from '@/features/tactics/settings'
import { useMeta } from '@/lib/api'
import { cn } from '@/lib/utils'
import type { TeamInstructions } from '@/types/api'

/** Five steps drawn as rising bars, with the current one in words. */
function Dial({ item, value, onChange }: { item: Item; value: Value; onChange: (v: Value) => void }) {
  const all = choices(item), now = all.findIndex(c => c.value === value)
  return <div className="flex items-center gap-2.5"><span className="num text-[15px] font-semibold">{all[now]?.label}</span>
    <div role="radiogroup" aria-label={item.label} className="flex items-end border border-input bg-background px-1">{all.map((c, n) => <button key={c.label} type="button" role="radio" aria-checked={n === now} aria-label={c.label} title={c.label} onClick={() => onChange(c.value)} className="group flex h-8 w-6 items-end justify-center pb-1 outline-none focus-visible:ring-2 focus-visible:ring-ring">
      <span className={cn('w-4 transition-colors', n <= now ? 'bg-primary' : 'bg-input group-hover:bg-muted-foreground')} style={{ height: 8 + n * 4, opacity: n < now ? 0.55 : 1 }} /></button>)}</div></div>
}

/** @param saved the instructions before this round of changes; settings that differ are marked and can be put back */
export function Instructions({ value, saved, onChange }: { value: TeamInstructions; saved?: TeamInstructions; onChange: (v: TeamInstructions) => void }) {
  const styles = useMeta().data?.styles, near = styles?.length ? closest(styles, value) : null, marks = near ? traits(value) : []
  const [section, setSection] = useState(SECTIONS[0].title), [picking, setPicking] = useState(false)
  // The instruction whose clips are open, and what it was before the last change.
  const [open, setOpen] = useState<{ key: Key; before: Value } | null>(null)
  const set = (k: Key, v: unknown) => { if (v === value[k]) return; setOpen({ key: k, before: value[k] }); onChange({ ...value, [k]: v } as TeamInstructions) }
  const show = (k: Key) => { setSection(SECTIONS.find(s => s.items.some(i => i.key === k))!.title); setOpen({ key: k, before: value[k] }) }
  const clips = (i: Item): Clip[] => {
    const all = choices(i), now = value[i.key], before = open?.before
    // A dial has too many steps to show at once: its ends, the current step and the one before the change say enough.
    return all.filter((c, n) => i.kind !== 'dial' || n === 0 || n === all.length - 1 || c.value === now || c.value === before)
      .map(c => ({ id: String(c.value), label: c.label, scene: teamScene(i.key, c.value), on: c.value === now, note: c.value !== now && c.value === before ? 'Before' : undefined, pick: () => set(i.key, c.value) }))
  }
  return (
    <div className="flex flex-col gap-3">
      {near && <section className="border border-line bg-raise">
        <button type="button" aria-expanded={picking} onClick={() => setPicking(p => !p)} className="flex w-full items-center justify-between gap-3 px-3 py-2 text-left outline-none hover:bg-accent/50 focus-visible:ring-2 focus-visible:ring-ring"><span><span className="block text-xs text-muted-foreground">Playing style</span><span className="num block text-xl font-bold leading-tight">{near.style.label}{near.changes > 0 && <span className="ml-2 font-sans text-xs font-normal text-warn">with {near.changes} of your own {near.changes === 1 ? 'change' : 'changes'}</span>}</span></span><span className="flex items-center gap-1 text-sm text-primary">{picking ? 'Close' : 'Change style'}<ChevronDown className={cn('size-4 transition-transform', picking && 'rotate-180')} /></span></button>
        {picking && <div className="grid gap-2 border-t border-line p-2 sm:grid-cols-2 2xl:grid-cols-3">{styles?.map(s => { const on = s.id === near.style.id && near.changes === 0; return <button key={s.id} type="button" aria-pressed={on} onClick={() => { onChange(s.instructions); setPicking(false); setOpen(null) }} className={cn('flex flex-col justify-start border bg-card p-2.5 text-left outline-none hover:border-primary focus-visible:ring-2 focus-visible:ring-ring', on ? 'border-primary' : 'border-input')}><span className="num block text-[17px] font-semibold leading-tight">{s.label}</span><span className="mt-1 block text-xs leading-relaxed text-muted-foreground">{traits(s.instructions).slice(0, 5).map(t => t.text).join(', ') || 'Neutral in everything. A clean start for your own ideas'}</span></button> })}</div>}
        {marks.length > 0 && <div className="flex flex-wrap gap-1 border-t border-line px-3 py-2">{marks.map(m => <button key={m.key} type="button" onClick={() => show(m.key)} title="Show this setting" className={cn('border px-2 py-0.5 text-xs outline-none hover:border-primary focus-visible:ring-2 focus-visible:ring-ring', open?.key === m.key ? 'border-primary text-foreground' : 'border-input text-[#c4cede]')}>{m.text}</button>)}</div>}
      </section>}
      <div role="tablist" aria-label="Phase of the game" className="grid grid-cols-3 border-b border-line">{SECTIONS.map(s => { const n = saved ? s.items.filter(i => saved[i.key] !== value[i.key]).length : 0, on = s.title === section; return <button key={s.title} type="button" role="tab" aria-selected={on} onClick={() => setSection(s.title)} className={cn('num -mb-px border-b-2 px-2 py-2 text-[17px] font-semibold outline-none focus-visible:ring-2 focus-visible:ring-ring', on ? 'border-primary' : 'border-transparent text-muted-foreground hover:text-foreground')}>{s.title}{n > 0 && <span className="ml-1.5 text-[15px] text-warn" title={`${n} unsaved`}>{n}</span>}</button> })}</div>
      <div role="tabpanel" aria-label={section}>{SECTIONS.find(s => s.title === section)!.items.map(i => { const isOpen = open?.key === i.key, changed = saved && saved[i.key] !== value[i.key]; return (
        <div key={i.key} className={cn('flex min-h-12 flex-wrap items-center gap-x-3 gap-y-1.5 border-b border-l-2 border-b-line/50 px-2 py-2', isOpen ? 'border-l-primary bg-raise' : changed ? 'border-l-warn' : 'border-l-transparent')}>
          <button type="button" aria-expanded={isOpen} aria-label={`Show ${i.label.toLowerCase()} on the pitch`} title="Show on the pitch" onClick={() => setOpen(isOpen ? null : { key: i.key, before: value[i.key] })} className={cn('grid size-8 shrink-0 place-items-center border outline-none hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring', isOpen ? 'border-primary text-primary' : 'border-input text-muted-foreground')}><Eye className="size-4" /></button>
          <div className="min-w-36 flex-1"><p className="text-[14px] font-medium leading-tight">{i.label}</p><p className="text-xs text-muted-foreground">{i.help}</p></div>
          <div className="ml-auto flex items-center gap-2">{changed && <button type="button" aria-label={`Put ${i.label.toLowerCase()} back`} title="Put back" onClick={() => set(i.key, saved[i.key])} className="grid size-7 place-items-center text-warn outline-none hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring"><RotateCcw className="size-3.5" /></button>}
            {i.kind === 'switch' ? <Switch aria-label={i.label} checked={value[i.key] as boolean} onCheckedChange={v => set(i.key, v)} />
              : i.kind === 'pick' ? <Segmented label={i.label} value={value[i.key] as string} options={choices(i) as { value: string; label: string }[]} onChange={v => set(i.key, v)} />
              : <Dial item={i} value={value[i.key]} onChange={v => set(i.key, v)} />}</div>
          {isOpen && <Clips key={i.key} title={`${i.label} on the pitch`} clips={clips(i)} />}
        </div>) })}</div>
    </div>
  )
}
