import { QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, it, vi } from 'vitest'

import { queryClient } from '@/lib/api'
import { Join } from '@/pages/Join'

afterEach(() => { vi.unstubAllGlobals(); queryClient.clear() })
const club = (id: number, name: string, country: string, league: string, takenBy: string | null = null) => ({ id, name, code: 'ABC', country, league, takenBy, primaryColor: '#112233', secondaryColor: '#ffffff', stadium: 'Ground', capacity: 1, founded: 1900, tier: 1, players: 25, leagueRank: 2 })

function show(at: string, join: () => Response = () => new Response(JSON.stringify({ careerId: 1, club: 'Atlético' }))) {
  const sent: unknown[] = [], clubs = [club(1, 'Arsenal', 'England', 'Premier League', 'Host'), club(2, 'Everton', 'England', 'Premier League'), club(3, 'Atlético', 'Spain', 'La Liga')]
  queryClient.setQueryData(['/media'], { players: {}, badges: {}, stadiums: {} }); queryClient.setQueryData(['/meta'], { styles: [{ id: 'BALANCED', label: 'Balanced' }] })
  vi.stubGlobal('fetch', vi.fn(async (u: string, o: RequestInit) => {
    if (u.endsWith('/friends/join')) { sent.push(JSON.parse(String(o.body))); return join() }
    return u.endsWith('code=GOOD') ? new Response(JSON.stringify({ host: 'Host', places: 2, joined: 1, clubs })) : new Response(JSON.stringify({ detail: 'A career with this code was not found' }), { status: 404 })
  }))
  render(<QueryClientProvider client={queryClient}><MemoryRouter initialEntries={[at]}><Join /></MemoryRouter></QueryClientProvider>)
  return { sent, clubs }
}

it('a friend chooses the club after entering the code', async () => {
  const u = userEvent.setup(), { sent } = show('/join')
  await u.type(screen.getByLabelText('Code from your host'), 'BAD'); await u.click(screen.getByRole('button', { name: 'Choose my club' })); expect(await screen.findByRole('alert')).toHaveTextContent('not found')
  await u.clear(screen.getByLabelText('Code from your host')); await u.type(screen.getByLabelText('Code from your host'), 'GOOD'); await u.click(screen.getByRole('button', { name: 'Choose my club' }))
  expect(await screen.findByRole('button', { name: /Arsenal/ })).toBeDisabled(); expect(screen.getByText('Managed by Host')).toBeInTheDocument(); expect(screen.getByRole('button', { name: 'Choose a club first' })).toBeDisabled()
  await u.type(screen.getByLabelText('Find a club'), 'atletico'); await u.click(screen.getByRole('button', { name: /Atlético/ }))
  await u.type(screen.getByLabelText('Your name'), 'Ana'); await u.type(screen.getByLabelText('Nationality'), 'Spain'); await u.click(screen.getByRole('button', { name: 'Manage Atlético' }))
  await waitFor(() => expect(sent).toEqual([{ code: 'GOOD', manager: 'Ana', nationality: 'Spain', style: 'BALANCED', clubId: 3 }]))
})

it('a link with the code goes straight to the clubs, and a club taken meanwhile is let go', async () => {
  const u = userEvent.setup(), x = show('/join?code=GOOD', () => { x.clubs[1].takenBy = 'Ben'; return new Response(JSON.stringify({ detail: 'Someone else manages that club' }), { status: 409 }) })
  await u.click(await screen.findByRole('button', { name: /Everton/ })); await u.type(screen.getByLabelText('Your name'), 'Ana'); await u.type(screen.getByLabelText('Nationality'), 'Spain')
  await u.click(screen.getByRole('button', { name: 'Manage Everton' }))
  expect(await screen.findByText('Managed by Ben')).toBeInTheDocument(); expect(await screen.findByRole('button', { name: 'Choose a club first' })).toBeDisabled()
})

it('a personal link names the club the host chose', async () => {
  const u = userEvent.setup(), { sent } = show('/join?code=GOOD&club=2')
  expect(await screen.findByText('Host has chosen your club')).toBeInTheDocument(); expect(screen.queryByLabelText('Clubs')).toBeNull()
  await u.type(screen.getByLabelText('Your name'), 'Ana'); await u.type(screen.getByLabelText('Nationality'), 'Spain'); await u.click(screen.getByRole('button', { name: 'Manage Everton' }))
  await waitFor(() => expect(sent).toMatchObject([{ code: 'GOOD', clubId: 2 }]))
})

it('a link to a club that is taken lets the friend choose another', async () => {
  show('/join?code=GOOD&club=1'); expect(await screen.findByText(/Host manages Arsenal already/)).toBeInTheDocument(); expect(screen.getByLabelText('Clubs')).toBeInTheDocument()
})
