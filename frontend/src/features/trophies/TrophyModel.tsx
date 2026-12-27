import { useId, type ReactNode } from 'react'

/** A half profile from top to bottom: height and radius. A repeated height makes a sharp edge. */
type Profile = [y: number, r: number][]
type Metal = 'silver' | 'gold'

const METAL: Record<Metal, [string, string, string, string, string]> = { silver: ['#5d6875', '#f7fafc', '#aab5c1', '#66717e', '#dbe3ea'], gold: ['#7a4f0c', '#fff0b0', '#e0ab35', '#8c5c10', '#f6d678'] }

/** The outline of something turned on a lathe, smooth between its points. */
function turned(p: Profile) {
  const right: string[] = [], left: string[] = []
  p.forEach(([y, r], i) => {
    if (!i) { right.push(`M60 ${y}L${60 + r} ${y}`); left.push(`L60 ${y}Z`); return }
    const [a, b] = p[i - 1], m = (a + y) / 2
    right.push(a === y ? `L${60 + r} ${y}` : `C${60 + b} ${m} ${60 + r} ${m} ${60 + r} ${y}`)
    left.push(a === y ? `L${60 - b} ${a}` : `C${60 - r} ${m} ${60 - b} ${m} ${60 - b} ${a}`)
  })
  return right.join('') + `L${60 - p[p.length - 1][1]} ${p[p.length - 1][0]}` + left.reverse().join('')
}

/** Both sides at once: a path drawn on the right and mirrored to the left. */
const Pair = ({ d, stroke, width, light }: { d: string; stroke: string; width: number; light: string }) => <>{[undefined, 'matrix(-1 0 0 1 120 0)'].map(t => <g key={t ?? 'right'} transform={t} fill="none" strokeLinecap="round">
  <path d={d} stroke="#1a222c" strokeWidth={width + 1.4} /><path d={d} stroke={stroke} strokeWidth={width} /><path d={d} stroke={light} strokeWidth={width * .28} opacity=".85" /></g>)}</>

interface Paint { body: Record<Metal, string>; green: string; blue: string; black: string; wood: string; marble: string }
interface Drawing { name: string; draw: (p: Paint) => ReactNode }

const Body = ({ p, fill }: { p: Profile; fill: string }) => <path d={turned(p)} fill={fill} stroke="#1a222c" strokeWidth=".7" />
const Rim = ({ y, r, fill = '#2b333d' }: { y: number; r: number; fill?: string }) => <ellipse cx="60" cy={y} rx={r} ry={r * .16} fill={fill} stroke="#e9eff4" strokeWidth=".9" />
const Band = ({ y, r, fill, h = 3 }: { y: number; r: number; fill: string; h?: number }) => <rect x={60 - r} y={y} width={2 * r} height={h} rx="1" fill={fill} stroke="#1a222c" strokeWidth=".5" />
const lit = (m: Metal) => METAL[m][1], tone = (m: Metal) => METAL[m][2]
const star = (x: number, y: number, r: number) => 'M' + Array.from({ length: 10 }, (_, i) => { const a = Math.PI * i / 5 - Math.PI / 2, d = i % 2 ? r * .42 : r; return `${(x + d * Math.cos(a)).toFixed(2)} ${(y + d * Math.sin(a)).toFixed(2)}` }).join('L') + 'Z'

