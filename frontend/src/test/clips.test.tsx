import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, render, renderHook, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useState } from 'react'
import { afterEach, expect, it, vi } from 'vitest'

import { MOVES } from '@/features/match/moves'
import { tacticChanges, traits } from '@/features/tactics/identity'
import { Instructions } from '@/features/tactics/Instructions'
import { along, ballAt, dutyScene, MOVE_SCENES, playerScene, teamScene, type Scene } from '@/features/tactics/scenes'
import { choices, SECTIONS } from '@/features/tactics/settings'
import { useHistory } from '@/features/tactics/useHistory'
import type { Tactic, TeamInstructions } from '@/types/api'

const PERSONAL = ['STAY_WIDER', 'MOVE_INTO_CHANNELS', 'ROAM', 'HOLD_POSITION', 'GET_FORWARD', 'STAY_BACK', 'MORE_RISK', 'SHOOT_MORE', 'DRIBBLE_MORE', 'CROSS_MORE', 'PRESS_MORE', 'TACKLE_HARDER', 'MARK_TIGHTER']
const groups: [string, Scene[]][] = [
  ...SECTIONS.flatMap(s => s.items).map(i => [i.key, choices(i).map(c => teamScene(i.key, c.value))] as [string, Scene[]]),
  ['duty', ['DEFEND', 'SUPPORT', 'ATTACK'].map(dutyScene)], ...PERSONAL.map(p => [p, [playerScene(p, false)!, playerScene(p, true)!]] as [string, Scene[]]),
]
afterEach(() => vi.unstubAllGlobals())

it.each(groups)('%s looks different for every choice and stays in the picture', (_, scenes) => {
  const film = (s: Scene) => JSON.stringify([s.us, s.them, s.ball])
  expect(new Set(scenes.map(film)).size).toBe(scenes.length)
  for (const s of scenes) {
    expect(s.text).toBeTruthy()
    for (const k of [...s.us, ...s.them, s.ball]) k.forEach((x, i) => { if (i) expect(x[0]).toBeGreaterThan(k[i - 1][0]) })
    for (let t = 0; t <= 1; t += 0.02) for (const [x, y] of [...[...s.us, ...s.them].map(k => along(k, t)), ballAt(s, t)]) {
      expect(x).toBeGreaterThanOrEqual(s.from + 1); expect(x).toBeLessThanOrEqual(s.from + 59)
      expect(y).toBeGreaterThanOrEqual(1); expect(y).toBeLessThanOrEqual(67)
    }
  }
})

it('has a clip for every match plan change', () => expect(Object.keys(MOVE_SCENES).sort()).toEqual(Object.keys(MOVES).sort()))

it('previews a setting without a click, marks before and now, and lets a clip be chosen', async () => {
  vi.stubGlobal('fetch', vi.fn(() => Promise.resolve(new Response('{}'))))
  const start = { mentality: 0, passing: 'MIXED', tempo: 3, width: 3, focus: 'BALANCED', pressing: 3 } as TeamInstructions
  function Page() { const [v, setV] = useState(start); return <><Instructions value={v} onChange={setV} /><output>{v.width}</output></> }
  render(<QueryClientProvider client={new QueryClient()}><Page /></QueryClientProvider>)
  const clips = screen.getByRole('region', { name: 'Preview on the pitch' }), width = within(screen.getByRole('radiogroup', { name: 'Attacking width' }))
  expect(within(clips).getByRole('button', { name: /^Even\s*Now/ })).toBeInTheDocument() // the first setting plays from the start
  await userEvent.hover(width.getByRole('radio', { name: 'Very narrow' }))
  expect(within(clips).getByRole('button', { name: /^Very narrow\s*Click to use/ })).toBeInTheDocument()
  expect(screen.getByRole('status')).toHaveTextContent('3') // looking changes nothing
  await userEvent.click(width.getByRole('radio', { name: 'Wide' }))
  expect(within(clips).getByRole('button', { name: /^Normal\s*Before/ })).toBeInTheDocument()
  expect(within(clips).getByRole('button', { name: /^Wide\s*Now/ })).toHaveAttribute('aria-pressed', 'true')
  await userEvent.click(within(clips).getByRole('button', { name: /^Normal/ }))
  expect(screen.getByRole('status')).toHaveTextContent('3')
  await userEvent.click(screen.getByRole('tab', { name: 'Out of possession' }))
  expect(within(clips).getAllByRole('button', { name: /^(High press|Mid-block|Low block)/ })).toHaveLength(2)
})

it('names what stands out and lists what changed', () => {
  const instructions = { mentality: 0, passing: 'SHORT', tempo: 3, width: 3, pressing: 3, defensiveWidth: 3, focus: 'BALANCED', distribution: 'MIXED' } as TeamInstructions, slots = [{ x: 5, y: 34, role: 'GK', duty: 'DEFEND', instructions: [] }]
  expect(traits(instructions).map(t => t.text)).toEqual(['Short passing'])
  const from = { name: 'A', starters: [1], bench: [2], tactic: { name: 'A', formation: '4-3-3', slots, instructions } as Tactic }
  expect(tacticChanges(from, from)).toEqual([])
  expect(tacticChanges(from, { ...from, starters: [2], bench: [1], tactic: { ...from.tactic, instructions: { ...instructions, tempo: 4 } } }).map(c => [c.label, c.from, c.to])).toEqual([['Line-up', '', '1 place changed'], ['Bench', '', '2 players in or out'], ['Tempo', 'Normal', 'Fast']])
})

it('steps back and forward through changes, typing counting as one step', () => {
  const { result: h } = renderHook(() => useHistory(() => 0))
  expect(h.current.undo).toBeNull()
  act(() => h.current.edit(() => 1)); act(() => h.current.edit(() => 2, 'name')); act(() => h.current.edit(() => 3, 'name'))
  act(() => h.current.undo!()); expect(h.current.now).toBe(1)
  act(() => h.current.redo!()); expect(h.current.now).toBe(3)
  act(() => h.current.undo!()); act(() => h.current.edit(() => 9)); expect(h.current.redo).toBeNull()
  act(() => h.current.reset(5)); expect([h.current.now, h.current.undo]).toEqual([5, null])
})
