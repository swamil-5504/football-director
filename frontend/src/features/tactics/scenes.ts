import type { TeamInstructions } from '@/types/api'

/** [time 0-1, metres up the pitch, metres from the left touchline]. */
export type Key = [t: number, x: number, y: number]
/** Who has the ball: our player, or theirs counted from -1 down, or a place on the pitch. */
type Holder = number | [x: number, y: number]
export interface Scene {
  /** Where the visible 60 metres of the pitch start. */
  from: number
  us: Key[][]
  them: Key[][]
  ball: [t: number, who: Holder][]
  zone?: { x0: number; x1: number; y0?: number; y1?: number }
  /** Our players this is about. Everyone if left out. */
  star?: number[]
  text: string
}
export type Value = string | number | boolean

const at = (x: number, y: number): Key[] => [[0, x, y]]
const go = (x: number, y: number, x2: number, y2: number, t0 = 0.12, t1 = 0.6): Key[] => [[t0, x, y], [t1, x2, y2]]
const row = (x: number, ys: number[]) => ys.map(y => at(x, y))
const slide = (x: number, ys: number[], x2: number, y2 = ys, t0?: number, t1?: number) => ys.map((y, i) => go(x, y, x2, y2[i], t0, t1))
const BACK = [10, 26, 42, 58], MID = [12, 28, 40, 56]
const GOAL: Holder = [105, 34]

