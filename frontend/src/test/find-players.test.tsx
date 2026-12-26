import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, it, vi } from 'vitest'

import { FindPlayers } from '@/features/market/FindPlayers'
import type { Market } from '@/types/api'

vi.mock('@/components/fixture', () => ({ useClub: () => ({ id: 1, clubId: 9, club: 'Ours', today: '2026-08-01' }) }))
afterEach(() => vi.unstubAllGlobals())

const market = { windowOpen: true, transferBudget: 12_340_000, wageBudget: 100_000, wages: 60_000, deals: [] } as unknown as Market
function show(at = '/') {
  const asked: URLSearchParams[] = []
  vi.stubGlobal('fetch', vi.fn(async (u: string) => { asked.push(new URL(u, 'http://x').searchParams); return new Response('[]') }))
  const c = new QueryClient({ defaultOptions: { queries: { staleTime: Infinity, retry: false } } })
  c.setQueryData(['/meta'], { positionLines: { GK: 'GK', CB: 'CENTRE_DEF', LB: 'WIDE_DEF', ST: 'STRIKER' } })
  render(<QueryClientProvider client={c}><MemoryRouter initialEntries={[at]}><FindPlayers m={market} /></MemoryRouter></QueryClientProvider>)
  return () => Object.fromEntries(asked.at(-1) ?? [])
}

it('searches while typing, in the units the user sees', async () => {
  const u = userEvent.setup(), last = show()
  await u.type(screen.getByLabelText('Search players'), 'mbappe'); await u.click(screen.getByRole('button', { name: 'Defenders' })); await u.click(screen.getByRole('button', { name: 'LB' }))
  await u.type(screen.getByLabelText('Value up to, in millions'), '1.5'); await u.type(screen.getByLabelText('Weekly wage up to, in thousands'), '20')
  await u.selectOptions(screen.getByLabelText('Contract ends'), '12'); await u.click(screen.getByRole('radio', { name: 'For loan' })); await u.selectOptions(screen.getByLabelText('Sort'), 'CHEAPEST')
  await waitFor(() => expect(last()).toEqual({ text: 'mbappe', position: 'CB', maxValue: '1500000', maxWage: '20000', contractBefore: '2027-08-01', on: 'LOAN', order: 'CHEAPEST' }))
  await u.click(screen.getByRole('button', { name: 'Remove filter: CB' })); await waitFor(() => expect(last()).not.toHaveProperty('position'))
  await u.click(screen.getByRole('button', { name: 'Clear all' })); await waitFor(() => expect(last()).toEqual({ order: 'CHEAPEST' }))
})

it('restores the filters from the address and offers what the club can afford', async () => {
  const u = userEvent.setup(), last = show('/?tab=Find+players&position=GK&minAge=18&available=FREE')
  await waitFor(() => expect(last()).toEqual({ position: 'GK', minAge: '18', free: 'true' })); expect(screen.getByLabelText('Age from')).toHaveValue(18)
  await u.click(screen.getByRole('button', { name: 'Within budget' })); await waitFor(() => expect(last()).toEqual({ position: 'GK', maxValue: '12300000', maxWage: '40000' }))
})