/** A cup with a lid or an open rim, with or without handles: the family most trophies belong to. */
const cup = (name: string, o: { metal?: Metal; handles?: 'round' | 'high' | 'none'; lid?: boolean; plinth?: keyof Omit<Paint, 'body'>; slim?: boolean; bands?: Metal }): Drawing => ({
  name, draw: p => {
    const m = o.metal ?? 'silver', w = o.slim ? .78 : 1, r = (v: number) => v * w
    return <>
      {o.handles !== 'none' && <Pair d={o.handles === 'high' ? `M${60 + r(20)} 54C${60 + r(48)} 26 ${60 + r(48)} 84 ${60 + r(17)} 92` : `M${60 + r(21)} 56C${60 + r(44)} 48 ${60 + r(42)} 88 ${60 + r(18)} 90`} stroke={tone(m)} light={lit(m)} width={4} />}
      <Body fill={p.body[m]} p={[[46, r(24)], [50, r(22)], [70, r(22)], [94, r(16)], [108, r(5)], [122, r(4)], [128, r(7)], [134, r(5)], [146, r(17)], [150, r(17)]]} />
      {o.bands && <><Band y={62} r={r(22.4)} fill={p.body[o.bands]} /><Band y={126} r={r(7.4)} fill={p.body[o.bands]} /></>}
      {o.lid ? <><Body fill={p.body[m]} p={[[14, 1.5], [18, 3.5], [22, 1.5], [27, 3], [33, r(12)], [44, r(24)], [47, r(25)]]} /></> : <Rim y={46} r={r(24)} />}
      <Body fill={p[o.plinth ?? 'black']} p={[[150, 20], [153, 21], [172, 24], [176, 24]]} /><Band y={158} r={17} h={9} fill={p.body[m]} />
    </>
  },
})

const shield = (name: string, gems: boolean): Drawing => ({
  name, draw: p => <>
    <path d="M44 176L52 150H68L76 176Z" fill={p.black} stroke="#1a222c" />
    <circle cx="60" cy="96" r="54" fill={p.body.silver} stroke="#1a222c" /><circle cx="60" cy="96" r="50" fill="none" stroke="#4d5865" strokeWidth=".8" /><circle cx="60" cy="96" r="34" fill="none" stroke="#4d5865" strokeWidth=".8" />
    {Array.from({ length: 24 }, (_, i) => { const a = Math.PI * i / 12; return <path key={i} d={`M${60 + 35 * Math.cos(a)} ${96 + 35 * Math.sin(a)}L${60 + 49 * Math.cos(a)} ${96 + 49 * Math.sin(a)}`} stroke="#66717e" strokeWidth=".7" /> })}
    {Array.from({ length: gems ? 11 : 5 }, (_, i, n = gems ? 11 : 5) => { const a = 2 * Math.PI * i / n - Math.PI / 2; return <circle key={i} cx={60 + 42 * Math.cos(a)} cy={96 + 42 * Math.sin(a)} r={i % 2 ? 2.4 : 3.4} fill={gems ? '#2f8f6b' : tone('gold')} stroke="#f6d678" strokeWidth="1.1" /> })}
    <circle cx="60" cy="96" r="22" fill={p.body[gems ? 'silver' : 'gold']} stroke="#4d5865" /><path d={star(60, 96, 14)} fill={p.body[gems ? 'gold' : 'silver']} stroke="#4d5865" strokeWidth=".6" />
  </>,
})

