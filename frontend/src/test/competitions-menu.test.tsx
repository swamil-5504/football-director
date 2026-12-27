import { QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, expect, it, vi } from 'vitest'

import { queryClient } from '@/lib/api'
import { Competitions } from '@/pages/Competitions'

vi.mock('@/components/fixture', async o => ({ ...(await o<object>()), useClub: () => ({ id: 1, clubId: 6 }) }))
afterEach(() => { vi.unstubAllGlobals(); queryClient.clear() })

const k = (id: number, code: string, name: string, country: string, type: string, mine = false) => ({ id, code, name, country, type, tier: 1, seasonId: id, status: 'ACTIVE', currentMatchday: 0, winner: null, matchdays: 8, mine })
const list = [k(7, 'ESP1', 'La Liga', 'Spain', 'LEAGUE'), k(1, 'ENG1', 'Premier League', 'England', 'LEAGUE', true), k(5, 'ENGCUP', 'FA Cup', 'England', 'CUP', true), k(32, 'UECL', 'Conference League', 'Europe', 'EUROPE'), k(31, 'UEL', 'Europa League', 'Europe', 'EUROPE'), k(30, 'UCL', 'Champions League', 'Europe', 'EUROPE', true)]

it('the European cups are one click away, whoever plays in them', async () => {
  vi.stubGlobal('fetch', vi.fn(async (u: string) => new Response(JSON.stringify(u.includes('/competitions?') ? list : u.endsWith('/table') ? { rows: [], zones: [], tieBreakers: [], adjustments: [], reserveSides: [], pointsRule: [3, 1, 0] } : []))))
  render(<QueryClientProvider client={queryClient}><MemoryRouter initialEntries={['/career/1/competitions']}><Routes><Route path="/career/:careerId/competitions/:competitionId?" element={<Competitions />} /></Routes></MemoryRouter></QueryClientProvider>)
  const near = await screen.findByRole('radiogroup', { name: 'Competition' })
  expect(within(near).getAllByRole('radio').map(x => x.textContent)).toEqual(['Premier League', 'FA Cup', 'Champions League', 'Europa League', 'Conference League'])
  await userEvent.click(within(near).getByRole('radio', { name: /Champions League/ }))
  await waitFor(() => expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Champions League'))
  await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Other competitions' }), 'La Liga')
  await waitFor(() => expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('La Liga'))
})
