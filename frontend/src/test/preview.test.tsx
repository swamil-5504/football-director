import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Outlet, Route, Routes } from 'react-router'
import { afterEach, expect, it, vi } from 'vitest'

import { Preview } from '@/pages/Preview'

const finding = (text: string, measure: string) => ({ topic: 'Weaknesses', text, measure, confidence: 'HIGH', evidence: 'seen in 6 of 6 matches', high: true, matches: 6 })
const replies: Record<string, unknown> = {
  fixtures: [{ id: 9, homeId: 1, awayId: 2, home: 'Arsenal', away: 'Leeds United', homeCode: 'ARS', awayCode: 'LEE', homePrimary: '#ff0000', homeSecondary: '#ffffff', awayPrimary: '#ffffff', awaySecondary: '#0000ff', homeGoals: null, competition: 'League', stage: 'LEAGUE', round: 7, matchDate: '2026-10-03', matchTime: '15:00', status: 'SCHEDULED' }],
  media: { players: {}, badges: {}, stadiums: {} }, lineup: { starters: [], bench: [], notes: [] }, squad: { players: [] },
  9: { fixture: 9, club: 2, name: 'Leeds United', players: [], form: [], plan: null, preparation: 0,
    report: { matches: 6, latest: null, formation: '4-3-3', suggestions: [], missing: [], findings: [finding('Weak right', 'concededRight'), finding('Weak left', 'concededLeft'), finding('Caught behind', 'throughAgainst')] },
    answers: [{ advice: 'Attack down your left.', move: 'ATTACK_LEFT', doing: false, now: 'Focus play is balanced' }, { advice: 'Attack down your right.', move: 'ATTACK_RIGHT', doing: false, now: 'Focus play is balanced' }, { advice: 'Play in behind.', move: 'RUN_BEHIND', doing: true, now: 'Pass into space is on' }] },
}
afterEach(() => vi.unstubAllGlobals())

it('says how to tackle each habit, whether the team does it, and adds it to the plan', async () => {
  const sent: unknown[] = []
  vi.stubGlobal('fetch', vi.fn((u: string, i?: RequestInit) => { if (i?.method === 'PUT') { sent.push(JSON.parse(String(i.body))); return Promise.resolve(new Response(null, { status: 204 })) } return Promise.resolve(new Response(JSON.stringify(replies[u.split('/').pop()!] ?? {}))) }))
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter initialEntries={['/career/1/preview/9']}><Routes><Route path="/career/:careerId" element={<Outlet context={{ id: 1, clubId: 1, dueFixture: null }} />}><Route path="preview/:fixtureId" element={<Preview />} /></Route></Routes></MemoryRouter></QueryClientProvider>)
  expect(await screen.findByText('Attack down your left.', { exact: false, selector: 'p' })).toBeInTheDocument()
  expect(screen.queryByText(/confidence/i)).toBeNull()
  expect(screen.getAllByText('Your team is not doing this')).toHaveLength(2)
  expect(screen.getByText('Your team already does this')).toBeInTheDocument()
  await userEvent.click(screen.getAllByRole('button', { name: 'Add to plan' })[0])
  expect(screen.getByText('In your plan for this match')).toBeInTheDocument()
  expect(screen.getByRole('button', { name: 'Add to plan' })).toBeDisabled()
  await userEvent.click(screen.getByRole('button', { name: 'Save plan' }))
  await waitFor(() => expect(sent).toEqual([{ moves: ['ATTACK_LEFT'], markPlayer: null }]))
})
