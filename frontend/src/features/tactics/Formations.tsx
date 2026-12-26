import { cn } from '@/lib/utils'
import type { Meta, Slot } from '@/types/api'

/** A formation at a glance, attacking upwards. */
export function MiniPitch({ slots, color = '#4fd1a5', className }: { slots: Slot[]; color?: string; className?: string }) {
  return <svg viewBox="0 0 68 92" aria-hidden className={className}><rect width={68} height={92} fill="#0f2a24" /><path d="M0 40H68M25 40a9 9 0 0 0 18 0a9 9 0 0 0-18 0M14 92V77H54V92M14 0V12H54V0" fill="none" stroke="#4a7a6b" strokeWidth={0.7} />
    {slots.map((s, i) => <circle key={i} cx={s.y} cy={90 - s.x} r={3.4} fill={i ? color : '#c9a13b'} stroke="#e6ebf3" strokeWidth={0.7} />)}</svg>
}

export function FormationPicker({ formations, current, color, onPick }: { formations: Meta['formations']; current: string; color?: string; onPick: (name: string) => void }) {
  return <div role="group" aria-label="Formations" className="grid grid-cols-[repeat(auto-fill,minmax(84px,1fr))] gap-2 p-2.5">{formations.map(f => <button key={f.name} type="button" aria-pressed={f.name === current} onClick={() => onPick(f.name)} className={cn('border bg-card text-center outline-none hover:border-primary focus-visible:ring-2 focus-visible:ring-ring', f.name === current ? 'border-primary' : 'border-input')}><MiniPitch slots={f.slots} color={color} className="w-full" /><span className={cn('num block py-0.5 text-[16px] font-semibold', f.name === current && 'text-primary')}>{f.name}</span></button>)}</div>
}
