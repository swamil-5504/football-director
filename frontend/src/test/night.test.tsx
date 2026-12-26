import { render } from '@testing-library/react'
import { expect, it } from 'vitest'

import { nightOf, useNight, type Night } from '@/lib/night'

function Page({ n }: { n?: Night }) { useNight(n); return null }

it('every competition has its own look, and league football the normal one', () => {
  const of = (competition: string, competitionType: string) => nightOf({ competition, competitionType })
  expect([of('UEFA Champions League', 'EUROPE'), of('UEFA Europa League', 'EUROPE'), of('UEFA Conference League', 'EUROPE'), of('FA Cup', 'CUP'), of('Premier League', 'LEAGUE')]).toEqual(['champions', 'europa', 'conference', 'cup', undefined])
})

it('the look goes away with the page', () => {
  const r = render(<Page n="champions" />); expect(document.documentElement.dataset.night).toBe('champions')
  r.rerender(<Page n="cup" />); expect(document.documentElement.dataset.night).toBe('cup')
  r.unmount(); expect(document.documentElement.dataset.night).toBeUndefined()
})
