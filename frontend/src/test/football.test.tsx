import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import type { ReactNode } from 'react'
import { describe, expect, it, vi } from 'vitest'

import { DataTable, type Col } from '@/components/data-table'
import { Crest, Face, FormGuide } from '@/components/football'
import { Load } from '@/components/ui-kit'
import { Instructions } from '@/features/tactics/Instructions'
import { rolesFor, settleRole } from '@/features/tactics/SlotEditor'
import { call, decide } from '@/lib/api'
import { ink, kits, minute, money, ordinal, signed, stageName, words } from '@/lib/format'
import type { MediaIndex, Meta, TeamInstructions } from '@/types/api'

const media: MediaIndex = { players: { 7: '/media/player/Q1.jpg' }, badges: {}, stadiums: {} }
const meta = { roles: [{ id: 'WINGER', label: 'Winger', code: 'W', line: 'WIDE_ATT' }, { id: 'POACHER', label: 'Poacher', code: 'P', line: 'STRIKER' }], positionLines: { LW: 'WIDE_ATT', ST: 'STRIKER' }, styles: [], duties: ['ATTACK'], instructions: [], formations: [], attributes: [], sources: [] } as Meta
function show(ui: ReactNode) {
  const c = new QueryClient({ defaultOptions: { queries: { staleTime: Infinity, retry: false } } })
  c.setQueryData(['/media'], media); c.setQueryData(['/meta'], meta)
  return render(<QueryClientProvider client={c}>{ui}</QueryClientProvider>)
}

describe('formatting', () => {
  it('writes stoppage time, money, ordinals and signs the football way', () => {
    expect(minute(0, 1)).toBe('1'); expect(minute(46 * 60, 1)).toBe('45+2'); expect(minute(91.5 * 60, 2)).toBe('90+2')
    expect(money(12_300_000)).toBe('€12m'); expect(money(1_250_000)).toBe('€1.3m'); expect(money(45_000)).toBe('€45k')
    expect([1, 2, 3, 4, 11, 12, 13, 21, 22].map(ordinal)).toEqual(['1st', '2nd', '3rd', '4th', '11th', '12th', '13th', '21st', '22nd'])
    expect(signed(7)).toBe('+7'); expect(signed(-3)).toBe('−3'); expect(signed(0)).toBe('0'); expect(words('COUNTER_PRESS')).toBe('Counter press')
    expect(stageName({ stage: 'KNOCKOUT', round: 2, leg: 2, ties: 4 })).toBe('Quarter-final, leg 2')
    expect(stageName({ stage: 'KNOCKOUT', round: 4, leg: 1, ties: 1 })).toBe('Final')
    expect(stageName({ stage: 'CUP', round: 2, leg: 1, ties: 16 })).toBe('Round 2')
    expect(stageName({ stage: 'PLAYOFF_SEMI', round: 1, leg: 2 })).toBe('Play-off semi-final, leg 2')
  })
  it('keeps text readable on light and dark club colours', () => { expect(ink('#ffffff')).toBe('#0a111d'); expect(ink('#132257')).toBe('#ffffff') })
})

it('gives the away team a change kit only when the colours clash', () => {
  const kit = (homePrimary: string, awayPrimary: string, awaySecondary: string) => kits({ homePrimary, awayPrimary, awaySecondary })
  expect(kit('#C8102E', '#EF0107', '#ffffff')).toEqual(['#C8102E', '#ffffff']); expect(kit('#ffffff', '#fefefe', '#eeeeee')[1]).toBe('#17213a'); expect(kit('#034694', '#EF0107', '#ffffff')[1]).toBe('#EF0107')
})

describe('pictures', () => {
  it('shows a real photo when there is one and initials otherwise', () => {
    const { container } = show(<><Face id={7} name="Real Player" /><Face id={8} name="Jean-Pierre Dupont" /><Crest id={1} code="ARS" primary="#ff0000" secondary="#ffffff" /></>)
    expect(container.querySelector('img')).toHaveAttribute('src', '/media/player/Q1.jpg')
    expect(screen.getByText('JD')).toBeInTheDocument(); expect(screen.getByText('ARS')).toBeInTheDocument()
  })
})

