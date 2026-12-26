import { useMutation } from '@tanstack/react-query'
import { Loader2, Play, Zap } from 'lucide-react'
import { Link, Navigate, useNavigate, useParams } from 'react-router'
import { toast } from 'sonner'

import { AwayCrest, HomeCrest, useClub } from '@/components/fixture'
import { Face, levelColor, PlayerLink } from '@/components/football'
import { Pitch } from '@/components/pitch'
import { Empty, Load, Panel, Versus } from '@/components/ui-kit'
import { Button, buttonVariants } from '@/components/ui/button'
import { SECTIONS } from '@/features/tactics/Instructions'
import { post, useApi, worldChanged } from '@/lib/api'
import { longDate, stageName, surname, time, words } from '@/lib/format'
import type { Fixture, Live, Opposition, Squad } from '@/types/api'

interface Lineup { starters: number[]; bench: number[]; notes: string[] }

export function Preview() {
  const c = useClub(), { fixtureId } = useParams(), id = Number(fixtureId)
  return <Load q={useApi<Fixture[]>(`/careers/${c.id}/fixtures`)}>{all => { const f = all.find(x => x.id === id); return f ? f.homeGoals !== null ? <Navigate to={`../report/${id}`} replace /> : <View f={f} due={c.dueFixture?.id === id} /> : <Neutral id={id} /> }}</Load>
}
function Neutral({ id }: { id: number }) { return <div className="p-4"><h1 className="text-3xl font-bold">This match has not been played</h1><p className="mt-2 text-muted-foreground">Match {id} is between two other clubs. A report appears here once it is finished.</p></div> }

