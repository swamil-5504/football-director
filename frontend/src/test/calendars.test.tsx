import { QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, expect, it, vi } from 'vitest'

import { Shell } from '@/layouts/Shell'
import { queryClient } from '@/lib/api'

afterEach(() => { vi.unstubAllGlobals(); queryClient.clear() })

const base = { id: 1, places: 2, clubId: 10, club: 'Home FC', code: 'HOM', managerName: 'Me', primaryColor: '#112233', secondaryColor: '#ffffff', seasonLabel: '2026/27', liveFixture: null, seasonOver: false, dismissed: null }
const friend = (clubId: number, manager: string, you: boolean, today: string) => ({ clubId, club: manager, code: 'ABC', manager, host: you, you, today, simulating: false, away: false, matchToday: false })

function show(career: object, friendDay: string) {
  const sent: string[] = []
  vi.stubGlobal('fetch', vi.fn(async (u: string, o?: RequestInit) => {
    if (u.endsWith('/advance')) { sent.push((JSON.parse(String(o!.body)) as { step: string }).step); return new Response(JSON.stringify({ today: '2026-09-06', days: 1, matchesPlayed: 0, userFixture: null, newSeason: false, seasonOver: false, more: false, waitingFor: [], why: null })) }
    if (u.endsWith('/friends')) return new Response(JSON.stringify({ places: 2, code: 'X', league: null, today: '2026-09-05', addresses: [], friends: [friend(10, 'Me', true, '2026-09-05'), friend(20, 'Kim', false, friendDay)] }))
    if (u.endsWith('/media')) return new Response(JSON.stringify({ players: {}, badges: {}, stadiums: {} }))
    return new Response(JSON.stringify({ ...base, today: '2026-09-05', dueFixture: null, ...career }))
  }))
  render(<QueryClientProvider client={queryClient}><MemoryRouter initialEntries={['/career/1']}><Routes><Route path="/career/:careerId" element={<Shell />} /></Routes></MemoryRouter></QueryClientProvider>)
  return sent
}

it('one day is one click, and nobody waits for a friend who is on an earlier day', async () => {
  const sent = show({}, '2026-08-20'), u = userEvent.setup()
  expect(await screen.findByText(/^Thu,? 20 Aug/)).toBeInTheDocument()
  expect(screen.queryByText(/You meet/)).toBeNull()
  await u.click(screen.getByRole('button', { name: 'One day' }))
  await waitFor(() => expect(sent).toEqual(['DAY']))
})

const meeting = { dueFixture: { id: 5, homeId: 10, awayId: 20, home: 'Home FC', away: 'Kim FC', matchDate: '2026-09-05' } }

it('says so when the friend you meet is not there yet', async () => {
  show(meeting, '2026-08-20')
  expect(await screen.findByText(/You meet Kim today/)).toBeInTheDocument()
  expect(screen.getByRole('button', { name: 'Prepare for Kim FC' })).toBeInTheDocument()
})

it('the match can be played once the friend is there', async () => {
  show(meeting, '2026-09-05')
  expect(await screen.findByText('Kim')).toBeInTheDocument()
  expect(screen.getByRole('button', { name: 'Play Kim FC' })).toBeInTheDocument()
  expect(screen.queryByText(/You meet/)).toBeNull()
})
