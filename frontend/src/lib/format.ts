const day = (iso: string) => new Date(iso.slice(0, 10) + 'T12:00:00')
export const date = (iso: string) => day(iso).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' })
export const shortDate = (iso: string) => day(iso).toLocaleDateString('en-GB', { weekday: 'short', day: 'numeric', month: 'short' })
export const longDate = (iso: string) => day(iso).toLocaleDateString('en-GB', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' })
export const time = (t: string) => t.slice(0, 5)
export const money = (v: number) => (v >= 1e6 ? `€${(v / 1e6).toFixed(v >= 1e7 ? 0 : 1)}m` : v >= 1e3 ? `€${Math.round(v / 1e3)}k` : `€${v}`)
export const pct = (v: number) => `${Math.round(v * 100)}%`
/** For searching: lower case without accents. */
export const plain = (s: string) => s.toLowerCase().normalize('NFD').replace(/\p{M}/gu, '')
export const signed = (v: number, dp = 0) => (v > 0 ? '+' : v < 0 ? '−' : '') + Math.abs(v).toFixed(dp)
/** COUNTER_PRESS to "Counter press". */
export const words = (s: string) => { const t = s.replace(/_/g, ' ').toLowerCase(); return (t.charAt(0).toUpperCase() + t.slice(1)).replace(/\b(Champions|Europa|Conference) league/, '$1 League') }
export const ordinal = (n: number) => n + (Math.floor((n % 100) / 10) === 1 ? 'th' : ({ 1: 'st', 2: 'nd', 3: 'rd' } as Record<number, string>)[n % 10] ?? 'th')
export const surname = (n: string) => n.split(' ').slice(n.split(' ').length > 1 ? 1 : 0).join(' ')
const ROUND: Record<number, string> = { 1: 'Final', 2: 'Semi-final', 4: 'Quarter-final', 8: 'Last sixteen', 12: 'Knockout play-off' }
/** @param f.ties ties in the same round, which gives late rounds their name */
export const stageName = (f: { stage: string; round: number; leg: number; ties?: number | null }) => ({
  KNOCKOUT: (ROUND[f.ties ?? 0] ?? `Knockout round ${f.round}`) + (f.ties === 1 ? '' : `, leg ${f.leg}`), LEAGUE: `Matchday ${f.round}`, CUP: ROUND[f.ties ?? 0] ?? `Round ${f.round}`, PLAYOFF_SEMI: `Play-off semi-final, leg ${f.leg}`, PLAYOFF_FINAL: 'Play-off final', RELEGATION_PLAYOFF: `Relegation play-off, leg ${f.leg}` })[f.stage] ?? words(f.stage)
export const minute = (second: number, period: number) => { const m = Math.floor(second / 60) + 1, cap = [45, 90, 105, 120][period - 1] ?? 120; return m > cap ? `${cap}+${m - cap}` : `${m}` }

const lum = (hex: string) => { const [r, g, b] = [1, 3, 5].map(i => { const v = parseInt(hex.slice(i, i + 2), 16) / 255; return v <= 0.03928 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4 }); return 0.2126 * r + 0.7152 * g + 0.0722 * b }
export const ink = (hex: string) => (lum(hex) > 0.32 ? '#0a111d' : '#ffffff')

const rgb = (hex: string) => [1, 3, 5].map(i => parseInt(hex.slice(i, i + 2), 16))
/** Whether two shirts could be confused on the pitch. Eyes are most sensitive to green, then red. */
export const clashes = (a: string, b: string) => { const p = rgb(a), q = rgb(b); return Math.sqrt(2 * (p[0] - q[0]) ** 2 + 4 * (p[1] - q[1]) ** 2 + 3 * (p[2] - q[2]) ** 2) < 230 }
/** Shirt colours for a match: the away team changes when its first colour is too close to the home team's. */
export const kits = (f: { homePrimary: string; awayPrimary: string; awaySecondary: string }): [string, string] => [f.homePrimary, [f.awayPrimary, f.awaySecondary, '#f4f6fa', '#17213a'].find(k => !clashes(k, f.homePrimary)) ?? f.awayPrimary]
/** An estimated level: one number when it is known, otherwise from and to. */
export const between = (e: { low: number; high: number }) => (Math.round(e.low) === Math.round(e.high) ? `${Math.round(e.low)}` : `${Math.round(e.low)}–${Math.round(e.high)}`)
