import { Segmented } from '@/components/ui-kit'
import { Switch } from '@/components/ui/switch'
import { useMeta } from '@/lib/api'
import { words } from '@/lib/format'
import type { TeamInstructions } from '@/types/api'

type Key = keyof TeamInstructions
type Item = { key: Key; label: string; help: string } & ({ kind: 'dial'; ends: string[] } | { kind: 'pick'; options: string[]; names?: string[] } | { kind: 'switch' })
const dial = ['1', '2', '3', '4', '5']
/** Every entry here is read by the tactical or match engine. */
export const SECTIONS: { title: string; items: Item[] }[] = [
  { title: 'In possession', items: [
    { key: 'mentality', kind: 'dial', label: 'Mentality', help: 'How many risks the whole team takes', ends: ['Very cautious', 'Cautious', 'Even', 'Bold', 'Very bold'] },
    { key: 'passing', kind: 'pick', label: 'Passing', help: 'Typical length of a pass', options: ['SHORT', 'MIXED', 'DIRECT'] },
    { key: 'tempo', kind: 'dial', label: 'Tempo', help: 'How quickly the ball is moved on', ends: dial },
    { key: 'width', kind: 'dial', label: 'Attacking width', help: 'How far the team spreads with the ball', ends: dial },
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
    { key: 'pressing', kind: 'dial', label: 'Pressing intensity', help: 'How hard players close down. Costs energy', ends: dial },
    { key: 'defensiveWidth', kind: 'dial', label: 'Defensive width', help: 'How far the block spreads', ends: dial },
    { key: 'trap', kind: 'pick', label: 'Pressing trap', help: 'Where opponents are steered', options: ['OUTSIDE', 'NONE', 'INSIDE'] },
    { key: 'marking', kind: 'pick', label: 'Marking', help: 'Follow players or guard space', options: ['ZONAL', 'MIXED', 'MAN'] },
    { key: 'lineBehaviour', kind: 'pick', label: 'Line behaviour', help: 'What the defenders do as the ball comes', options: ['STEP_UP', 'HOLD', 'DROP_OFF'] },
    { key: 'triggerPress', kind: 'switch', label: 'Trigger press', help: 'Jump on poor touches and back passes' },
    { key: 'preventShortGk', kind: 'switch', label: 'Prevent short goal kicks', help: 'Close the goalkeeper\'s nearest options' }] },
]

export function Instructions({ value, onChange }: { value: TeamInstructions; onChange: (v: TeamInstructions) => void }) {
  const styles = useMeta().data?.styles
  const set = (k: Key, v: unknown) => onChange({ ...value, [k]: v } as TeamInstructions)
  return (
    <div className="flex flex-col gap-5">
      <div><p className="mb-1.5 text-sm">Start from a style</p><div className="flex flex-wrap gap-1">{styles?.map(s => { const on = JSON.stringify(s.instructions) === JSON.stringify(value); return <button key={s.id} type="button" aria-pressed={on} onClick={() => onChange(s.instructions)} className={'min-h-7 border px-2.5 text-[13px] ' + (on ? 'border-primary bg-primary/15 font-semibold' : 'border-input text-muted-foreground hover:text-foreground')}>{s.label}</button> })}</div></div>
      {SECTIONS.map(sec => <section key={sec.title}><h3 className="mb-1 border-b border-line pb-1 text-[17px] font-semibold">{sec.title}</h3>{sec.items.map(i => (
        <div key={i.key} className="flex min-h-10 flex-wrap items-center justify-between gap-x-3 gap-y-1 border-b border-line/50 py-1.5">
          <div className="min-w-36 flex-1"><p className="text-[13.5px] font-medium leading-tight">{i.label}</p><p className="text-xs text-muted-foreground">{i.help}</p></div>
          {i.kind === 'switch' ? <Switch aria-label={i.label} checked={value[i.key] as boolean} onCheckedChange={v => set(i.key, v)} />
            : i.kind === 'pick' ? <Segmented label={i.label} value={value[i.key] as string} options={i.options.map((o, n) => ({ value: o, label: i.names?.[n] ?? words(o) }))} onChange={v => set(i.key, v)} />
            : <Segmented label={i.label} value={value[i.key] as number} options={i.ends.map((e, n) => ({ value: i.key === 'mentality' ? n - 2 : n + 1, label: e }))} onChange={v => set(i.key, v)} />}
        </div>))}</section>)}
    </div>
  )
}
