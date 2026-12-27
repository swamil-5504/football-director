import { QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { expect, it, vi } from 'vitest'

import { queryClient } from '@/lib/api'
import { Start } from '@/pages/Start'

vi.mock('@capacitor/core', async original => {
  const real = await original<typeof import('@capacitor/core')>()
  return { ...real, Capacitor: Object.assign(Object.create(real.Capacitor) as object, { isNativePlatform: () => true }) }
})

it('leaves the connect screen as soon as the installed app has found the game', async () => {
  vi.stubGlobal('fetch', vi.fn(async (url: string) => new Response(JSON.stringify(String(url).endsWith('/api/meta') ? { formations: [] } : String(url).endsWith('/media') ? { players: {}, badges: {}, stadiums: {} } : []))))
  const u = userEvent.setup()
  render(<QueryClientProvider client={queryClient}><MemoryRouter><Start /></MemoryRouter></QueryClientProvider>)
  await u.type(screen.getByLabelText('Address of the game'), '192.168.1.20'); await u.click(screen.getByRole('button', { name: 'Connect' }))
  expect(await screen.findByRole('link', { name: 'New career' })).toBeInTheDocument()
  expect(screen.getByText(/Connected to 192\.168\.1\.20/)).toBeInTheDocument()
  await u.click(screen.getByRole('button', { name: 'Change' })); await u.click(screen.getByRole('button', { name: 'Cancel' }))
  expect(screen.getByRole('link', { name: 'New career' })).toBeInTheDocument()
})
