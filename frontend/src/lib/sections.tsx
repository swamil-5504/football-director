import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react'

import { createPortal } from 'react-dom'

import { cn } from '@/lib/utils'

/*
 * On a phone the panels of a page stand behind tabs instead of below each other, so nobody scrolls past four of them to reach the fifth.
 * Every panel with a title signs up by itself; pages do not have to know about it.
 */
interface Entry { title: string; el: HTMLElement; first: boolean }
interface Sections { shown: string | null; tabs: boolean; add: (e: Entry) => () => void; name: (title: string) => () => void; place: (el: HTMLElement | null) => void }
const Context = createContext<Sections | null>(null)

/** Panels in here are ordinary ones: inside another panel, or in a dialog. */
export const NoSections = ({ children }: { children: ReactNode }) => <Context value={null}>{children}</Context>

export function SectionTabs({ children, onTitle }: { children: ReactNode; onTitle: (title: string | null) => void }) {
  const [list, setList] = useState<Entry[]>([]), [picked, setPicked] = useState<string | null>(null), [slot, place] = useState<HTMLElement | null>(null)
  const add = useCallback((e: Entry) => {
    setList(l => [...l, e].sort((a, b) => (a.el.compareDocumentPosition(b.el) & Node.DOCUMENT_POSITION_FOLLOWING ? -1 : 1)))
    return () => setList(l => l.filter(x => x !== e))
  }, [])
  const name = useCallback((title: string) => { onTitle(title); return () => onTitle(null) }, [onTitle])
  const titles = [...new Set(list.map(e => e.title))], tabs = titles.length > 1
  const shown = picked !== null && titles.includes(picked) ? picked : list.find(e => e.first)?.title ?? titles[0] ?? null
  const value = useMemo(() => ({ shown, tabs, add, name, place }), [shown, tabs, add, name])
  const strip = tabs && <div role="tablist" aria-label="Parts of this page" className={cn('sticky top-[calc(env(safe-area-inset-top)+3.5rem)] z-20 flex gap-1 overflow-x-auto bg-background pb-1.5 [scrollbar-width:none] land:top-[42px]', !slot && 'px-3 land:px-2.5')}>
      {titles.map(t => <button key={t} type="button" role="tab" aria-selected={t === shown} onClick={e => { setPicked(t); scrollTo(0, 0); e.currentTarget.scrollIntoView({ block: 'nearest', inline: 'center' }) }}
        className={cn('shrink-0 rounded-lg px-3 text-[13px] text-muted-foreground outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-ring', t === shown && 'bg-accent font-semibold text-foreground')}>{t}</button>)}</div>
  return <>
    {slot ? createPortal(strip, slot) : strip}
    <Context value={value}>{children}</Context>
  </>
}

/** Signs a panel up. Gives the element's ref, whether it is hidden behind another tab, and whether a tab shows its title already. */
export function useSection(title: string | null, first = false) {
  const ref = useRef<HTMLElement>(null), at = useContext(Context), add = at?.add
  useEffect(() => (add && title && ref.current ? add({ title, el: ref.current, first }) : undefined), [add, title, first])
  const tabs = at !== null && title !== null && at.tabs
  return { ref, hidden: tabs && at.shown !== title, tabbed: tabs }
}

/** A part of a page that brings its own looks. On a computer it is only its content. */
export function Section({ title, children }: { title: string; children: ReactNode }) {
  const { ref, hidden } = useSection(title)
  return <section ref={ref} hidden={hidden} className="contents [&[hidden]]:hidden"><NoSections>{children}</NoSections></section>
}

/** Where the tabs go on a page whose own choices come first. Without it they stand at the top. */
export function SectionPlace() { return <div ref={useContext(Context)?.place} className="contents" /> }

/** What the bar at the top of a phone calls this page. */
export function PageTitle({ children }: { children: string }) {
  const name = useContext(Context)?.name
  useEffect(() => name?.(children), [name, children])
  return null
}
