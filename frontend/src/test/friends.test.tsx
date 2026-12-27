import { QueryClientProvider } from '@tanstack/react-query'
import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, it, vi } from 'vitest'

import { queryClient } from '@/lib/api'
import { Friends } from '@/pages/Friends'

vi.mock('@/components/fixture', () => ({ useClub: () => ({ id: 1, clubId: 1, places: 3 }) }))
afterEach(() => { vi.unstubAllGlobals(); queryClient.clear(); localStorage.clear() })
const club = (id: number, name: string, takenBy: string | null = null) => ({ id, name, code: 'ABC', country: 'England', league: 'Premier League', leagueId: 1, takenBy, primaryColor: '#112233', secondaryColor: '#ffffff', stadium: null, capacity: 1, founded: 1900, tier: 1, players: 25, leagueRank: 2 })

function show(addresses: string[], places = 3) {
  const clubs = [club(1, 'Arsenal', 'Host'), club(2, 'Everton'), club(3, 'Fulham')], table = { places, code: 'GOOD', league: null, today: '2026-08-01', addresses, friends: [{ clubId: 1, club: 'Arsenal', code: 'ARS', manager: 'Host', host: true, you: true, today: '2026-08-01', simulating: false, away: false, matchToday: false }] }
  queryClient.setQueryData(['/media'], { players: {}, badges: {}, stadiums: {} })
  vi.stubGlobal('fetch', vi.fn(async (u: string, o?: RequestInit) => { if (o?.method === 'PUT') table.places = (JSON.parse(String(o.body)) as { places: number }).places; return new Response(JSON.stringify(u.includes('/careers/1/friends') ? table : u.endsWith('/api/clubs') ? clubs : { host: 'Host', places: 3, joined: 1, clubs })) }))
  return render(<QueryClientProvider client={queryClient}><MemoryRouter><Friends /></MemoryRouter></QueryClientProvider>)
}

it('the host chooses a club for a friend and copies a link to it', async () => {
  const u = userEvent.setup(), view = show(['http://172.20.0.1:8080', 'http://192.168.1.20:8080'])
  const free = await screen.findAllByRole('button', { name: /Choose a club for your friend/ }); expect(free).toHaveLength(2); await vi.waitFor(() => expect(free[0]).toBeEnabled())
  await u.click(free[0]); await u.click(await screen.findByRole('button', { name: /Everton/ })); await u.click(screen.getByRole('button', { name: 'Give them Everton' }))
  expect(await screen.findByText('http://192.168.1.20:8080/join?code=GOOD&club=2')).toBeInTheDocument()
  await u.click(screen.getByRole('button', { name: 'Copy link' })); expect(await navigator.clipboard.readText()).toBe('http://192.168.1.20:8080/join?code=GOOD&club=2')
  await u.click(screen.getByRole('button', { name: /Choose a club for your friend/ })); expect(within(await screen.findByRole('dialog')).getByRole('button', { name: /Everton/ })).toBeDisabled()
  view.unmount(); show(['http://192.168.1.20:8080']); expect(await screen.findByText('http://192.168.1.20:8080/join?code=GOOD&club=2')).toBeInTheDocument()
})

it('says how to start the game when links cannot work', async () => { show([]); expect(await screen.findByRole('note')).toHaveTextContent('friends.ps1') })

it('a career begun alone can take a friend later, or go on alone', async () => {
  const u = userEvent.setup(); show(['http://192.168.1.20:8080'], 1)
  await u.click(await screen.findByRole('button', { name: /Invite a friend/ }))
  expect(await screen.findByRole('button', { name: /Choose a club for your friend/ })).toBeInTheDocument()
  await u.click(screen.getByRole('button', { name: 'Play on alone for now' })); expect(await screen.findByText(/You play alone at the moment/)).toBeInTheDocument()
})
