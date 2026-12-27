import { QueryClientProvider } from '@tanstack/react-query'
import { cleanup, render, screen, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, it, vi } from 'vitest'

import { trophyLooks } from '@/features/trophies/TrophyModel'
import { queryClient } from '@/lib/api'
import CareerPage from '@/pages/Career'
import Trophies from '@/pages/Trophies'

vi.mock('@/components/fixture', () => ({ useClub: () => ({ id: 1, clubId: 6, club: 'My club', managerName: 'Sam Example' }) }))
afterEach(() => { cleanup(); vi.unstubAllGlobals(); queryClient.clear() })

const show = (page: React.ReactNode, answers: Record<string, unknown>) => {
  vi.stubGlobal('fetch', vi.fn(async (u: string) => new Response(JSON.stringify(Object.entries(answers).find(([k]) => u.endsWith(k))?.[1] ?? { players: {}, badges: {}, stadiums: {} }))))
  render(<QueryClientProvider client={queryClient}><MemoryRouter>{page}</MemoryRouter></QueryClientProvider>)
}
const won = (seasonId: number, code: string, competition: string, type: string, club = 'My club') => ({ seasonId, seasonYear: 2029, competitionId: seasonId, code, competition, type, tier: 1, country: 'England', clubId: 6, club, wonOn: '2030-05-26', points: null })

it('stands every trophy on a table, five to a table, with the club it was won with', async () => {
  show(<Trophies />, { '/trophies': [won(1, 'UCL', 'Champions League', 'EUROPE'), won(2, 'ENG1', 'Premier League', 'LEAGUE'), won(3, 'ENGCUP', 'FA Cup', 'CUP', 'Old club'), won(4, 'ENGCUP', 'FA Cup', 'CUP'), won(5, 'GER1', 'Bundesliga', 'LEAGUE'), won(6, 'XYZ1', 'Unknown League', 'LEAGUE')] })
  expect(await screen.findByText('Sam Example has won 3 league titles, 2 domestic cups, 1 European trophy.')).toBeInTheDocument()
  expect(screen.getAllByRole('img')).toHaveLength(6); expect(screen.getByRole('img', { name: trophyLooks('UCL') })).toBeInTheDocument()
  const lists = screen.getAllByRole('list'); expect(lists).toHaveLength(4)
  expect(within(lists[1]).getAllByRole('listitem')).toHaveLength(5); expect(within(lists[1]).getAllByText('2029/30')).toHaveLength(5); expect(within(lists[1]).getByText('Old club')).toBeInTheDocument()
})

it('invites a manager without trophies to win one', async () => { show(<Trophies />, { '/trophies': [] }); expect(await screen.findByText(/The table is empty/)).toBeInTheDocument(); expect(screen.queryByRole('img')).toBeNull() })

it('draws the famous trophies differently', () => { expect(new Set(['UCL', 'UEL', 'UECL', 'ENG1', 'ENGCUP', 'ESP1', 'ESPCUP', 'ITA1', 'ITACUP', 'GER1', 'GERCUP', 'FRA1', 'FRACUP'].map(trophyLooks)).size).toBe(13) })

it('shows a final warning and what the board said at each review', async () => {
  show(<CareerPage />, { '/portal': { standing: { played: 14 } }, '/job': { reputation: 70, board: 'In danger', expected: 6, position: 18, club: { ambition: .5, youth: .5, patience: .5, recruitment: 'VALUE', money: 'SOLID' }, since: '2026-07-01', rivals: [], finalWarning: '2026-11-16', reviews: [{ day: '2026-11-16', verdict: 'FINAL_WARNING', position: 18, expected: 6, form: 'LLLDL', club: 'My club' }, { day: '2026-10-19', verdict: 'CONCERNED', position: 14, expected: 6, form: 'WLLDL', club: 'My club' }] } })
  expect(await screen.findByRole('alert')).toHaveTextContent('Final warning. The board warned you on 16 Nov 2026.')
  const rows = within(screen.getByRole('table')).getAllByRole('row'); expect(rows).toHaveLength(3)
  expect(within(rows[1]).getByText('Final warning')).toBeInTheDocument(); expect(within(rows[2]).getByText('Concerned')).toBeInTheDocument()
})
