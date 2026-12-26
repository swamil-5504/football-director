import type { Confidence } from '@/types/api'

/** Names and short explanations of the changes a match plan can contain. */
export const MOVES: Record<string, [string, string]> = {
  PRESS_BUILD_UP: ['Press their build-up', 'Win the ball high, at a cost in energy'], GO_LONGER: ['Go longer from the back', 'Skip their press, with less control'],
  ATTACK_LEFT: ['Attack down your left', 'Lead the play to that side'], ATTACK_RIGHT: ['Attack down your right', 'Lead the play to that side'],
  RUN_BEHIND: ['Play balls behind their defence', 'Riskier passes for more space'], CROSS_EARLY: ['Cross early', 'Before their box is full'],
  GUARD_COUNTERS: ['Protect against counters', 'Fall back into shape after losing the ball'], STAY_NARROW: ['Defend narrow', 'Close the centre and leave the wings'], DEFEND_WIDE: ['Defend wide', 'Stop crosses and open the centre'],
}
export const SURE: Record<Confidence, [string, string]> = { LOW: ['Low confidence', 'text-bad'], MEDIUM: ['Medium confidence', 'text-warn'], HIGH: ['High confidence', 'text-good'] }
