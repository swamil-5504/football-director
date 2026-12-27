import { ArrowRight } from 'lucide-react'

import { Crest } from '@/components/football'
import { Button } from '@/components/ui/button'
import type { ClubLite } from '@/types/api'

/** On a phone the club comes first and the details after it, so nobody scrolls past every club to find the form. */
export function NextStep({ club, chosen, onChange }: { club: ClubLite | undefined; chosen: boolean; onChange: (chosen: boolean) => void }) {
  if (chosen) return <Button variant="secondary" size="lg" className="w-full land:-mt-11 land:h-9 land:w-auto land:justify-self-end" onClick={() => onChange(false)}>Choose another club</Button>
  if (!club) return null
  return (
    <div className="fixed inset-x-0 bottom-0 z-30 land:pt-2 land:pb-[calc(env(safe-area-inset-bottom)+0.5rem)] land:pl-[calc(env(safe-area-inset-left)+1rem)] land:pr-[calc(env(safe-area-inset-right)+1rem)] flex items-center gap-3 border-t border-line bg-[var(--chrome)] px-4 pb-[calc(env(safe-area-inset-bottom)+0.75rem)] pt-3" style={{ boxShadow: `inset 0 3px 0 ${club.primaryColor}` }}>
      <Crest id={club.id} code={club.code} primary={club.primaryColor} secondary={club.secondaryColor} size={36} /><b className="num min-w-0 flex-1 truncate text-xl font-semibold">{club.name}</b>
      <Button size="lg" onClick={() => onChange(true)}>Continue<ArrowRight /></Button>
    </div>
  )
}