const team: { [K in keyof TeamInstructions]: (v: TeamInstructions[K]) => Scene } = {
  mentality: v => ({
    from: 28, us: [...slide(42, BACK, 42 + 4 * v), ...slide(58, [18, 34, 50], 58 + 4 * v), ...slide(72, [22, 46], 72 + 4 * v)], them: row(83, BACK),
    ball: v < 0 ? [[0, 5], [0.55, 5], [0.7, 1]] : v > 0 ? [[0, 5], [0.55, 5], [0.7, 8]] : [[0, 5], [0.55, 5], [0.7, 6]],
    text: ['Stays deep and plays it safe', 'Sits a little deeper', 'Balances risk and safety', 'Moves up and looks forward', 'Pushes everyone up and takes risks'][v + 2],
  }),
  passing: v => ({
    from: 14, us: [at(22, 26), at(30, 10), at(40, 26), at(50, 12), at(54, 38), at(67, 34)], them: [at(46, 24), at(60, 24), at(60, 44)],
    ball: v === 'SHORT' ? [[0, 0], [0.1, 0], [0.2, 1], [0.29, 1], [0.39, 2], [0.48, 2], [0.58, 4], [0.67, 4], [0.78, 5]] : v === 'DIRECT' ? [[0, 0], [0.3, 0], [0.62, 5]] : [[0, 0], [0.18, 0], [0.36, 3], [0.54, 3], [0.74, 5]],
    text: v === 'SHORT' ? 'Many short passes to a nearby player' : v === 'DIRECT' ? 'One long pass to the forwards' : 'Short or long, whichever is on',
  }),
  tempo: v => {
    const hops = 1 + v, order = [0, 1, 2, 4, 3, 2, 5], ball: Scene['ball'] = [[0, 0]], step = 0.88 / hops
    for (let i = 0; i < hops; i++) ball.push([i * step + step * 0.55, order[i]], [(i + 1) * step, order[i + 1]])
    return { from: 14, us: [at(26, 24), at(32, 48), at(44, 34), at(56, 14), at(56, 54), at(68, 34)], them: [at(48, 24), at(48, 44)], ball, text: ['Holds the ball long before each pass', 'Takes its time', 'Normal speed', 'Moves the ball on quickly', 'Passes almost at once'][v - 1] }
  },
  width: v => {
    const w = (ys: number[]) => ys.map(y => 34 + (y - 34) * (1 + 0.14 * (v - 3)))
    return { from: 38, us: [...slide(50, [16, 34, 52], 50, w([16, 34, 52])), ...slide(74, [12, 34, 56], 74, w([12, 34, 56]))], them: slide(86, BACK, 86, BACK.map(y => 34 + (y - 34) * (1 + 0.05 * (v - 3)))), ball: [[0, 1], [0.62, 1], [0.8, 5]], text: ['Plays very close together', 'Plays a little narrower', 'Normal width', 'Spreads towards the wings', 'Uses the full width of the pitch'][v - 1] }
  },
  focus: v => {
    const side = v === 'LEFT' ? 0 : v === 'RIGHT' ? 2 : 1, shift = v === 'LEFT' ? -5 : v === 'RIGHT' ? 5 : 0
    return { from: 40, us: [at(50, 34), ...slide(66, [12, 34, 56], 74, [12 + shift, 34 + shift, 56 + shift])], them: row(86, BACK), zone: v === 'BALANCED' ? undefined : { x0: 40, x1: 105, y0: [0, 22, 46][side], y1: [22, 46, 68][side] },
      ball: v === 'BALANCED' ? [[0, 0], [0.12, 0], [0.26, 1], [0.38, 1], [0.52, 0], [0.62, 0], [0.78, 3]] : [[0, 0], [0.3, 0], [0.5, side + 1]], text: v === 'BALANCED' ? 'Attacks on either side' : v === 'CENTRE' ? 'Attacks go through the middle' : `Attacks go down the ${v.toLowerCase()}` }
  },
  playOutFromBack: v => ({
    from: 0, us: [at(5, 34), go(16, 24, 12, 18, 0, 0.2), go(16, 44, 12, 50, 0, 0.2), at(26, 34), at(52, 30)], them: [at(28, 22), at(36, 42), at(50, 36)],
    ball: v ? [[0, 0], [0.2, 0], [0.36, 1], [0.48, 1], [0.64, 3]] : [[0, 0], [0.25, 0], [0.62, 4]], text: v ? 'Builds with short passes from the goalkeeper' : 'Clears it long when there is risk',
  }),
  passIntoSpace: v => ({
    from: 45, us: [at(58, 30), v ? go(73, 38, 93, 36, 0.24, 0.66) : at(73, 38)], them: row(78, BACK), zone: v ? { x0: 80, x1: 98, y0: 18, y1: 52 } : undefined,
    ball: v ? [[0, 0], [0.3, 0], [0.66, 1]] : [[0, 0], [0.3, 0], [0.5, 1]], text: v ? 'Passes ahead of runners, behind the defence' : 'Passes to the player\'s feet',
  }),
  workBallIntoBox: v => ({
    from: 48, us: [at(80, 34), at(82, 54), go(84, 24, 94, 30, 0.3, 0.58)], them: [at(89, 28), at(89, 40), at(104, 34)],
    ball: v ? [[0, 0], [0.12, 0], [0.28, 1], [0.42, 1], [0.6, 2], [0.7, 2], [0.8, GOAL]] : [[0, 0], [0.3, 0], [0.5, GOAL]], text: v ? 'Keeps passing until a player is close to goal' : 'Shoots from distance when it can',
  }),
  earlyCrosses: v => ({
    from: 48, us: [go(70, 60, v ? 80 : 99, 62, 0, v ? 0.25 : 0.52), go(78, 36, 96, 36, 0.1, v ? 0.5 : 0.75)], them: v ? slide(82, [24, 44], 92, [26, 44], 0.1, 0.7) : slide(82, [24, 32, 44], 96, [28, 32, 41], 0.1, 0.5),
    ball: v ? [[0, 0], [0.28, 0], [0.52, 1]] : [[0, 0], [0.55, 0], [0.77, 1]], text: v ? 'Crosses from deep, before defenders are set' : 'Runs to the end line before crossing',
  }),
  overlap: v => ({
    from: 45, star: [0], us: [v ? [[0.08, 56, 56], [0.35, 72, 64], [0.65, 92, 62]] : at(56, 56), v ? go(74, 58, 78, 48, 0.1, 0.45) : at(74, 58)], them: [at(82, 52), at(86, 40)],
    ball: v ? [[0, 1], [0.45, 1], [0.66, 0]] : [[0, 1], [0.5, 1], [0.66, 0]], text: v ? 'The full-back runs outside the winger' : 'The full-back stays behind the winger',
  }),
  underlap: v => ({
    from: 45, star: [0], us: [v ? [[0.08, 56, 56], [0.35, 72, 46], [0.65, 92, 46]] : at(56, 56), v ? go(74, 58, 76, 62, 0.1, 0.45) : at(74, 58)], them: [at(82, 56), at(86, 36)],
    ball: v ? [[0, 1], [0.45, 1], [0.66, 0]] : [[0, 1], [0.5, 1], [0.66, 0]], text: v ? 'The full-back runs inside the winger' : 'The full-back stays behind the winger',
  }),
  onLoss: v => ({
    from: 25, us: v === 'COUNTER_PRESS' ? [go(66, 24, 63, 31, 0.2, 0.4), go(70, 44, 65, 37, 0.2, 0.42), go(56, 34, 59, 34, 0.2, 0.42), at(42, 26), at(42, 42)]
      : v === 'REGROUP' ? [go(66, 24, 46, 24, 0.2, 0.75), go(70, 44, 46, 44, 0.2, 0.75), go(56, 34, 45, 34, 0.2, 0.7), go(42, 26, 32, 27, 0.2, 0.7), go(42, 42, 32, 41, 0.2, 0.7)]
      : [go(66, 24, 64, 30, 0.2, 0.5), go(70, 44, 58, 44, 0.2, 0.7), go(56, 34, 52, 34, 0.2, 0.7), at(42, 26), at(42, 42)],
    them: [v === 'REGROUP' ? go(63, 34, 53, 34, 0.25, 0.8) : at(63, 34), at(56, 14), at(56, 54)], ball: [[0, 0], [0.06, 0], [0.18, -1]],
    text: v === 'COUNTER_PRESS' ? 'Several players swarm the ball at once' : v === 'REGROUP' ? 'Everyone runs back into shape first' : 'The nearest player presses, the rest drop',
  }),
  onWin: v => ({
    from: 25, us: v === 'COUNTER' ? [at(36, 32), go(48, 18, 74, 14, 0.18, 0.7), go(52, 40, 80, 38, 0.18, 0.7), go(44, 54, 66, 56, 0.18, 0.7)] : v === 'BALANCED' ? [at(36, 32), go(48, 18, 56, 16), go(52, 40, 60, 40), go(44, 54, 50, 56)] : [at(36, 32), at(48, 18), at(52, 40), at(36, 52)],
    them: [at(40, 26), go(58, 28, 64, 28), go(60, 46, 68, 46)], ball: v === 'COUNTER' ? [[0, -1], [0.12, 0], [0.24, 0], [0.62, 2]] : v === 'BALANCED' ? [[0, -1], [0.12, 0], [0.34, 0], [0.54, 2]] : [[0, -1], [0.12, 0], [0.34, 0], [0.5, 3], [0.66, 3], [0.82, 0]],
    text: v === 'COUNTER' ? 'Attacks at once with several runners' : v === 'HOLD_SHAPE' ? 'Keeps the ball and stays in shape' : 'Goes forward if there is space',
  }),
  distribution: v => ({
    from: 0, us: [at(5, 34), at(16, 24), at(16, 44), at(24, 8), at(24, 60), at(54, 34)], them: [at(32, 28), at(32, 42), at(56, 40)],
    ball: v === 'CENTRE_BACKS' ? [[0, 0], [0.3, 0], [0.46, 1]] : v === 'FULL_BACKS' ? [[0, 0], [0.3, 0], [0.54, 4]] : v === 'TARGET_FORWARD' ? [[0, 0], [0.3, 0], [0.66, 5]] : [[0, 0], [0.1, 0], [0.22, 1], [0.34, 1], [0.46, 0], [0.56, 0], [0.84, 5]],
    text: v === 'CENTRE_BACKS' ? 'Short to a centre-back' : v === 'FULL_BACKS' ? 'Out wide to a full-back' : v === 'TARGET_FORWARD' ? 'Long to the striker' : 'Mixes short and long',
  }),
  distributeQuickly: v => ({
    from: 0, us: [at(5, 34), go(14, 48, 32, 56, 0.05, 0.6), go(24, 16, 50, 14, 0.05, 0.75)], them: [go(20, 30, 48, 30, 0.05, 0.75), go(22, 42, 46, 44, 0.05, 0.75), go(30, 20, 54, 20, 0.05, 0.75)],
    ball: v ? [[0, 0], [0.12, 0], [0.42, 2]] : [[0, 0], [0.66, 0], [0.86, 1]], text: v ? 'Releases it while opponents are running back' : 'Waits until everyone is in place',
  }),
  block: v => {
    const x = v === 'HIGH' ? 84 : v === 'MID' ? 68 : 62, meet = v === 'HIGH' ? 0.4 : v === 'MID' ? 0.62 : 0.72, end = 94 - 36 * (meet + 0.1)
    return { from: 36, zone: { x0: 36, x1: x }, us: [go(x - 14, 26, end - 4, 31, meet - 0.08, meet + 0.12), go(x - 14, 42, end - 3, 38, meet - 0.08, meet + 0.12), ...row(x - 22, [12, 34, 56])], them: [go(94, 34, end, 34, 0, meet + 0.1), at(90, 14), at(90, 54)], ball: [[0, -1]],
      text: v === 'HIGH' ? 'Presses near their goal' : v === 'MID' ? 'Waits, then presses around midfield' : 'Lets them come, then presses deeper' }
  },
  line: v => {
    const x = v === 'HIGH' ? 47 : v === 'DEEP' ? 33 : 40
    return { from: 8, zone: { x0: 8, x1: x }, us: slide(26, BACK, x), them: [at(x + 4, 34), at(64, 30)], ball: [[0, -2]], text: v === 'HIGH' ? 'Squeezes play, with big space behind' : v === 'DEEP' ? 'Little space behind, more in front' : 'A balance of both' }
  },
  pressing: v => ({
    from: 38, us: [go(56, 26, 72 - [13, 9.5, 7, 5, 3.5][v - 1], 32, 0.12, 0.75 - 0.08 * v), v >= 4 ? go(58, 48, 70, 38.5, 0.12, 0.75 - 0.08 * v) : at(58, 48), at(50, 34)], them: [at(72, 34), at(78, 14), at(78, 54)], ball: [[0, -1]],
    text: ['Keeps its distance', 'Closes down slowly', 'One player closes down', 'Two players close down fast', 'Two players sprint at the ball'][v - 1],
  }),
  defensiveWidth: v => {
    const w = (ys: number[]) => ys.map(y => 34 + (y - 34) * (0.74 + 0.13 * (v - 3))), base = (ys: number[]) => ys.map(y => 34 + (y - 34) * 0.74)
    return { from: 14, us: [...slide(32, base(BACK), 32, w(BACK)), ...slide(44, base(MID), 44, w(MID))], them: [at(58, 34), at(48, 5), at(48, 63)], ball: [[0, -1], [0.6, -1], [0.78, -3]], text: ['Packs the centre, leaves the wings', 'A little narrower', 'Normal width', 'Covers the wings more', 'Guards the wings, opens the centre'][v - 1] }
  },
  trap: v => ({
    from: 34, us: v === 'OUTSIDE' ? [go(54, 36, 62, 48, 0.1, 0.55), go(48, 54, 56, 58, 0.2, 0.65), at(46, 34)] : v === 'INSIDE' ? [go(54, 60, 63, 54, 0.1, 0.5), go(48, 34, 58, 38, 0.2, 0.65), go(46, 24, 60, 30, 0.2, 0.65)] : [go(52, 46, 61, 46, 0.1, 0.55), at(48, 58), at(48, 32)],
    them: [v === 'OUTSIDE' ? go(74, 46, 64, 61, 0.1, 0.65) : v === 'INSIDE' ? go(74, 50, 64, 36, 0.1, 0.65) : go(74, 46, 66, 46, 0.1, 0.55), at(80, 28)], ball: [[0, -1]], zone: v === 'OUTSIDE' ? { x0: 34, x1: 94, y0: 52, y1: 68 } : v === 'INSIDE' ? { x0: 34, x1: 94, y0: 22, y1: 46 } : undefined,
    text: v === 'OUTSIDE' ? 'Steers them to the touchline' : v === 'INSIDE' ? 'Steers them into a crowded centre' : 'Presses straight, without steering',
  }),
  marking: v => {
    const k = v === 'MAN' ? 1 : v === 'MIXED' ? 0.5 : 0, a: [number, number, number, number][] = [[42, 16, 48, 36], [42, 36, 34, 52], [42, 54, 48, 60]]
    return { from: 10, us: a.map(([x, y, x2, y2]) => go(x - 5, y, x - 5 + (x2 - x) * k, y + (y2 - y) * k, 0.18, 0.7)), them: [...a.map(([x, y, x2, y2]) => go(x, y, x2, y2, 0.12, 0.65)), at(62, 34)], ball: [[0, -4]], text: v === 'MAN' ? 'Each defender follows an opponent' : v === 'ZONAL' ? 'Defenders guard their area' : 'Follows for a while, then lets go' }
  },
  lineBehaviour: v => {
    const x = v === 'STEP_UP' ? 48 : v === 'DROP_OFF' ? 28 : 38
    return { from: 14, us: slide(38, BACK, x, BACK, 0.25, 0.62), them: [go(66, 34, 56, 34, 0.05, 0.6), at(41, 38)], ball: [[0, -1]], text: v === 'STEP_UP' ? 'Steps forward to leave attackers offside' : v === 'DROP_OFF' ? 'Backs away to protect the space behind' : 'Keeps its position' }
  },
  triggerPress: v => ({
    from: 42, us: v ? [go(66, 28, 85, 27, 0.3, 0.62), go(66, 42, 82, 36, 0.3, 0.65), at(56, 34)] : [at(66, 28), at(66, 42), at(56, 34)], them: [at(74, 34), at(89, 28), at(88, 50)], ball: [[0, -1], [0.22, -1], [0.44, -2]], text: v ? 'A back pass sets off a sprint to the ball' : 'Stays in place when they pass back',
  }),
  preventShortGk: v => ({
    from: 45, us: v ? [go(82, 28, 90, 25, 0.05, 0.35), go(82, 42, 90, 43, 0.05, 0.35), at(62, 34)] : [at(76, 28), at(76, 42), at(62, 34)], them: [at(101, 34), at(93, 22), at(93, 46), at(58, 40)], ball: v ? [[0, -1], [0.45, -1], [0.78, -4]] : [[0, -1], [0.35, -1], [0.52, -2]], text: v ? 'Blocks short options, so they kick long' : 'Lets their goalkeeper pass short',
  }),
}

