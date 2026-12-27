import { QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, it, vi } from 'vitest'

import { queryClient } from '@/lib/api'
import Transfers from '@/pages/Transfers'

const club = vi.hoisted(() => ({ id: 1, clubId: 10, club: 'Home FC', places: 2, today: '2026-08-01' }))
vi.mock('@/components/fixture', () => ({ useClub: () => club }))
afterEach(() => { vi.unstubAllGlobals(); queryClient.clear(); club.places = 2 })

const person = (id: number, name: string, clubId: number, on: string) => ({ id, name, clubId, club: on, age: 24, positions: 'CM', nationality: 'Spain', ability: 70, potential: 75, wage: 1000, value: 1e6, contractUntil: '2028-06-30', listed: 'NO', abilityRange: { low: 68, high: 72 }, potentialRange: { low: 72, high: 78 }, knowledge: 1 })
const answers: Record<string, unknown> = {
  '/market': { windowOpen: true, windowDays: 30, balance: 1, transferBudget: 1e7, wageBudget: 1e5, wages: 1, loans: [], rumours: [], deals: [{ id: 5, player: person(3, 'Own Man', 10, 'Home FC'), buying: false, kind: 'TRANSFER', stage: 'OFFER', other: 'Ana FC', offer: { fee: 2e6, instalments: 0, addOn: 0, addOnMatches: 0, sellOn: 0 }, loan: null, reason: '' }] },
  '/friends': { places: 2, code: 'X', today: '2026-08-01', addresses: [], friends: [{ clubId: 10, club: 'Home FC', manager: 'Me', you: true }, { clubId: 20, club: 'Ana FC', manager: 'Ana', you: false }] },
  '/market/players?text=Ana%20FC': [person(1, 'Ana Star', 20, 'Ana FC'), person(2, 'Namesake', 30, 'Ana FC Reserves')], '/squad': { players: [] },
}
const show = () => {
  queryClient.setQueryData(['/media'], { players: {}, badges: {}, stadiums: {} })
  vi.stubGlobal('fetch', vi.fn(async (u: string) => new Response(JSON.stringify(answers[u.replace('/api/careers/1', '')] ?? []))))
  render(<QueryClientProvider client={queryClient}><MemoryRouter><Transfers /></MemoryRouter></QueryClientProvider>)
}

it('names the friend behind an offer and lists only that friend\'s players', async () => {
  show()
  expect(await screen.findByText('(Ana)')).toBeInTheDocument()
  await userEvent.click(screen.getByRole('radio', { name: 'Friends' }))
  expect(await screen.findByRole('button', { name: 'Make an offer for Ana Star' })).toBeEnabled()
  expect(screen.queryByText('Namesake')).toBeNull()
})

it('has no friends tab in a career for one', async () => {
  club.places = 1; show()
  expect(await screen.findByRole('radio', { name: 'Find players' })).toBeInTheDocument()
  expect(screen.queryByRole('radio', { name: 'Friends' })).toBeNull()
})
