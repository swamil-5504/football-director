import { QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, it, vi } from 'vitest'

import { HomeTable } from '@/features/HomeTable'
import { queryClient } from '@/lib/api'
import type { Portal } from '@/types/api'

vi.mock('@/components/fixture', () => ({ useClub: () => ({ id: 1, clubId: 6 }) }))
afterEach(() => { vi.unstubAllGlobals(); queryClient.clear() })

const match = (id: number, competitionType: string, competition: string, seasonId: number) => ({ id, competitionType, competition, seasonId, competitionId: seasonId })
const league = match(1, 'LEAGUE', 'Premier League', 10), night = match(2, 'EUROPE', 'Champions League', 30), cup = match(3, 'CUP', 'FA Cup', 5)
const portal = (...upcoming: object[]) => ({ upcoming, recent: [], standing: { position: 5, clubs: 20, played: 4, competition: 'Premier League' }, table: [{ position: 5, clubId: 6, name: 'My club', code: 'MUN', primaryColor: '#111111', secondaryColor: '#ffffff', played: 4, goalDifference: 3, officialPoints: 9, form: 'WWLW' }] }) as unknown as Portal
const table = { zones: [{ from: 1, to: 8, kind: 'KNOCKOUT' }], rows: [{ position: 1, clubId: 9, club: 'Real Madrid', code: 'RMA', primary: '#111111', secondary: '#ffffff', played: 1, goalDifference: 2, points: 3, form: { lastFive: ['W'] }, zone: 'KNOCKOUT' }] }
const ui = (p: Portal) => <QueryClientProvider client={queryClient}><MemoryRouter><HomeTable p={p} base="/career/1" /></MemoryRouter></QueryClientProvider>
const show = (p: Portal) => { vi.stubGlobal('fetch', vi.fn(async (u: string) => new Response(JSON.stringify(u.endsWith('/seasons/30/table') ? table : { players: {}, badges: {}, stadiums: {} })))); return render(ui(p)) }

it('shows the European table before a European match, and the league again afterwards', async () => {
  const view = show(portal(night, league))
  expect(await screen.findByText('Real Madrid')).toBeInTheDocument()
  await userEvent.click(screen.getByRole('radio', { name: 'Premier League' }))
  expect(screen.getByText('My club')).toBeInTheDocument()
  view.rerender(ui(portal(league, { ...night, id: 7 }))); expect(screen.getByText('My club')).toBeInTheDocument()
  view.rerender(ui(portal({ ...night, id: 7 }, league))); expect(await screen.findByText('Real Madrid')).toBeInTheDocument()
})

it('keeps the league table before a cup match, which has none', () => {
  show(portal(cup, league)); expect(screen.getByText('My club')).toBeInTheDocument(); expect(screen.queryByRole('radiogroup')).toBeNull()
})
