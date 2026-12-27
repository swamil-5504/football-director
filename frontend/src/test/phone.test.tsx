import { QueryClientProvider } from '@tanstack/react-query'
import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { Home, Play, Shield, Trophy, Users, CalendarDays, FastForward } from 'lucide-react'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, it, vi } from 'vitest'

import { Connect } from '@/features/Connect'
import { PhoneFrame } from '@/layouts/PhoneFrame'
import { queryClient } from '@/lib/api'
import { answers, server, tidy } from '@/lib/server'
import type { Career } from '@/types/api'

afterEach(() => { vi.unstubAllGlobals(); queryClient.clear(); localStorage.clear() })

it('understands how people type an address', () => {
  expect(tidy('192.168.1.20')).toBe('http://192.168.1.20:8080')
  expect(tidy(' http://192.168.1.20:8080/ ')).toBe('http://192.168.1.20:8080')
  expect(tidy('192.168.1.20:9000')).toBe('http://192.168.1.20:9000')
  expect(tidy('mypc.local')).toBe('http://mypc.local:8080')
  expect(tidy('play.example.com')).toBe('https://play.example.com')
  expect(tidy('')).toBeNull()
  expect(tidy('not an address')).toBeNull()
})

it('only accepts an address where the game answers', async () => {
  vi.stubGlobal('fetch', vi.fn(async () => new Response('<html>a router</html>')))
  expect(await answers('http://192.168.1.1:8080')).toBe(false)
  const done = vi.fn(), u = userEvent.setup()
  render(<QueryClientProvider client={queryClient}><Connect onDone={done} /></QueryClientProvider>)
  await u.type(screen.getByLabelText('Address of the game'), '192.168.1.1'); await u.click(screen.getByRole('button', { name: 'Connect' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('No game found at 192.168.1.1:8080')
  expect(done).not.toHaveBeenCalled()
  vi.stubGlobal('fetch', vi.fn(async () => new Response(JSON.stringify({ formations: [] }))))
  await u.click(screen.getByRole('button', { name: 'Connect' }))
  await vi.waitFor(() => expect(done).toHaveBeenCalled())
  expect(server()).toBe('http://192.168.1.1:8080')
})

it('has every page of the menu within two taps, and the next step at the top', async () => {
  queryClient.setQueryData(['/media'], { players: {}, badges: {}, stadiums: {} })
  const go = vi.fn(), season = vi.fn(), u = userEvent.setup(), c = { id: 1, clubId: 7, club: 'Arsenal', code: 'ARS', primaryColor: '#EF0107', secondaryColor: '#FFFFFF', today: '2026-08-21', seasonLabel: '2026/27' } as Career
  render(<QueryClientProvider client={queryClient}><MemoryRouter initialEntries={['/career/1/competitions']}><PhoneFrame c={c} base="/career/1" busy={false} main={{ label: 'Continue', icon: Play, run: go }} extra={[{ label: 'Simulate season', icon: FastForward, run: season }]}
    items={[['', 'Home', Home], ['squad', 'Squad', Users], ['tactics', 'Tactics', Shield], ['matches', 'Matches', CalendarDays], ['competitions', 'Competitions', Trophy]]}><p>Page</p></PhoneFrame></MemoryRouter></QueryClientProvider>)
  const bar = screen.getByRole('navigation', { name: 'Main' })
  expect(within(bar).getAllByRole('link').map(a => a.textContent)).toEqual(['Home', 'Squad', 'Tactics', 'Matches'])
  await u.click(screen.getByRole('button', { name: 'Continue' })); expect(go).toHaveBeenCalledOnce()
  await u.click(screen.getByRole('button', { name: 'More ways to advance time' })); await u.click(await screen.findByRole('menuitem', { name: 'Simulate season' })); expect(season).toHaveBeenCalledOnce()
  await u.click(within(bar).getByRole('button', { name: 'More' }))
  const all = await screen.findByRole('dialog', { name: 'Arsenal' })
  expect(within(all).getByRole('link', { name: 'Competitions' })).toHaveAttribute('href', '/career/1/competitions')
  expect(within(all).getByRole('link', { name: 'Save and exit' })).toBeInTheDocument()
})
