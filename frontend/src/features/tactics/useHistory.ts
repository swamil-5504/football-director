import { useCallback, useState } from 'react'

interface State<T> { past: T[]; now: T; future: T[]; kind?: string }
const LIMIT = 60

/** A value that remembers its earlier versions. Undo and redo are null when there is nothing to go to. */
export function useHistory<T>(first: () => T) {
  const [s, set] = useState<State<T>>(() => ({ past: [], now: first(), future: [] }))
  /** Edits of the same named kind in a row, such as typing a name, are one step. */
  const edit = useCallback((f: (now: T) => T, kind?: string) => set(x => { const now = f(x.now); return now === x.now ? x : { past: kind && kind === x.kind ? x.past : [...x.past.slice(-LIMIT), x.now], now, future: [], kind } }), [])
  /** Adjusts the current version without making a step of it. */
  const settle = useCallback((f: (now: T) => T) => set(x => { const now = f(x.now); return now === x.now ? x : { ...x, now } }), [])
  const reset = useCallback((now: T) => set({ past: [], now, future: [] }), [])
  const undo = useCallback(() => set(x => (x.past.length ? { past: x.past.slice(0, -1), now: x.past[x.past.length - 1], future: [x.now, ...x.future] } : x)), [])
  const redo = useCallback(() => set(x => (x.future.length ? { past: [...x.past, x.now], now: x.future[0], future: x.future.slice(1) } : x)), [])
  return { now: s.now, edit, settle, reset, undo: s.past.length ? undo : null, redo: s.future.length ? redo : null }
}
