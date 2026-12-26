import type Konva from 'konva'
import { useEffect, useRef, useState } from 'react'
import { Arrow, Circle, Group, Image as KImage, Layer, Line, Rect, Stage, Text } from 'react-konva'

import { ink } from '@/lib/format'
import type { Shape, Slot } from '@/types/api'

export interface Token { name: string; photo?: string; shirt?: number | null; rating?: number; warn?: string; captain?: boolean }
const L = 105, W = 68, PAD = 14, FOOT = 40
const LINE = { stroke: '#4a7a6b', strokeWidth: 1.4, listening: false }

function usePhotos(urls: (string | undefined)[]) {
  const [img, setImg] = useState<Record<string, HTMLImageElement>>({}), key = urls.join('|')
  useEffect(() => { for (const u of key.split('|')) if (u) { const i = new Image(); i.onload = () => setImg(m => (m[u] ? m : { ...m, [u]: i })); i.src = u } }, [key])
  return img
}

/**
 * The pitch seen from behind the team, attacking upwards. In the base view players can be dragged; in a phase view the
 * tokens stand where the tactical engine will place them, with arrows from their starting positions.
 */
export function TacticBoard({ slots, tokens, codes, shape, selected, onSelect, onMove, color, maxFromTop }: { slots: Slot[]; tokens: (Token | null)[]; codes: string[]; shape: Shape | null; selected: number | null; onSelect: (i: number) => void; onMove?: (i: number, x: number, y: number) => void; color: string; maxFromTop?: number }) {
  const box = useRef<HTMLDivElement>(null), [w, setW] = useState(560), [winH, setWinH] = useState(innerHeight)
  useEffect(() => { const f = () => setWinH(innerHeight); addEventListener('resize', f); return () => removeEventListener('resize', f) }, [])
  useEffect(() => { const o = new ResizeObserver(([e]) => setW(e.contentRect.width)); o.observe(box.current!); return () => o.disconnect() }, [])
  const photos = usePhotos(tokens.map(t => t?.photo))
  const s = (w - PAD * 2) / W, h = Math.min(L * s * 0.86 + PAD + FOOT, Math.max(520, winH - (maxFromTop ?? 235))), sy = (h - PAD - FOOT) / L
  const px = (y: number) => PAD + y * s, py = (x: number) => PAD + (L - x) * sy
  const r = Math.max(17, Math.min(27, w / 23, h / 24)), pic = r * 0.95
  return (
    <div ref={box} className="w-full">
      <Stage width={w} height={h} role="img" aria-label={(shape ? `Shape ${shape.label}: ` : 'Formation: ') + slots.map((x, i) => `${codes[i] ?? x.role} ${tokens[i]?.name ?? 'empty'}${tokens[i]?.captain ? ' (captain)' : ''}`).join(', ')}>
        <Layer listening={false}>
          <Rect width={w} height={h} fill="#0f2a24" />
          {Array.from({ length: 7 }, (_, i) => <Rect key={i} x={PAD} y={PAD + i * 15 * sy} width={W * s} height={(15 * sy) / 2} fill="#133228" />)}
          <Rect x={PAD} y={PAD} width={W * s} height={L * sy} {...LINE} /><Line points={[PAD, py(52.5), PAD + W * s, py(52.5)]} {...LINE} /><Circle x={px(34)} y={py(52.5)} radius={9.15 * s} {...LINE} /><Circle x={px(34)} y={py(52.5)} radius={2.5} fill="#4a7a6b" />
          {[0, 1].map(e => <Group key={e}><Rect x={px(13.84)} y={e ? py(16.5) : py(L)} width={40.32 * s} height={16.5 * sy} {...LINE} /><Rect x={px(24.84)} y={e ? py(5.5) : py(L)} width={18.32 * s} height={5.5 * sy} {...LINE} /><Rect x={px(30.34)} y={e ? py(0) : py(L) - 7} width={7.32 * s} height={7} {...LINE} /></Group>)}
        </Layer>
        <Layer>
          {shape && shape.points.map((p, i) => Math.hypot(p.x - slots[i].x, p.y - slots[i].y) > 3 && <Arrow key={i} points={[px(slots[i].y), py(slots[i].x), px(p.y), py(p.x)]} stroke="#c9e6db" opacity={0.42} strokeWidth={1.6} dash={[5, 5]} pointerLength={6} pointerWidth={6} fill="#c9e6db" listening={false} />)}
          {slots.map((slot, i) => {
            const at = shape ? shape.points[i] : slot, t = tokens[i], img = t?.photo ? photos[t.photo] : undefined, on = selected === i, drag = !shape && !!onMove && i > 0
            return (
              <Group key={i} x={px(at.y)} y={py(at.x)} draggable={drag} onClick={() => onSelect(i)} onTap={() => onSelect(i)}
                dragBoundFunc={p => ({ x: Math.max(px(2), Math.min(px(66), p.x)), y: Math.max(py(99), Math.min(py(8), p.y)) })}
                onDragStart={() => onSelect(i)} onDragEnd={(e: Konva.KonvaEventObject<DragEvent>) => onMove?.(i, Math.round((L - (e.target.y() - PAD) / sy) * 10) / 10, Math.round(((e.target.x() - PAD) / s) * 10) / 10)}
                onMouseEnter={e => { e.target.getStage()!.container().style.cursor = drag ? 'grab' : 'pointer' }} onMouseLeave={e => { e.target.getStage()!.container().style.cursor = 'default' }}>
                {on && <Circle radius={r + 6} stroke="#4fd1a5" strokeWidth={3} />}
                <Circle radius={r} fill={t ? color : '#0f2a24'} stroke={t?.warn ? '#f0616d' : t ? '#e6ebf3' : '#93a1b8'} strokeWidth={t?.warn ? 3 : 1.5} dash={t ? undefined : [4, 4]} />
                {img ? <Group clipFunc={c => { c.arc(0, 0, r - 2, 0, Math.PI * 2) }}><KImage image={img} x={-pic} y={-pic * 0.95} width={pic * 2} height={(pic * 2 * img.height) / img.width} /></Group>
                  : <Text text={t ? String(t.shirt ?? '') : '+'} width={r * 2} x={-r} y={-r * 0.5} align="center" fontSize={r} fontStyle="700" fontFamily="Barlow Condensed" fill={t ? ink(color) : '#93a1b8'} />}
                <Rect x={-r - 12} y={r - 5} width={29} height={15} fill="#0a111d" stroke="#4a7a6b" strokeWidth={0.8} cornerRadius={2} /><Text text={codes[i] ?? ''} x={-r - 12} y={r - 4} width={29} align="center" fontSize={12} fontStyle="600" fontFamily="Barlow Condensed" fill="#e6ebf3" />
                {t?.rating !== undefined && <><Rect x={r - 14} y={r - 5} width={25} height={15} fill="#0a111d" stroke="#4a7a6b" strokeWidth={0.8} cornerRadius={2} /><Text text={t.rating.toFixed(0)} x={r - 14} y={r - 4} width={25} align="center" fontSize={12.5} fontStyle="700" fontFamily="Barlow Condensed" fill="#4fd1a5" /></>}
                {t?.captain && <><Circle x={r * 0.75} y={-r * 0.75} radius={8} fill="#f2b84b" stroke="#0a111d" strokeWidth={1.2} /><Text text="C" x={r * 0.75 - 8} y={-r * 0.75 - 6} width={16} align="center" fontSize={13} fontStyle="700" fontFamily="Barlow Condensed" fill="#0a111d" /></>}
                <Text text={t?.name ?? 'Choose a player'} x={-60} y={r + 12} width={120} align="center" fontSize={12.5} fontStyle="600" fontFamily="Inter Variable" fill="#f2f5fa" shadowColor="#0a111d" shadowBlur={3} shadowOpacity={1} wrap="none" ellipsis />
              </Group>
            )
          })}
        </Layer>
      </Stage>
    </div>
  )
}