const DRAWINGS: Record<string, Drawing> = {
  UCL: { name: 'Tall silver cup with two very large handles', draw: p => <>
    <Pair d="M78 28C122 22 116 78 78 92" stroke={tone('silver')} light={lit('silver')} width={6.5} />
    <Body fill={p.body.silver} p={[[14, 21], [18, 19], [34, 19], [58, 24], [84, 20], [116, 10], [136, 6.5], [142, 8], [146, 7], [164, 17], [172, 20], [176, 20]]} /><Rim y={14} r={21} />
    <path d="M44 58h32M45 62h30" stroke="#5d6875" strokeWidth=".7" /><path d={star(60, 48, 5)} fill="#7c8894" /></> },
  UEL: { name: 'Heavy silver cup without handles on a yellow marble base', draw: p => <>
    <Body fill={p.body.silver} p={[[12, 25], [17, 22], [40, 19], [78, 15], [104, 13], [112, 15], [118, 12]]} /><Rim y={12} r={25} />
    {[-15, -8, 0, 8, 15].map(x => <path key={x} d={`M${60 + x * 1.4} 17Q${60 + x * 1.05} 60 ${60 + x * .8} 110`} stroke="#5d6875" strokeWidth=".8" fill="none" />)}
    {[-13, -4.5, 4.5, 13].map((x, i) => <g key={x} fill={p.body.silver} stroke="#1a222c" strokeWidth=".6"><path d={`M${60 + x - 4} 152Q${60 + x + (i % 2 ? 3 : -3)} 134 ${60 + x - 2} 118H${60 + x + 3}Q${60 + x + 5} 136 ${60 + x + 4} 152Z`} /><circle cx={60 + x} cy="116" r="3.6" /></g>)}
    <Body fill={p.marble} p={[[150, 23], [153, 25], [172, 27], [176, 27]]} /></> },
  UECL: { name: 'Slender silver cup made of curved bars on a dark base', draw: p => <>
    {[-1, -.72, -.4, 0, .4, .72, 1].map(k => <g key={k} fill="none" strokeLinecap="round"><path d={`M${60 + 23 * k} 16C${60 + 27 * k} 66 ${60 + 5 * k - 6} 104 ${60 + 9 * k} 152`} stroke="#1a222c" strokeWidth="6" /><path d={`M${60 + 23 * k} 16C${60 + 27 * k} 66 ${60 + 5 * k - 6} 104 ${60 + 9 * k} 152`} stroke={tone('silver')} strokeWidth="4.8" /><path d={`M${60 + 23 * k} 16C${60 + 27 * k} 66 ${60 + 5 * k - 6} 104 ${60 + 9 * k} 152`} stroke={lit('silver')} strokeWidth="1.4" /></g>)}
    <Rim y={16} r={25} fill="none" /><Body fill={p.black} p={[[150, 15], [154, 18], [172, 21], [176, 21]]} /><Band y={160} r={14} fill="#38b26a" /></> },
  ENG1: { name: 'Silver cup with a golden crown and lions on a green stone base', draw: p => <>
    <Pair d="M80 60C104 48 104 92 79 100" stroke={tone('gold')} light={lit('gold')} width={4.5} />
    {[34, 86].map(x => <circle key={x} cx={x === 34 ? 37 : 83} cy="57" r="6" fill={p.body.gold} stroke="#5c3b08" strokeWidth=".8" />)}
    <Body fill={p.body.silver} p={[[38, 14], [44, 23], [50, 24], [76, 23], [104, 16], [114, 6], [122, 5], [130, 9], [140, 20], [144, 21]]} /><path d="M37 52h46M38 78h44" stroke="#5d6875" strokeWidth=".8" />
    <path d="M44 38L40 17L50 27L60 11L70 27L80 17L76 38Z" fill={p.body.gold} stroke="#5c3b08" strokeWidth=".9" strokeLinejoin="round" />{[40, 60, 80].map(x => <circle key={x} cx={x} cy={x === 60 ? 11 : 17} r="2.4" fill={lit('gold')} />)}
    <Body fill={p.green} p={[[144, 22], [147, 24], [172, 25], [176, 25]]} /><Band y={155} r={24.5} h={8} fill={p.body.silver} /></> },
  ENG2: cup('Silver cup with a lid and two handles', { lid: true, handles: 'round' }),
  ENGCUP: { name: 'Silver cup with a lid and two handles on a tall black plinth', draw: p => <>
    <Pair d="M79 52C108 32 104 82 76 88" stroke={tone('silver')} light={lit('silver')} width={4.2} />
    <Body fill={p.body.silver} p={[[42, 22], [47, 21], [66, 22], [90, 14], [100, 5], [110, 4.5], [122, 15], [126, 16]]} /><path d="M39 60Q60 68 81 60M41 70Q60 78 79 70" fill="none" stroke="#5d6875" strokeWidth=".9" />
    <Body fill={p.body.silver} p={[[8, 1.2], [12, 3.4], [17, 1.6], [23, 3], [30, 11], [39, 21], [43, 23]]} />
    <Body fill={p.black} p={[[126, 18], [130, 20], [170, 24], [176, 25]]} />{[136, 150].map(y => <Band key={y} y={y} r={y === 136 ? 20.5 : 22.3} h={8} fill={p.body.silver} />)}</> },
  ESP1: { name: 'Broad silver cup with two handles on a dark base', draw: p => <>
    <Pair d="M83 40C108 40 104 78 78 88" stroke={tone('silver')} light={lit('silver')} width={5} />
    <Body fill={p.body.silver} p={[[28, 28], [33, 25], [52, 25], [84, 21], [106, 9], [120, 6], [130, 10], [142, 20], [148, 21]]} /><Rim y={28} r={28} /><Band y={56} r={25} fill={p.body.gold} h={3.5} />
    <Body fill={p.black} p={[[148, 22], [152, 24], [172, 26], [176, 26]]} /><Band y={157} r={18} h={9} fill={p.body.silver} /></> },
  ESPCUP: cup('Tall, richly decorated silver cup with high handles', { handles: 'high', slim: true, bands: 'gold', plinth: 'wood' }),
  ITA1: { name: 'Golden ring of figures on a blue stone base', draw: p => <>
    <Body fill={p.body.gold} p={[[24, 27], [30, 29], [46, 29], [54, 25], [54, 21], [92, 13], [122, 10], [132, 14], [138, 20]]} /><Rim y={24} r={27} fill="#5c3b08" />
    {[-22, -13, -4.5, 4.5, 13, 22].map(x => <g key={x} fill={lit('gold')} stroke="#7a4f0c" strokeWidth=".6"><circle cx={60 + x} cy="33" r="2.6" /><path d={`M${60 + x - 2.6} 47L${60 + x} 36L${60 + x + 2.6} 47Z`} /></g>)}
    <path d="M44 62Q60 72 76 62M48 82Q60 90 72 82" fill="none" stroke="#8c5c10" /><Body fill={p.blue} p={[[138, 22], [142, 24], [172, 27], [176, 27]]} /><Band y={152} r={25.4} h={8} fill={p.body.gold} /></> },
  ITACUP: { name: 'Wide golden bowl on a wooden base', draw: p => <>
    <Body fill={p.body.gold} p={[[50, 40], [56, 38], [76, 32], [96, 12], [106, 6], [124, 6], [136, 18], [142, 20]]} /><Rim y={50} r={40} fill="#5c3b08" />{[...Array(9)].map((_, i) => <path key={i} d={`M${28 + 8 * i} 57Q${40 + 5 * i} 84 ${54 + 1.5 * i} 98`} stroke="#8c5c10" strokeWidth=".7" fill="none" />)}
    <Body fill={p.wood} p={[[142, 23], [146, 25], [172, 27], [176, 27]]} /><Band y={154} r={17} h={9} fill={p.body.gold} /></> },
  GER1: shield('The championship shield, a round silver plate with green stones', true), GER2: shield('Round silver plate', false), NED1: shield('Round championship plate with a golden centre', false),
  GERCUP: { name: 'Golden goblet with green stones', draw: p => <>
    <Body fill={p.body.gold} p={[[22, 25], [28, 23], [58, 23], [80, 17], [92, 7], [104, 5], [110, 9], [116, 5], [128, 8], [144, 24], [150, 26]]} /><Rim y={22} r={25} fill="#5c3b08" />
    <path d="M37 38h46M37 60h46" stroke="#8c5c10" />{[-16, -5.5, 5.5, 16].map(x => <ellipse key={x} cx={60 + x} cy="49" rx="3" ry="5" fill="#2f8f6b" stroke={lit('gold')} strokeWidth="1.2" />)}<circle cx="60" cy="110" r="3" fill="#2f8f6b" stroke={lit('gold')} />
    <Body fill={p.wood} p={[[150, 25], [154, 27], [172, 28], [176, 28]]} /><Band y={159} r={18} h={8} fill={p.body.gold} /></> },
  FRA1: { name: 'Standing silver hexagon with an open centre', draw: p => <>
    <path fillRule="evenodd" d="M60 14L104 40V92L60 118L16 92V40ZM60 36L35 51V81L60 96L85 81V51Z" fill={p.body.silver} stroke="#1a222c" strokeLinejoin="round" /><path d="M60 14V36M104 40L85 51M104 92L85 81M60 118V96M16 92L35 81M16 40L35 51" stroke="#4d5865" strokeWidth=".9" />
    <path d="M60 14L104 40L85 51L60 36Z" fill="#ffffff55" /><path d="M60 118L16 92L35 81L60 96Z" fill="#0b121a44" /><Body fill={p.body.silver} p={[[116, 8], [134, 6], [150, 18], [152, 18]]} /><Body fill={p.black} p={[[152, 20], [156, 22], [172, 24], [176, 24]]} /></> },
  FRACUP: { name: 'Tall silver vase with golden bands', draw: p => <>
    <Body fill={p.body.silver} p={[[14, 17], [20, 14], [44, 15], [72, 20], [100, 16], [122, 7], [130, 9], [142, 18], [148, 19]]} /><Rim y={14} r={17} />{[[28, 14.4], [84, 19.4]].map(([y, r]) => <Band key={y} y={y} r={r} fill={p.body.gold} />)}
    <Body fill={p.wood} p={[[148, 21], [152, 23], [172, 25], [176, 25]]} /><Band y={157} r={17} h={9} fill={p.body.gold} /></> },
  SCO1: cup('Silver cup with a lid and high handles', { lid: true, handles: 'high' }), TUR1: cup('Silver cup with golden bands', { handles: 'high', bands: 'gold' }), POR1: cup('Tall silver cup with golden bands', { handles: 'round', slim: true, bands: 'gold' }),
  GRE1: cup('Slender silver cup', { handles: 'high', slim: true, plinth: 'blue' }), BEL1: cup('Golden cup on a black base', { metal: 'gold', handles: 'none' }), AUT1: shield('Round championship plate', false), SUI1: cup('Silver cup with a lid', { lid: true, handles: 'none' }),
  SWE1: cup('Silver cup with a lid on a blue base', { lid: true, handles: 'round', plinth: 'blue', slim: true }), CRO1: cup('Silver cup on a blue base', { handles: 'round', plinth: 'blue' }),
}
const PLAIN = [cup('Silver cup', { handles: 'round' }), cup('Silver cup with golden bands on a wooden base', { handles: 'round', bands: 'gold', plinth: 'wood' }), cup('Silver cup with high handles', { handles: 'high', plinth: 'green' })]
const drawing = (code: string) => DRAWINGS[code] ?? PLAIN[[...code].reduce((n, x) => n + x.charCodeAt(0), 0) % PLAIN.length]