it('form reads oldest first and shows only the latest five', () => {
  show(<FormGuide form="LWWDLW" />)
  expect(screen.getByLabelText('Form, oldest first: Win, Win, Draw, Loss, Win')).toBeInTheDocument()
})

it('tables sort by any column and keep missing values last', async () => {
  type R = { n: string; v: number | null }
  const cols: Col<R>[] = [{ id: 'n', head: 'Name', value: r => r.n, ascending: true }, { id: 'v', head: 'Goals', value: r => r.v }]
  show(<DataTable caption="Test" rowKey={r => r.n} cols={cols} rows={[{ n: 'B', v: 2 }, { n: 'A', v: null }, { n: 'C', v: 9 }]} />)
  const names = () => within(screen.getByRole('table')).getAllByRole('row').slice(1).map(r => r.firstChild!.textContent)
  await userEvent.click(screen.getByRole('button', { name: 'Sort by Goals' })); expect(names()).toEqual(['C', 'B', 'A'])
  await userEvent.click(screen.getByRole('button', { name: 'Sort by Goals' })); expect(names()).toEqual(['B', 'C', 'A'])
  await userEvent.click(screen.getByRole('button', { name: 'Sort by Name' })); expect(names()).toEqual(['A', 'B', 'C'])
})

describe('tactics', () => {
  it('changes exactly the instruction that was clicked', async () => {
    const v = { mentality: 0, passing: 'MIXED', tempo: 3, width: 3, block: 'MID', pressing: 3, overlap: false } as TeamInstructions, change = vi.fn()
    show(<Instructions value={v} onChange={change} />)
    await userEvent.click(screen.getByRole('tab', { name: 'Out of possession' }))
    await userEvent.click(within(screen.getByRole('radiogroup', { name: 'Press from' })).getByRole('radio', { name: 'High press' })); expect(change).toHaveBeenLastCalledWith({ ...v, block: 'HIGH' })
    await userEvent.click(screen.getByRole('tab', { name: 'In possession' }))
    await userEvent.click(within(screen.getByRole('radiogroup', { name: 'Mentality' })).getByRole('radio', { name: 'Very bold' })); expect(change).toHaveBeenLastCalledWith({ ...v, mentality: 2 })
    await userEvent.click(screen.getByRole('switch', { name: 'Overlap' })); expect(change).toHaveBeenLastCalledWith({ ...v, overlap: true })
  })
  it('offers roles for the place on the pitch and adapts the role after a move', () => {
    const slot = { x: 80, y: 10, role: 'WINGER', duty: 'ATTACK', instructions: [] }
    expect(rolesFor(meta, 'ST', 'POACHER').map(r => r.id)).toEqual(['POACHER'])
    expect(settleRole(meta, slot, 'LW')).toBe(slot); expect(settleRole(meta, slot, 'ST').role).toBe('POACHER')
  })
})

describe('talking to the backend', () => {
  it('shows the reason the backend gives, with a way to retry', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => new Response(JSON.stringify({ detail: 'A player is selected twice' }), { status: 400 })))
    await expect(call('POST', '/x', {})).rejects.toThrow('A player is selected twice')
    const retry = vi.fn(); show(<Load q={{ error: new Error('Server down'), isPending: false, refetch: retry }}>{() => null}</Load>)
    expect(screen.getByRole('alert')).toHaveTextContent('Server down'); await userEvent.click(screen.getByRole('button', { name: 'Try again' })); expect(retry).toHaveBeenCalled()
  })
  it('marks official decisions as confirmed, and nothing else', async () => {
    const f = vi.fn<typeof fetch>(async () => new Response('')); vi.stubGlobal('fetch', f)
    await decide('/seasons/1/points-adjustments', { points: -3 }); await call('GET', '/careers')
    expect(f.mock.calls[0][1]!.headers).toMatchObject({ 'X-Official-Decision': 'confirmed' }); expect(f.mock.calls[1][1]!.headers).not.toHaveProperty('X-Official-Decision')
  })
})
