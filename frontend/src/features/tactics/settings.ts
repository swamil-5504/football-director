import type { Value } from '@/features/tactics/scenes'
import { words } from '@/lib/format'
import type { TeamInstructions } from '@/types/api'

export type Key = keyof TeamInstructions
export type Item = { key: Key; label: string; help: string } & ({ kind: 'dial'; ends: string[] } | { kind: 'pick'; options: string[]; names?: string[] } | { kind: 'switch' })
/** Every entry here is read by the tactical or match engine. */
export const SECTIONS: { title: string; items: Item[] }[] = [
  { title: 'In possession', items: [
    { key: 'mentality', kind: 'dial', label: 'Mentality', help: 'How many risks the whole team takes', ends: ['Very cautious', 'Cautious', 'Even', 'Bold', 'Very bold'] },
    { key: 'passing', kind: 'pick', label: 'Passing', help: 'Typical length of a pass', options: ['SHORT', 'MIXED', 'DIRECT'] },
    { key: 'tempo', kind: 'dial', label: 'Tempo', help: 'How quickly the ball is moved on', ends: ['Very slow', 'Slow', 'Normal', 'Fast', 'Very fast'] },
    { key: 'width', kind: 'dial', label: 'Attacking width', help: 'How far the team spreads with the ball', ends: ['Very narrow', 'Narrow', 'Normal', 'Wide', 'Very wide'] },
    { key: 'focus', kind: 'pick', label: 'Focus play', help: 'Where attacks should go', options: ['LEFT', 'CENTRE', 'RIGHT', 'BALANCED'] },
    { key: 'playOutFromBack', kind: 'switch', label: 'Play out from the back', help: 'Build with short passes through the defence' },
    { key: 'passIntoSpace', kind: 'switch', label: 'Pass into space', help: 'Look for runs behind the defence' },
    { key: 'workBallIntoBox', kind: 'switch', label: 'Work ball into box', help: 'Wait for a better shot' },
    { key: 'earlyCrosses', kind: 'switch', label: 'Early crosses', help: 'Cross before reaching the byline' },
    { key: 'overlap', kind: 'switch', label: 'Overlap', help: 'Full-backs run outside the winger' },
    { key: 'underlap', kind: 'switch', label: 'Underlap', help: 'Full-backs run inside the winger' }] },
  { title: 'In transition', items: [
    { key: 'onLoss', kind: 'pick', label: 'When the ball is lost', help: 'First reaction after losing it', options: ['COUNTER_PRESS', 'BALANCED', 'REGROUP'] },
    { key: 'onWin', kind: 'pick', label: 'When the ball is won', help: 'First idea after winning it', options: ['COUNTER', 'BALANCED', 'HOLD_SHAPE'] },
    { key: 'distribution', kind: 'pick', label: 'Goalkeeper plays to', help: 'First target from the goalkeeper', options: ['CENTRE_BACKS', 'FULL_BACKS', 'TARGET_FORWARD', 'MIXED'] },
    { key: 'distributeQuickly', kind: 'switch', label: 'Distribute quickly', help: 'Release the ball at once' }] },
  { title: 'Out of possession', items: [
    { key: 'block', kind: 'pick', label: 'Press from', help: 'Where the team starts to engage', options: ['HIGH', 'MID', 'LOW'], names: ['High press', 'Mid-block', 'Low block'] },
    { key: 'line', kind: 'pick', label: 'Defensive line', help: 'Height of the back line', options: ['HIGH', 'STANDARD', 'DEEP'] },
    { key: 'pressing', kind: 'dial', label: 'Pressing intensity', help: 'How hard players close down. Costs energy', ends: ['Very low', 'Low', 'Normal', 'High', 'Very high'] },
    { key: 'defensiveWidth', kind: 'dial', label: 'Defensive width', help: 'How far the block spreads', ends: ['Very narrow', 'Narrow', 'Normal', 'Wide', 'Very wide'] },
    { key: 'trap', kind: 'pick', label: 'Pressing trap', help: 'Where opponents are steered', options: ['OUTSIDE', 'NONE', 'INSIDE'] },
    { key: 'marking', kind: 'pick', label: 'Marking', help: 'Follow players or guard space', options: ['ZONAL', 'MIXED', 'MAN'] },
    { key: 'lineBehaviour', kind: 'pick', label: 'Line behaviour', help: 'What the defenders do as the ball comes', options: ['STEP_UP', 'HOLD', 'DROP_OFF'] },
    { key: 'triggerPress', kind: 'switch', label: 'Trigger press', help: 'Jump on poor touches and back passes' },
    { key: 'preventShortGk', kind: 'switch', label: 'Prevent short goal kicks', help: 'Close the goalkeeper\'s nearest options' }] },
]

/** Every value an instruction can take, with its name. */
export const choices = (i: Item): { value: Value; label: string }[] => i.kind === 'switch' ? [{ value: false, label: 'Off' }, { value: true, label: 'On' }]
  : i.kind === 'pick' ? i.options.map((o, n) => ({ value: o, label: i.names?.[n] ?? words(o) })) : i.ends.map((e, n) => ({ value: i.key === 'mentality' ? n - 2 : n + 1, label: e }))
