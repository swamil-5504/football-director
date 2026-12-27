import { QueryClientProvider } from '@tanstack/react-query'
import { renderHook } from '@testing-library/react'
import { afterEach, expect, it } from 'vitest'

import { useCaptains } from '@/features/tactics/useCaptains'
import { queryClient } from '@/lib/api'

afterEach(() => queryClient.clear())
const lead = (captains: number[], xi: (number | null)[]) => {
  queryClient.setQueryData(['/careers/1/set-pieces'], { captains }); queryClient.setQueryData(['/careers/1/set-pieces/candidates'], [{ id: 1, captain: 60 }, { id: 2, captain: 80 }, { id: 3, captain: 80 }, { id: 4, captain: 99 }])
  return renderHook(() => useCaptains(1, xi), { wrapper: ({ children }) => <QueryClientProvider client={queryClient}>{children}</QueryClientProvider> }).result.current
}

it('gives the armband to the first named captain in the line-up', () => expect(lead([4, 1], [1, 2, null])).toEqual({ ids: [1, 2], vice: 2, chosen: true }))
it('gives it to the best leader in the line-up when the named captain does not play', () => expect(lead([4], [1, 2, null])).toEqual({ ids: [2, 1], vice: 1, chosen: false }))
it('keeps the named vice-captain, even on the bench', () => expect(lead([1, 4], [1, 2, null])).toEqual({ ids: [1, 2], vice: 4, chosen: true }))
it('falls back to the best leaders in the line-up when nobody is named', () => expect(lead([], [3, 1, 2])).toEqual({ ids: [2, 3, 1], vice: 3, chosen: false }))
