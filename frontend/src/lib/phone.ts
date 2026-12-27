import { useSyncExternalStore } from 'react'

const watch = (q: string) => {
  const list = typeof window.matchMedia === 'function' ? window.matchMedia(q) : null
  return () => useSyncExternalStore(f => { list?.addEventListener('change', f); return () => list?.removeEventListener('change', f) }, () => list?.matches ?? false)
}

/** A phone held sideways, which is how the game is meant to be played. The same rule is the `land:` variant in index.css. */
export const useLandscape = watch('(orientation: landscape) and (max-height: 500px) and (pointer: coarse)')

/** Phones, upright or sideways, get their own navigation. Everything else looks as it does on a computer. */
export const usePhone = watch('(max-width: 767px), (orientation: landscape) and (max-height: 500px) and (pointer: coarse)')