/** What one setting of a team instruction looks like. */
export const teamScene = (key: keyof TeamInstructions, value: Value): Scene => (team[key] as (v: Value) => Scene)(value)

export const dutyScene = (duty: string): Scene => ({
  from: 34, star: [0], us: [duty === 'DEFEND' ? go(46, 44, 48, 44) : duty === 'SUPPORT' ? go(46, 44, 63, 46) : go(46, 44, 86, 44, 0.12, 0.7), go(52, 24, 66, 22), go(68, 34, 80, 32)], them: row(82, [18, 50]), ball: [[0, 1], [0.5, 1], [0.72, duty === 'ATTACK' ? 0 : 2]],
  text: duty === 'DEFEND' ? 'Stays back when the team attacks' : duty === 'SUPPORT' ? 'Follows the attack and offers a pass' : 'Runs forward ahead of the ball',
})

const player: Record<string, (on: boolean) => Scene> = {
  STAY_WIDER: on => ({ from: 40, us: [on ? go(70, 15, 72, 4) : at(70, 15), at(56, 30), at(76, 36)], them: [at(82, 14), at(84, 32)], ball: [[0, 1], [0.6, 1], [0.78, 0]], text: on ? 'Moves out to the touchline' : 'Keeps the normal width' }),
  MOVE_INTO_CHANNELS: on => ({ from: 45, us: [on ? go(76, 34, 90, 18, 0.15, 0.62) : at(76, 34), at(60, 30)], them: row(83, BACK), ball: [[0, 1], [0.35, 1], [0.64, 0]], zone: on ? { x0: 72, x1: 98, y0: 13, y1: 23 } : undefined, text: on ? 'Runs between centre-back and full-back' : 'Stays between the centre-backs' }),
  ROAM: on => ({ from: 40, us: [on ? [[0.05, 64, 34], [0.25, 70, 18], [0.45, 80, 30], [0.65, 72, 50], [0.85, 62, 40]] : at(64, 34), at(52, 28), at(78, 40)], them: row(84, [24, 44]), ball: [[0, 1]], text: on ? 'Leaves the position to find space' : 'Stays near the position' }),
  HOLD_POSITION: on => ({ from: 32, us: [on ? at(46, 34) : go(46, 34, 62, 38), go(52, 16, 68, 16), go(52, 52, 68, 52)], them: row(80, [24, 44]), ball: [[0, 1]], text: on ? 'Stays put while others move' : 'Moves up with the team' }),
  GET_FORWARD: on => ({ from: 40, us: [on ? go(54, 44, 88, 42, 0.12, 0.65) : go(54, 44, 66, 44), go(60, 22, 68, 22)], them: row(84, [20, 34, 52]), ball: [[0, 1], [0.45, 1], [0.68, 0]], text: on ? 'Joins the attack near the box' : 'Follows at a normal distance' }),
  STAY_BACK: on => ({ from: 28, us: [on ? at(40, 54) : go(40, 54, 66, 56), go(46, 24, 62, 24), go(56, 40, 74, 40)], them: row(78, [26, 48]), ball: [[0, 1]], text: on ? 'Stays behind to guard against counters' : 'Goes up with the attack' }),
  MORE_RISK: on => ({ from: 42, us: [at(56, 34), at(54, 54), go(74, 30, 90, 32, 0.2, 0.62)], them: [at(68, 26), at(68, 42), at(80, 24), at(80, 44)], ball: on ? [[0, 0], [0.3, 0], [0.62, 2]] : [[0, 0], [0.3, 0], [0.46, 1]], text: on ? 'Tries the difficult pass between opponents' : 'Takes the safe pass' }),
  SHOOT_MORE: on => ({ from: 48, us: [at(80, 30), at(82, 52)], them: [at(90, 26), at(90, 42), at(104, 34)], ball: on ? [[0, 0], [0.3, 0], [0.5, GOAL]] : [[0, 0], [0.3, 0], [0.48, 1]], text: on ? 'Shoots when there is a chance' : 'Looks for a teammate first' }),
  DRIBBLE_MORE: on => ({ from: 42, us: [on ? [[0.1, 62, 50], [0.35, 72, 56], [0.65, 90, 50]] : at(62, 50), at(60, 26)], them: [at(74, 49), at(86, 34)], ball: on ? [[0, 0]] : [[0, 0], [0.35, 0], [0.55, 1]], text: on ? 'Runs past the defender with the ball' : 'Passes before reaching the defender' }),
  CROSS_MORE: on => ({ from: 48, us: [go(74, 60, 90, 61, 0.05, 0.4), go(80, 36, 97, 36, 0.1, 0.62), at(74, 48)], them: [at(94, 28), at(93, 44)], ball: on ? [[0, 0], [0.42, 0], [0.64, 1]] : [[0, 0], [0.42, 0], [0.58, 2]], text: on ? 'Puts the ball into the box' : 'Often passes back instead' }),
  PRESS_MORE: on => ({ from: 40, us: [on ? go(56, 26, 71, 33, 0.1, 0.42) : go(56, 26, 62, 29, 0.1, 0.6), at(54, 46)], them: [at(74, 34), at(80, 54)], ball: [[0, -1]], text: on ? 'Sprints to close down the ball' : 'Closes down at a normal pace' }),
  TACKLE_HARDER: on => ({ from: 34, us: [on ? go(54, 34, 65, 34, 0.1, 0.42) : go(54, 34, 60, 34, 0.1, 0.5), at(48, 50)], them: [at(66, 34)], ball: on ? [[0, -1], [0.42, -1], [0.48, 0], [0.62, 0], [0.76, 1]] : [[0, -1]], text: on ? 'Goes in for the ball, with more fouls' : 'Stands up and waits for a mistake' }),
  MARK_TIGHTER: on => ({ from: 10, us: [on ? [[0.1, 32, 28], [0.35, 40, 25], [0.75, 38, 45]] : go(32, 28, 33, 36, 0.35, 0.75), at(32, 50)], them: [[[0.35, 43, 25], [0.75, 41, 46]], at(60, 34)], ball: [[0, -2]], text: on ? 'Stays right next to the opponent' : 'Leaves the opponent a few metres' }),
}
/** What a personal instruction changes, or null if there is no picture for it. */
export const playerScene = (id: string, on: boolean): Scene | null => { const s = player[id]?.(on); return s ? { star: [0], ...s } : null }

