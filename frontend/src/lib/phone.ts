import { useSyncExternalStore } from 'react'

const query = typeof window.matchMedia === 'function' ? window.matchMedia('(max-width: 767px)') : null

/** Screens as narrow as a phone's get their own navigation. Everything wider looks as it does on a computer. */
export const usePhone = () => useSyncExternalStore(f => { query?.addEventListener('change', f); return () => query?.removeEventListener('change', f) }, () => query?.matches ?? false)