/** What the drawing shows, for people who cannot see it. */
export const trophyLooks = (code: string) => drawing(code).name

/** A drawn model that follows the shape of the real trophy. It stands on the bottom edge of its box. */
export function TrophyModel({ code, className }: { code: string; className?: string }) {
  const id = useId(), url = (k: string) => `url(#${id}-${k})`
  const plain: [string, string, string][] = [['green', '#0d3b2a', '#2f8f63'], ['blue', '#14295c', '#4569bd'], ['black', '#0b0d11', '#454c57'], ['wood', '#3c1f10', '#8c5530'], ['marble', '#8a6a1c', '#e6c55a']]
  return <svg viewBox="0 0 120 180" role="img" aria-label={trophyLooks(code)} className={className}>
    <defs>{(['silver', 'gold'] as const).map(m => <linearGradient key={m} id={`${id}-${m}`}>{[0, .27, .5, .72, 1].map((o, i) => <stop key={o} offset={o} stopColor={METAL[m][i]} />)}</linearGradient>)}
      {plain.map(([k, dark, light]) => <linearGradient key={k} id={`${id}-${k}`}><stop offset="0" stopColor={dark} /><stop offset=".3" stopColor={light} /><stop offset="1" stopColor={dark} /></linearGradient>)}
      <radialGradient id={`${id}-shadow`}><stop offset=".3" stopColor="#000" stopOpacity=".6" /><stop offset="1" stopColor="#000" stopOpacity="0" /></radialGradient></defs>
    <ellipse cx="60" cy="175" rx="46" ry="4.5" fill={url('shadow')} />
    {drawing(code).draw({ body: { silver: url('silver'), gold: url('gold') }, green: url('green'), blue: url('blue'), black: url('black'), wood: url('wood'), marble: url('marble') })}
  </svg>
}
