import { AlertTriangle, Loader2 } from 'lucide-react'
import type { ReactNode } from 'react'
import { NavLink } from 'react-router'

import { Button } from '@/components/ui/button'
import { NoSections, useSection } from '@/lib/sections'
import { cn } from '@/lib/utils'

/** The game's basic surface: a flat, bordered panel with a compact title bar. On phones a panel with a title becomes a tab of its page; {@code first} opens the page on it. */
export function Panel({ title, action, children, className, flush, first }: { title?: ReactNode; action?: ReactNode; children: ReactNode; className?: string; flush?: boolean; first?: boolean }) {
  const { ref, hidden, tabbed } = useSection(typeof title === 'string' ? title : null, first)
  return (
    <section ref={ref} hidden={hidden} className={cn('flex min-w-0 flex-col border border-line bg-card phone:overflow-clip phone:rounded-xl phone:border-transparent [&[hidden]]:hidden', className)}>
      {title && <header className={cn('flex min-h-9 items-center justify-between gap-3 border-b border-line bg-raise px-3 py-1.5 phone:border-transparent phone:bg-transparent', tabbed && (action ? 'justify-end' : 'sr-only'))}><h2 className={cn('text-[15px] font-semibold leading-tight land:min-w-0', tabbed && 'sr-only')}>{title}</h2>{action}</header>}
      <div className={cn('min-w-0 flex-1', flush ? 'max-md:overflow-x-auto land:overflow-x-auto' : 'p-3')}><NoSections>{children}</NoSections></div>
    </section>
  )
}

/** Loading, failure and success for one query. */
export function Load<T>({ q, children }: { q: { data?: T; error: unknown; isPending: boolean; refetch: () => unknown }; children: (d: T) => ReactNode }) {
  if (q.data !== undefined) return <>{children(q.data)}</>
  if (q.error) return <div role="alert" className="flex flex-col items-start gap-3 p-6"><p className="flex items-center gap-2 text-bad"><AlertTriangle className="size-4" />{(q.error as Error).message}</p><Button variant="secondary" size="sm" onClick={() => q.refetch()}>Try again</Button></div>
  return <div role="status" className="flex items-center gap-2 p-6 text-muted-foreground"><Loader2 className="size-4 animate-spin" />Loading</div>
}

export function Empty({ children }: { children: ReactNode }) { return <p className="p-4 text-sm text-muted-foreground">{children}</p> }

export function Segmented<T extends string | number>({ value, options, onChange, label, disabled, onLook }: { value: T; options: { value: T; label: ReactNode }[]; onChange: (v: T) => void; label: string; disabled?: boolean; /** The pointer or the keyboard is on this option. */ onLook?: (v: T) => void }) {
  return (
    <div role="radiogroup" aria-label={label} className="inline-flex flex-wrap border border-input bg-background p-px phone:rounded-xl phone:border-transparent phone:bg-secondary phone:p-[3px] land:max-w-full land:flex-nowrap land:overflow-x-auto land:[scrollbar-width:none] land:[&>button]:shrink-0">
      {options.map(o => <button key={String(o.value)} type="button" role="radio" aria-checked={o.value === value} disabled={disabled} onClick={() => onChange(o.value)} onPointerEnter={onLook && (() => onLook(o.value))} onFocus={onLook && (() => onLook(o.value))}
        className={cn('min-h-7 px-2.5 text-[13px] phone:rounded-[9px] phone:px-3 text-muted-foreground outline-none transition-colors hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring disabled:opacity-50', o.value === value && 'bg-primary font-semibold text-primary-foreground hover:text-primary-foreground')}>{o.label}</button>)}
    </div>
  )
}

export function SubNav({ items }: { items: { to: string; label: string; end?: boolean }[] }) {
  return <nav className="flex gap-1 overflow-x-auto border-b border-line">{items.map(i => <NavLink key={i.to} to={i.to} end={i.end} className={({ isActive }) => cn('whitespace-nowrap border-b-2 border-transparent px-3 py-2 text-sm text-muted-foreground hover:text-foreground', isActive && 'border-primary font-semibold text-foreground')}>{i.label}</NavLink>)}</nav>
}

/** Two values of the same measure facing each other. */
export function Versus({ label, home, away, format = v => String(v), lowerIsBetter }: { label: string; home: number; away: number; format?: (v: number) => string; lowerIsBetter?: boolean }) {
  const t = home + away || 1, lead = home === away ? 0 : (home > away) === !lowerIsBetter ? 1 : 2
  return (
    <div className="grid grid-cols-[3.5rem_1fr_3.5rem] items-center gap-x-2 py-[5px] text-sm">
      <span className={cn('num text-[17px]', lead === 1 ? 'font-bold' : 'text-muted-foreground')}>{format(home)}</span>
      <span className="text-center text-xs text-muted-foreground">{label}</span>
      <span className={cn('num text-right text-[17px]', lead === 2 ? 'font-bold' : 'text-muted-foreground')}>{format(away)}</span>
      <span className="col-span-3 flex h-[3px] gap-[2px]"><span className="flex flex-1 justify-end bg-input/50"><span className="bg-home" style={{ width: `${(100 * home) / t}%` }} /></span><span className="flex-1 bg-input/50"><span className="block h-full bg-away" style={{ width: `${(100 * away) / t}%` }} /></span></span>
    </div>
  )
}
