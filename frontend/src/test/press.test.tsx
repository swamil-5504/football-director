import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Outlet, Route, Routes } from 'react-router'
import { afterEach, expect, it, vi } from 'vitest'

import { words } from '@/lib/format'
import Media from '@/pages/Media'

const conference = { id: 5, stage: 'BEFORE', fixtureId: 9, day: '2026-08-20', answers: null, questions: [
  { number: 0, journalist: 'A. Writer', publication: 'Test Post', topic: 'FORM', text: 'How is the team?', player: null }, { number: 1, journalist: 'B. Writer', publication: 'Test Post', topic: 'RIVAL', text: 'Is this a special match?', player: null }] }
const replies: Record<string, unknown> = { press: conference, supporters: { mood: 'Hopeful', manager: 'Behind you', ticket: 1, reasons: [], rivals: [] }, journalists: [] }

function page(fetch: (url: string, init?: RequestInit) => Response) {
  vi.stubGlobal('fetch', vi.fn((u: string, i?: RequestInit) => Promise.resolve(fetch(u, i))))
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter initialEntries={['/career/1/press']}><Routes><Route path="/career/:careerId" element={<Outlet context={{ id: 1, clubId: 1 }} />}><Route path="press" element={<Media />} /></Route></Routes></MemoryRouter></QueryClientProvider>)
}
afterEach(() => vi.unstubAllGlobals())

it('sends only the questions that were answered', async () => {
  const sent: unknown[] = []
  page((u, i) => { if (i?.method === 'POST') { sent.push(JSON.parse(String(i.body))); return new Response(JSON.stringify(conference)) } return new Response(JSON.stringify(replies[u.split('/').pop()!])) })
  const finish = await screen.findByRole('button', { name: 'Finish early' })
  expect(finish).toBeDisabled()
  await userEvent.click(screen.getAllByRole('radio', { name: 'Honest' })[1])
  await userEvent.click(finish)
  await waitFor(() => expect(sent).toEqual([{ answers: [{ number: 1, tone: 'HONEST' }] }]))
})

it('explains when no press conference is due', async () => {
  page(u => (u.endsWith('/press') ? new Response(null, { status: 204 }) : new Response(JSON.stringify(replies[u.split('/').pop()!]))))
  expect(await screen.findByText(/No press conference is due/)).toBeInTheDocument()
})

it('writes the European competitions as names', () => { expect(words('CHAMPIONS_LEAGUE')).toBe('Champions League') })
