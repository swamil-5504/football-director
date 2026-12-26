import { useLayoutEffect } from 'react'

export type Night = 'champions' | 'europa' | 'conference' | 'cup'
const EUROPE: Record<string, Night> = { 'Champions League': 'champions', 'Europa League': 'europa', 'Conference League': 'conference' }

/** The look of a competition, or undefined for league football. The colours are in index.css under data-night. */
export const nightOf = (f?: { competition: string; competitionType: string } | null): Night | undefined => (!f ? undefined : f.competitionType === 'CUP' ? 'cup' : f.competitionType === 'EUROPE' ? (Object.entries(EUROPE).find(([k]) => f.competition.includes(k))?.[1] ?? 'europa') : undefined)

/** Dresses the whole screen, dialogs included, while the calling page is open. */
export function useNight(night?: Night) {
  useLayoutEffect(() => {
    const root = document.documentElement
    if (night) root.dataset.night = night
    return () => { delete root.dataset.night }
  }, [night])
}
