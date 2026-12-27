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

type Place = { x: number; y: number }
/** Players run to their new places instead of jumping there. {@code put} records a place the user dragged someone to. */
function useGlide(target: Place[]) {
  const key = JSON.stringify(target.map(p => [p.x, p.y])), from = useRef(target), [now, setNow] = useState(target)
  useEffect(() => {
    const to = (JSON.parse(key) as number[][]).map(([x, y]) => ({ x, y })), start = from.current, far = to.some((p, i) => Math.hypot(p.x - start[i].x, p.y - start[i].y) > 0.5)
    const quick = !far || matchMedia('(prefers-reduced-motion: reduce)').matches
    let id = 0, began: number | null = null
    const f = (t: number) => {
      began ??= t
      const u = quick ? 1 : Math.min(1, (t - began) / 650), e = 1 - (1 - u) ** 3
      from.current = to.map((p, i) => ({ x: start[i].x + (p.x - start[i].x) * e, y: start[i].y + (p.y - start[i].y) * e }))
      setNow(from.current)
      if (u < 1) id = requestAnimationFrame(f)
    }
    id = requestAnimationFrame(f)
    return () => cancelAnimationFrame(id)
  }, [key])
  const put = (i: number, p: Place) => { from.current = from.current.map((q, k) => (k === i ? p : q)) }
  return [now, put] as const
}

/**
 * The pitch seen from behind the team, attacking upwards. In the base view players can be dragged; in a phase view the
 * tokens stand where the tactical engine will place them, with arrows from their starting positions. A squad player can be dropped on a place when {@code onDropPlayer} is given.
 */
