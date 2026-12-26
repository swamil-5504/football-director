import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { expect, it, vi } from 'vitest'

import { TransferList } from '@/features/market/TransferList'
import type { Market, MarketPerson } from '@/types/api'

vi.mock('@/components/fixture', () => ({ useClub: () => ({ id: 1, clubId: 9, club: 'Ours', today: '2026-08-01' }) }))

const person = (id: number, name: string, positions: string, ability: number, value: number, listed: string): MarketPerson => ({ id, name, positions, ability, value, listed, age: 20 + id, nationality: 'Spain', clubId: 2, club: 'Theirs', potential: ability, wage: 1000, contractUntil: '2028-06-30', abilityRange: { low: ability - 3, high: ability + 3 }, potentialRange: { low: ability - 5, high: ability + 5 }, knowledge: .4 })
const market = { windowOpen: true, transferBudget: 10e6, deals: [{ buying: true, stage: 'OFFER', player: { id: 3 } }] } as unknown as Market
function show() {
  const c = new QueryClient({ defaultOptions: { queries: { staleTime: Infinity, retry: false } } })
  c.setQueryData(['/media'], { players: {}, badges: {}, stadiums: {} }); c.setQueryData(['/clubs'], [])
  c.setQueryData(['/meta'], { positionLines: { GK: 'GK', ST: 'STRIKER', CB: 'CENTRE_DEF' } })
  c.setQueryData(['/careers/1/market/players?listed=true'], [person(1, 'José Keeper', 'GK', 60, 1e6, 'LOAN'), person(2, 'Dear Striker', 'ST', 80, 50e6, 'SALE'), person(3, 'Cheap Back', 'CB', 70, 5e6, 'SALE')])
  c.setQueryData(['/careers/1/squad'], { players: [{ ...person(5, 'Own Man', 'ST', 65, 2e6, 'SALE'), parentId: null }, { ...person(6, 'Kept Man', 'ST', 65, 2e6, 'NO'), parentId: null }] })
  render(<QueryClientProvider client={c}><MemoryRouter><TransferList m={market} /></MemoryRouter></QueryClientProvider>)
}
const names = () => within(screen.getByRole('list', { name: 'Listed players' })).getAllByRole('listitem').map(l => within(l).getAllByRole('link')[0].textContent)

it('the transfer list filters, sorts and marks players already in talks', async () => {
  const u = userEvent.setup(); show()
  expect(names()).toEqual(['Dear Striker', 'Cheap Back', 'José Keeper'])
  expect(screen.getByText('77–83')).toBeInTheDocument()
  expect(screen.getByText('In talks')).toBeInTheDocument(); expect(screen.queryByRole('button', { name: 'Approach Cheap Back' })).toBeNull()
  await u.click(screen.getByLabelText('Within budget')); expect(names()).toEqual(['Cheap Back', 'José Keeper'])
  await u.selectOptions(screen.getByLabelText('Sort'), 'cheap'); expect(names()).toEqual(['José Keeper', 'Cheap Back'])
  await u.click(screen.getByRole('radio', { name: 'Defenders' })); expect(names()).toEqual(['Cheap Back'])
  await u.click(screen.getByRole('radio', { name: 'All', checked: false })); await u.type(screen.getByLabelText('Search the list'), 'jose'); expect(names()).toEqual(['José Keeper'])
  await u.click(screen.getByRole('radio', { name: 'For sale' })); expect(screen.getByText(/No listed player fits/)).toBeInTheDocument()
})

it('your own listed players can be taken off the list', async () => {
  const u = userEvent.setup(); show()
  await u.click(screen.getByRole('radio', { name: 'Your players (1)' }))
  expect(names()).toEqual(['Own Man']); expect(screen.getByRole('button', { name: 'Take Own Man off the list' })).toBeEnabled()
})