/** What a change in the match plan does to a balanced team: instruction, before, after. */
export const MOVE_SCENES: Record<string, [keyof TeamInstructions, Value, Value]> = {
  ATTACK_LEFT: ['focus', 'BALANCED', 'LEFT'], ATTACK_RIGHT: ['focus', 'BALANCED', 'RIGHT'], RUN_BEHIND: ['passIntoSpace', false, true], PRESS_BUILD_UP: ['pressing', 3, 4], GO_LONGER: ['passing', 'MIXED', 'DIRECT'],
  GUARD_COUNTERS: ['onLoss', 'BALANCED', 'REGROUP'], STAY_NARROW: ['defensiveWidth', 3, 2], DEFEND_WIDE: ['defensiveWidth', 3, 4], CROSS_EARLY: ['earlyCrosses', false, true],
}

// ------------------------------------------------------------------ where everything is at one moment

export function along(k: Key[], t: number): [number, number] {
  if (t <= k[0][0]) return [k[0][1], k[0][2]]
  for (let i = 1; i < k.length; i++) if (t <= k[i][0]) {
    const [a, x, y] = k[i - 1], [b, x2, y2] = k[i], u = (t - a) / (b - a), e = u * u * (3 - 2 * u)
    return [x + (x2 - x) * e, y + (y2 - y) * e]
  }
  const z = k[k.length - 1]
  return [z[1], z[2]]
}
/** The ball lies just in front of whoever has it. */
function where(s: Scene, w: Holder, when: number): [number, number] {
  if (typeof w !== 'number') return w
  const [x, y] = w >= 0 ? along(s.us[w], when) : along(s.them[-1 - w], when)
  return [x + (w >= 0 ? 2.6 : -2.6), y + 1.6]
}
/** Every pass and shot, from where it is played to where it arrives. */
export const passes = (s: Scene) => s.ball.slice(1).flatMap(([t, who], i) => (who === s.ball[i][1] ? [] : [[where(s, s.ball[i][1], s.ball[i][0]), where(s, who, t)]]))
export function ballAt(s: Scene, t: number): [number, number] {
  let i = 0
  while (i + 1 < s.ball.length && t >= s.ball[i + 1][0]) i++
  const [a, from] = s.ball[i], next = s.ball[i + 1]
  if (!next || next[1] === from) return where(s, from, t)
  const u = (t - a) / (next[0] - a), p = where(s, from, a), q = where(s, next[1], next[0])
  return [p[0] + (q[0] - p[0]) * u, p[1] + (q[1] - p[1]) * u]
}