function View({ f, due }: { f: Fixture; due: boolean }) {
  const c = useClub(), nav = useNavigate(), base = `/career/${c.id}`
  const line = useApi<Lineup>(`/careers/${c.id}/tactics/lineup`), squad = useApi<Squad>(`/careers/${c.id}/squad`)
  const fail = (e: Error) => { toast.error(e.message) }
  const start = useMutation({ mutationFn: (assistant: boolean) => post<Live>(`/careers/${c.id}/live/start`, { fixtureId: f.id, assistant }), onSuccess: async () => { await worldChanged(); await nav(`${base}/live`) }, onError: fail })
  const instant = useMutation({ mutationFn: () => post(`/careers/${c.id}/fixtures/${f.id}/instant`), onSuccess: async () => { await worldChanged(); await nav(`${base}/report/${f.id}`) }, onError: fail })
  const name = (id: number) => squad.data?.players.find(p => p.id === id)?.name ?? ''
  return <div className="flex flex-col gap-3">
    <header className="flex flex-wrap items-center gap-5 border border-line bg-card px-5 py-4"><HomeCrest f={f} size={54} /><AwayCrest f={f} size={54} /><div className="min-w-60 flex-1"><h1 className="text-3xl font-bold leading-tight">{f.home} v {f.away}</h1><p className="text-sm text-muted-foreground">{f.competition}, {stageName(f)}. {longDate(f.matchDate)}, {time(f.matchTime)}{f.stadium && !f.neutral ? `, ${f.stadium}` : ''}</p></div>
      {due ? <div className="flex flex-wrap gap-2"><Button size="lg" disabled={start.isPending} onClick={() => start.mutate(false)}>{start.isPending ? <Loader2 className="animate-spin" /> : <Play />}Play match live</Button><Button size="lg" variant="secondary" disabled={instant.isPending} onClick={() => instant.mutate()}>{instant.isPending ? <Loader2 className="animate-spin" /> : <Zap />}Instant result</Button></div> : <p className="text-sm text-muted-foreground">Continue to this date to play the match.</p>}</header>
    <div className="grid items-start gap-3 xl:grid-cols-[minmax(0,1.3fr)_minmax(0,1fr)]">
      <Load q={useApi<Opposition>(`/careers/${c.id}/opposition/${f.id}`)}>{o => <Panel flush title={`How ${o.club} are likely to play`} action={<span className="num text-xl font-bold">{o.formation}</span>}>
        <Pitch label={`Expected line-up of ${o.club}`}>{o.players.map(p => <g key={p.id}><circle cx={p.x} cy={p.y} r="2.5" fill={o.clubId === f.homeId ? f.homePrimary : f.awayPrimary} stroke="#fff" strokeWidth=".35" /><text x={p.x} y={p.y + 1.1} textAnchor="middle" fontSize="3" fontWeight="700" fontFamily="Barlow Condensed" fill="#fff" stroke="#0a111d" strokeWidth=".5" paintOrder="stroke">{p.shirt}</text><text x={p.x} y={p.y + 5.4} textAnchor="middle" fontSize="2.3" fill="#fff" stroke="#0f2a24" strokeWidth=".5" paintOrder="stroke">{surname(p.name)}</text><text x={p.x} y={p.y + 8} textAnchor="middle" fontSize="2" fill="#a9c8bc">{p.role}</text></g>)}</Pitch>
        <div className="grid gap-5 p-3 md:grid-cols-2"><section><h3 className="mb-1 text-lg font-semibold">Scout's notes</h3><ul className="flex flex-col gap-1.5 text-sm">{o.notes.map(n => <li key={n} className="border-l-2 border-primary/60 pl-2.5">{n}</li>)}</ul></section>
          <section><h3 className="mb-1 text-lg font-semibold">Approach</h3><dl className="grid grid-cols-[1fr_auto] gap-x-4 gap-y-0.5 text-sm [&_dt]:text-muted-foreground"><dt>Style</dt><dd>{words(o.philosophy)}</dd><dt>Shape in attack</dt><dd>{o.attackShape}</dd><dt>Shape in defence</dt><dd>{o.defendShape}</dd>{SECTIONS.flatMap(s => s.items).filter(i => ['passing', 'block', 'line', 'pressing', 'onLoss', 'onWin'].includes(i.key)).map(i => { const v = o.instructions[i.key]; return <div key={i.key} className="contents"><dt>{i.label}</dt><dd>{typeof v === 'number' ? `${v} of 5` : words(String(v))}</dd></div> })}</dl></section></div>
      </Panel>}</Load>
      <div className="flex flex-col gap-3">
        <Load q={useApi<Opposition>(`/careers/${c.id}/opposition/${f.id}`)}>{o => <Panel title="Where the match may be decided"><div className="mb-1 flex justify-between text-xs text-muted-foreground"><span className="flex items-center gap-1.5"><i className="size-2.5 bg-home" />{c.club}</span><span className="flex items-center gap-1.5">{o.club}<i className="size-2.5 bg-away" /></span></div>{o.matchups.map(m => <Versus key={m.area} label={m.area} home={m.ours} away={m.theirs} format={v => v.toFixed(0)} />)}<p className="mt-2 text-xs text-muted-foreground">Average level of the players in each area. Tactics can overcome a gap.</p></Panel>}</Load>
        <Panel title="Your line-up" flush action={<Link to={`${base}/tactics`} className={buttonVariants({ size: 'sm', variant: 'secondary' })}>Change</Link>}><Load q={line}>{l => <>{l.notes.length > 0 && <ul className="border-b border-line px-3 py-2 text-sm text-warn">{l.notes.map(n => <li key={n}>{n}</li>)}</ul>}<ol>{l.starters.map(p => { const x = squad.data?.players.find(k => k.id === p); return <li key={p} className="flex items-center gap-2.5 border-b border-line/60 px-3 py-1 text-sm"><Face id={p} name={name(p)} size={24} /><PlayerLink id={p} className="font-medium">{name(p)}</PlayerLink><span className="text-xs text-muted-foreground">{x?.positions.split(',')[0]}</span>{x && <b className="num ml-auto text-[17px]" style={{ color: levelColor(x.ability) }}>{Math.round(x.ability)}</b>}</li> })}</ol><p className="px-3 py-2 text-sm text-muted-foreground"><span className="font-medium text-foreground">Bench:</span> {l.bench.map(name).map(surname).join(', ') || 'empty'}</p>{!l.starters.length && <Empty>No line-up yet.</Empty>}</>}</Load></Panel>
      </div>
    </div>
  </div>
}