export function TacticBoard({ slots, tokens, codes, shape, selected, onSelect, onMove, color, maxFromTop, ball, onDropPlayer }: { slots: Slot[]; tokens: (Token | null)[]; codes: string[]; shape: Shape | null; selected: number | null; onSelect: (i: number) => void; onMove?: (i: number, x: number, y: number) => void; color: string; maxFromTop?: number; ball?: { x: number; ours: boolean } | null; onDropPlayer?: (slot: number, player: number) => void }) {
  const box = useRef<HTMLDivElement>(null), [w, setW] = useState(560), [winH, setWinH] = useState(innerHeight)
  useEffect(() => { const f = () => setWinH(innerHeight); addEventListener('resize', f); return () => removeEventListener('resize', f) }, [])
  useEffect(() => { const o = new ResizeObserver(([e]) => setW(e.contentRect.width)); o.observe(box.current!); return () => o.disconnect() }, [])
  const [over, setOver] = useState<number | null>(null), [glide, put] = useGlide(shape ? shape.points : slots)
  const photos = usePhotos(tokens.map(t => t?.photo))
  const s = (w - PAD * 2) / W, h = Math.min(L * s * 0.86 + PAD + FOOT, winH <= 500 && w > 0 && matchMedia?.('(pointer: coarse)').matches ? Math.max(270, winH - 96) : Math.max(520, winH - (maxFromTop ?? 235))), sy = (h - PAD - FOOT) / L
  const px = (y: number) => PAD + y * s, py = (x: number) => PAD + (L - x) * sy
  const small = h < 330, r = Math.max(small ? 14 : 17, Math.min(27, w / 23, h / 24)), pic = r * 0.95
  const nearest = (e: React.DragEvent) => {
    const b = box.current!.getBoundingClientRect(), all = glide.map((p, i) => ({ i, d: Math.hypot(px(p.y) - (e.clientX - b.left), py(p.x) - (e.clientY - b.top)) })).sort((a, c) => a.d - c.d)
    return all[0].d < r * 2.6 ? all[0].i : null
  }
  // On a small pitch the role and the rating stand beside the face, so a name does not cover the player behind.
  const left = small ? -r - 27 : -r - 12, right = small ? r - 2 : r - 14, side = small ? -5 : r - 5
  return (
    <div ref={box} className="w-full bg-[#0f2a24]" onDragOver={onDropPlayer && (e => { if (!e.dataTransfer.types.includes('text/player')) return; e.preventDefault(); setOver(nearest(e)) })} onDragLeave={() => setOver(null)}
      onDrop={onDropPlayer && (e => { const id = Number(e.dataTransfer.getData('text/player')), i = nearest(e); setOver(null); if (id && i !== null) { e.preventDefault(); onDropPlayer(i, id) } })}>
      <Stage width={w} height={h} role="img" aria-label={(shape ? `Shape ${shape.label}: ` : 'Formation: ') + slots.map((x, i) => `${codes[i] ?? x.role} ${tokens[i]?.name ?? 'empty'}${tokens[i]?.captain ? ' (captain)' : ''}`).join(', ')}>
        <Layer listening={false}>
          <Rect width={w} height={h} fillLinearGradientStartPoint={{ x: 0, y: 0 }} fillLinearGradientEndPoint={{ x: 0, y: h }} fillLinearGradientColorStops={[0, '#12352c', 1, '#0b211c']} />
          {Array.from({ length: 7 }, (_, i) => <Rect key={i} x={PAD} y={PAD + i * 15 * sy} width={W * s} height={(15 * sy) / 2} fill="#ffffff" opacity={0.022} />)}
          <Rect x={PAD} y={PAD} width={W * s} height={L * sy} {...LINE} /><Line points={[PAD, py(52.5), PAD + W * s, py(52.5)]} {...LINE} /><Circle x={px(34)} y={py(52.5)} radius={9.15 * s} {...LINE} /><Circle x={px(34)} y={py(52.5)} radius={2.5} fill="#4a7a6b" />
          {[0, 1].map(e => <Group key={e}><Rect x={px(13.84)} y={e ? py(16.5) : py(L)} width={40.32 * s} height={16.5 * sy} {...LINE} /><Rect x={px(24.84)} y={e ? py(5.5) : py(L)} width={18.32 * s} height={5.5 * sy} {...LINE} /><Rect x={px(30.34)} y={e ? py(0) : py(L) - 7} width={7.32 * s} height={7} {...LINE} /></Group>)}
        </Layer>
        <Layer>
          {shape && shape.points.map((p, i) => Math.hypot(p.x - slots[i].x, p.y - slots[i].y) > 3 && <Arrow key={i} points={[px(slots[i].y), py(slots[i].x), px(p.y), py(p.x)]} stroke="#c9e6db" opacity={0.42} strokeWidth={1.6} dash={[5, 5]} pointerLength={6} pointerWidth={6} fill="#c9e6db" listening={false} />)}
          {shape && ball && <Group x={px(34) + r * 0.6} y={py(ball.x)} listening={false}><Circle radius={13} fill={ball.ours ? '#4fd1a5' : '#f0616d'} opacity={0.28} /><Circle radius={6} fill="#ffffff" stroke="#0a111d" strokeWidth={1.5} /></Group>}
          {slots.map((slot, i) => {
            const at = glide[i] ?? slot, t = tokens[i], img = t?.photo ? photos[t.photo] : undefined, on = selected === i, target = over === i, drag = !shape && !!onMove && i > 0
            return (
              <Group key={i} x={px(at.y)} y={py(at.x)} draggable={drag} onClick={() => onSelect(i)} onTap={() => onSelect(i)}
                dragBoundFunc={p => ({ x: Math.max(px(2), Math.min(px(66), p.x)), y: Math.max(py(99), Math.min(py(8), p.y)) })}
                onDragStart={() => onSelect(i)} onDragEnd={(e: Konva.KonvaEventObject<DragEvent>) => { const x = Math.round((L - (e.target.y() - PAD) / sy) * 10) / 10, y = Math.round(((e.target.x() - PAD) / s) * 10) / 10; put(i, { x, y }); onMove?.(i, x, y) }}
                onMouseEnter={e => { e.target.getStage()!.container().style.cursor = drag ? 'grab' : 'pointer' }} onMouseLeave={e => { e.target.getStage()!.container().style.cursor = 'default' }}>
                {target && <Circle radius={r + 11} fill="#f2b84b" opacity={0.35} />}
                {on && <Circle radius={r + 6} stroke="#4fd1a5" strokeWidth={3} />}
                <Circle radius={r} fill={t ? color : '#0f2a24'} stroke={t?.warn ? '#f0616d' : t ? '#e6ebf3' : '#93a1b8'} strokeWidth={t?.warn ? 3 : 1.5} shadowColor="#000000" shadowBlur={9} shadowOpacity={0.55} shadowOffsetY={3} dash={t ? undefined : [4, 4]} />
                {img ? <Group clipFunc={c => { c.arc(0, 0, r - 2, 0, Math.PI * 2) }}><KImage image={img} x={-pic} y={-pic * 0.95} width={pic * 2} height={(pic * 2 * img.height) / img.width} /></Group>
                  : <Text text={t ? String(t.shirt ?? '') : '+'} width={r * 2} x={-r} y={-r * 0.5} align="center" fontSize={r} fontStyle="700" fontFamily="Barlow Condensed" fill={t ? ink(color) : '#93a1b8'} />}
                <Rect x={left} y={side} width={29} height={15} fill="#0a111d" stroke="#4a7a6b" strokeWidth={0.8} cornerRadius={2} /><Text text={codes[i] ?? ''} x={left} y={side + 1} width={29} align="center" wrap="none" fontSize={(codes[i] ?? '').length > 2 ? 11 : 12} fontStyle="600" fontFamily="Barlow Condensed" fill="#e6ebf3" />
                {t?.rating !== undefined && <><Rect x={right} y={side} width={25} height={15} fill="#0a111d" stroke="#4a7a6b" strokeWidth={0.8} cornerRadius={2} /><Text text={t.rating.toFixed(0)} x={right} y={side + 1} width={25} align="center" fontSize={12.5} fontStyle="700" fontFamily="Barlow Condensed" fill="#4fd1a5" /></>}
                {t?.captain && <><Circle x={r * 0.75} y={-r * 0.75} radius={8} fill="#f2b84b" stroke="#0a111d" strokeWidth={1.2} /><Text text="C" x={r * 0.75 - 8} y={-r * 0.75 - 6} width={16} align="center" fontSize={13} fontStyle="700" fontFamily="Barlow Condensed" fill="#0a111d" /></>}
                <Text text={t?.name ?? 'Choose a player'} x={-60} y={small ? r + 2 : r + 12} width={120} align="center" fontSize={small ? 11.5 : 12.5} fontStyle="600" fontFamily="Inter Variable" fill="#f2f5fa" shadowColor="#0a111d" shadowBlur={3} shadowOpacity={1} wrap="none" ellipsis />
              </Group>
            )
          })}
        </Layer>
      </Stage>
    </div>
  )
}
