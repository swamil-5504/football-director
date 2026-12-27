import { QueryClientProvider } from '@tanstack/react-query'
import { cleanup, render, screen, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, it, vi } from 'vitest'

import { queryClient } from '@/lib/api'
import { Season } from '@/pages/Season'

vi.mock('@/components/fixture', () => ({ useClub: () => ({ id: 1, clubId: 6, club: 'My club', primaryColor: '#111111' }) }))
afterEach(() => { cleanup(); vi.unstubAllGlobals(); queryClient.clear() })

const honour = (seasonId: number, competition: string, type: string, winnerId: number | null, points: number | null = null) => ({ seasonId, competitionId: seasonId, competition, type, country: 'England', winnerId, winner: winnerId && `Club ${winnerId}`, code: 'AAA', primaryColor: '#111111', secondaryColor: '#ffffff', points })
const show = (honours: object[], over = true) => {
  vi.stubGlobal('fetch', vi.fn(async (u: string) => new Response(JSON.stringify(u.endsWith('/season-review') ? { label: '2026/27', nextLabel: '2027/28', over, league: null, honours, cups: [], players: [] } : { players: {}, badges: {}, stadiums: {} }))))
  render(<QueryClientProvider client={queryClient}><MemoryRouter><Season /></MemoryRouter></QueryClientProvider>)
}

it('celebrates only the trophies the club won itself', async () => {
  show([honour(1, 'Champions League', 'EUROPE', 6), honour(2, 'Premier League', 'LEAGUE', 6, 91), honour(3, 'FA Cup', 'CUP', 9), honour(4, 'EFL Cup', 'CUP', null)])
  const banner = within(await screen.findByRole('region', { name: '2 trophies won' }))
  expect(banner.getAllByRole('listitem')).toHaveLength(2)
  expect(banner.getByRole('link', { name: 'Champions League' })).toBeInTheDocument(); expect(banner.getByText('Champions with 91 points')).toBeInTheDocument()
  expect(banner.queryByText('FA Cup')).toBeNull()
})

it('says so when a finished season brought no trophy, and stays quiet before that', async () => {
  show([honour(3, 'FA Cup', 'CUP', 9)]); expect(await screen.findByText('No trophies this season.')).toBeInTheDocument()
  cleanup(); queryClient.clear()
  show([honour(3, 'FA Cup', 'CUP', null)], false); expect(await screen.findByText('Season 2026/27 so far')).toBeInTheDocument(); expect(screen.queryByText('No trophies this season.')).toBeNull()
})
