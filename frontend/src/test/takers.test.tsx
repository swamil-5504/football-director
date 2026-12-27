import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, expect, it, vi } from 'vitest'

import { Responsibilities } from '@/features/tactics/Takers'
import type { SetPiecePlan, Squad } from '@/types/api'

// The component stores answers in the app's own client, so the test uses that one too.
import { queryClient } from '@/lib/api'

vi.mock('@/components/fixture', () => ({ useClub: () => ({ id: 1 }) }))
afterEach(() => { vi.unstubAllGlobals(); queryClient.clear() })

const squad = { players: [{ id: 1, name: 'Safe Hands', positions: 'GK' }, { id: 2, name: 'Calm Head', positions: 'CB' }, { id: 3, name: 'Sweet Foot', positions: 'AM' }] } as unknown as Squad
function show(xi?: number[]) {
  let plan = { corners: [], freeKicks: [], takers: [99, 3], penaltyTakers: [], freeKickTakers: [], captains: [2] } as unknown as SetPiecePlan
  const sent: unknown[] = [], client: QueryClient = queryClient
  client.setQueryData(['/media'], { players: {}, badges: {}, stadiums: {} }); client.setQueryData(['/careers/1/set-pieces'], plan)
  client.setQueryData(['/careers/1/set-pieces/candidates'], [{ id: 1, captain: 90, penalties: 10, corners: 10, freeKicks: 10 }, { id: 2, captain: 80, penalties: 50, corners: 40, freeKicks: 40 }, { id: 3, captain: 40, penalties: 85, corners: 88, freeKicks: 87 }])
  vi.stubGlobal('fetch', vi.fn(async (_: string, o: RequestInit) => { const x = JSON.parse(String(o.body)); sent.push(x); plan = { ...plan, ...x }; return new Response(JSON.stringify(plan)) }))
  render(<QueryClientProvider client={client}><Responsibilities squad={squad} xi={xi} /></QueryClientProvider>)
  return sent
}
const options = (l: string) => within(screen.getByLabelText(l)).getAllByRole('option').slice(1).map(o => o.textContent)

it('offers the best first and saves only what changed', async () => {
  const u = userEvent.setup(), sent = show()
  expect(options('Add a player: Penalties')).toEqual(['Sweet Foot, 85', 'Calm Head, 50'])
  await u.selectOptions(screen.getByLabelText('Add a player: Penalties'), '3'); await waitFor(() => expect(sent).toEqual([{ penaltyTakers: [3] }]))
  expect(options('Add a player: Captain')).toEqual(['Safe Hands, 90', 'Sweet Foot, 40'])
  await u.selectOptions(screen.getByLabelText('Add a player: Captain'), '1'); await waitFor(() => expect(sent.at(-1)).toEqual({ captains: [2, 1] }))
  await u.click(await screen.findByRole('button', { name: 'Move Safe Hands up' })); await waitFor(() => expect(sent.at(-1)).toEqual({ captains: [1, 2] }))
})

it('forgets players who have left', async () => {
  const u = userEvent.setup(), sent = show()
  expect(screen.queryByText('No longer at the club')).toBeNull()
  await u.selectOptions(screen.getByLabelText('Add a player: Corners'), '2'); await waitFor(() => expect(sent).toEqual([{ takers: [3, 2] }]))
})

it('says who steps in when the captain does not start', async () => {
  show([1, 3]); expect(await screen.findByText(/Calm Head is not in the starting 11/)).toHaveTextContent('Safe Hands does it instead')
})
it('says nothing when the captain starts', () => { show([1, 2, 3]); expect(screen.queryByText(/is not in the starting 11/)).toBeNull() })
