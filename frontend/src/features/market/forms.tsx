import { useMutation } from '@tanstack/react-query'
import { useState } from 'react'
import { toast } from 'sonner'

import { useClub } from '@/components/fixture'
import { Face, PlayerLink, Pos } from '@/components/football'
import { Load, Segmented } from '@/components/ui-kit'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { Switch } from '@/components/ui/switch'
import { selectClass } from '@/features/tactics/SlotEditor'
import { post, useApi, worldChanged } from '@/lib/api'
import { between, date, money, pct, words } from '@/lib/format'
import { cn } from '@/lib/utils'
import type { Answer, Assessment, Contract, Deal, LoanTerms, Offer, Renewal } from '@/types/api'

export const ROLES: Record<string, string> = { STAR: 'Star player', IMPORTANT: 'Important player', REGULAR: 'Regular starter', SQUAD: 'Squad player', IMPACT: 'Impact substitute', PROSPECT: 'Prospect', BACKUP: 'Backup' }

/** An amount of money, shown in readable form beside the exact value. */
export function Money({ label, value, onChange, step = 1000, hint }: { label: string; value: number; onChange: (v: number) => void; step?: number; hint?: string }) {
  return <label className="text-sm"><span className="flex justify-between gap-2"><span>{label}</span><span className="num text-[15px] text-muted-foreground">{money(value)}</span></span><Input type="number" min={0} step={step} className="mt-1 h-8" value={value} onChange={e => onChange(Math.max(0, Math.round(Number(e.target.value))))} />{hint && <span className="mt-0.5 block text-xs text-muted-foreground">{hint}</span>}</label>
}
const Choice = ({ label, value, onChange, options }: { label: string; value: string | number; onChange: (v: string) => void; options: [string | number, string][] }) => <label className="text-sm">{label}<select className={cn(selectClass, 'mt-1')} value={value} onChange={e => onChange(e.target.value)}>{options.map(([v, l]) => <option key={v} value={v}>{l}</option>)}</select></label>

/** What the staff know about a target, and the offer to the club. */
export function Target({ player, deal, close }: { player: number; deal?: Deal; close: () => void }) {
  const c = useClub()
  return <Dialog open onOpenChange={o => !o && close()}><DialogContent className="max-h-[92dvh] overflow-y-auto sm:max-w-3xl"><Load q={useApi<Assessment>(`/careers/${c.id}/market/players/${player}`)}>{a => <TargetBody a={a} deal={deal} close={close} />}</Load></DialogContent></Dialog>
}

function TargetBody({ a, deal, close }: { a: Assessment; deal?: Deal; close: () => void }) {
  const c = useClub(), p = a.player, free = p.clubId === null, round = (v: number) => { const k = 10 ** Math.max(0, String(Math.round(v)).length - 2); return Math.round(v / k) * k }, start = deal?.asking ?? deal?.offer?.fee ?? round(a.priceLow ?? 0)
  const year = Number(c.today.slice(0, 4)) + (c.today.slice(5, 7) >= '07' ? 1 : 0)
  const [kind, setKind] = useState(deal?.kind === 'LOAN' ? 'LOAN' : 'TRANSFER'), [o, setO] = useState<Offer>(deal?.offer ? { ...deal.offer, fee: start } : { fee: start, instalments: 0, addOn: 0, addOnMatches: 20, sellOn: 0 })
  const [l, setL] = useState<LoanTerms>(deal?.loan ?? { fee: 0, wageShare: 1, minShare: 0.35, until: `${year}-06-30`, recall: false, option: null, obligation: false, objective: '' })
  const bid = useMutation({ mutationFn: () => post(`/careers/${c.id}/market/bids`, { playerId: p.id, ...(free ? {} : kind === 'LOAN' ? { loan: l } : { offer: o }) }), onSuccess: async () => { await worldChanged(); toast.success(free ? `Talks with ${p.name} can begin` : 'Offer sent. The club answers after a day.'); close() }, onError: e => toast.error(e.message) })
  return <>
    <DialogHeader><div className="flex items-center gap-4"><Face id={p.id} name={p.name} size={74} /><div><DialogTitle className="text-3xl leading-tight">{p.name}</DialogTitle><DialogDescription>{p.age} years, {p.club}, contract until {date(p.contractUntil)}</DialogDescription><span className="mt-1 flex gap-1">{p.positions.split(',').map(x => <Pos key={x} value={x} />)}</span></div>
      <span className="ml-auto pr-6 text-right"><span className="num block text-3xl font-bold">{between(p.abilityRange)}<span className="text-muted-foreground"> / {between(p.potentialRange)}</span></span><span className="text-xs text-muted-foreground">Ability / potential</span></span></div></DialogHeader>
    {a.obstacle && <p className="border-l-4 border-bad bg-card px-3 py-2 text-sm">{a.obstacle}</p>}
    <div className="grid gap-4 sm:grid-cols-2">
      <dl className="grid grid-cols-[auto_1fr] content-start gap-x-5 gap-y-1.5 border border-line bg-card p-3 text-sm [&_dd]:text-right [&_dt]:text-muted-foreground">
        <dt>Interest</dt><dd className={cn('font-semibold', a.interest === 'Keen' ? 'text-good' : a.interest === 'Not interested' ? 'text-bad' : 'text-warn')}>{a.interest}</dd>
        {a.priceLow !== null && <><dt>Expected price</dt><dd>{money(a.priceLow)} to {money(a.priceHigh!)}</dd></>}<dt>Expected wage</dt><dd>{money(a.wageEstimate)} a week</dd><dt>Would come as</dt><dd>{ROLES[a.role]}</dd><dt>Agent</dt><dd>{a.agent}, {words(a.agentStyle).toLowerCase()}</dd><dt>Relationship with agent</dt><dd>{a.agentRelation}</dd></dl>
      <div className="border border-line bg-card p-3 text-sm"><h3 className="mb-1 text-[16px] font-semibold">What the player thinks</h3>{a.thoughts.length ? <ul>{a.thoughts.map(t => <li key={t.text} className="flex gap-2 py-0.5"><span aria-hidden className={t.value > 0 ? 'text-good' : 'text-bad'}>{t.value > 0 ? '+' : '−'}</span><span><span className="sr-only">{t.value > 0 ? 'For: ' : 'Against: '}</span>{t.text}</span></li>)}</ul> : <p className="text-muted-foreground">No strong opinion.</p>}
        {a.fit && a.fit.gaps.length > 0 && <p className="mt-2 text-xs text-muted-foreground">Below what your tactic wants: {a.fit.gaps.slice(0, 4).map(g => `${words(g.attribute).toLowerCase()} ${g.value} of ${g.wanted}`).join(', ')}</p>}</div>
    </div>
    {!free && <><div className="flex items-center gap-3"><Segmented label="Kind of offer" value={kind} onChange={setKind} options={[{ value: 'TRANSFER', label: 'Buy' }, { value: 'LOAN', label: 'Loan' }]} />{deal?.asking && <span className="text-sm">{p.club} ask for <b className="num text-lg">{money(deal.asking)}</b></span>}</div>
      {kind === 'TRANSFER' ? <div className="grid gap-3 sm:grid-cols-3"><Money label="Fee" value={o.fee} step={100000} onChange={fee => setO({ ...o, fee })} /><Choice label="Payment" value={o.instalments} onChange={v => setO({ ...o, instalments: Number(v) })} options={[[0, 'All now'], [1, 'Over 2 years'], [2, 'Over 3 years'], [3, 'Over 4 years'], [4, 'Over 5 years']]} /><Choice label="Share of the next sale" value={o.sellOn} onChange={v => setO({ ...o, sellOn: Number(v) })} options={[0, 0.05, 0.1, 0.15, 0.2, 0.3].map(v => [v, v ? pct(v) : 'None'])} />
        <Money label="Extra after matches" value={o.addOn} step={100000} onChange={addOn => setO({ ...o, addOn })} />{o.addOn > 0 && <Choice label="Paid after" value={o.addOnMatches} onChange={v => setO({ ...o, addOnMatches: Number(v) })} options={[10, 20, 30, 50, 100].map(v => [v, `${v} matches`])} />}</div>
        : <div className="grid gap-3 sm:grid-cols-3"><Money label="Loan fee" value={l.fee} step={50000} onChange={fee => setL({ ...l, fee })} /><Choice label="Your part of the wage" value={l.wageShare} onChange={v => setL({ ...l, wageShare: Number(v) })} options={[0, 0.25, 0.5, 0.75, 1].map(v => [v, pct(v)])} /><Choice label="Playing time you promise" value={l.minShare} onChange={v => setL({ ...l, minShare: Number(v) })} options={[0, 0.2, 0.35, 0.5, 0.7].map(v => [v, v ? `${pct(v)} of minutes` : 'None'])} />
          <label className="text-sm">Until<Input type="date" className="mt-1 h-8" min={c.today} value={l.until} onChange={e => setL({ ...l, until: e.target.value })} /></label><Money label="Option to buy" value={l.option ?? 0} step={500000} onChange={v => setL({ ...l, option: v || null, obligation: v ? l.obligation : false })} hint="0 means no option" />
          <div className="flex flex-col justify-center gap-2 text-sm"><label className="flex items-center justify-between gap-2">Must buy at the end<Switch disabled={!l.option} checked={l.obligation} onCheckedChange={obligation => setL({ ...l, obligation })} /></label><label className="flex items-center justify-between gap-2">They may recall<Switch checked={l.recall} onCheckedChange={recall => setL({ ...l, recall })} /></label></div></div>}</>}
    <div className="flex items-center gap-3"><PlayerLink id={p.id} className="text-sm underline underline-offset-4">Full profile</PlayerLink><Button className="ml-auto" disabled={bid.isPending || !!a.obstacle || (!free && kind === 'LOAN' && !l.until)} onClick={() => bid.mutate()}>{free ? 'Start contract talks' : deal ? 'Send new offer' : 'Send offer'}</Button></div>
  </>
}

/** Contract talks: for a new player when a deal is given, otherwise a renewal for one of ours. */
export function Talks({ deal, player, close }: { deal?: Deal; player?: { id: number; name: string }; close: () => void }) {
  const c = useClub(), q = useApi<Renewal>(player ? `/careers/${c.id}/contracts/${player.id}` : null)
  return <Dialog open onOpenChange={o => !o && close()}><DialogContent className="max-h-[92dvh] overflow-y-auto sm:max-w-2xl">
    {deal ? <TalksBody name={deal.player.name} id={deal.player.id} demand={deal.demand} loan={deal.kind === 'LOAN'} path={`/careers/${c.id}/market/deals/${deal.id}/terms`} close={close} />
      : <Load q={q}>{r => r.offersLeft > 0 ? <TalksBody name={player!.name} id={player!.id} demand={r.demand} note={`${r.agent} will listen to ${r.offersLeft} more ${r.offersLeft === 1 ? 'offer' : 'offers'}.`} path={`/careers/${c.id}/contracts/${player!.id}`} close={close} /> : <><DialogHeader><DialogTitle className="text-2xl">{player!.name}</DialogTitle></DialogHeader><p>The last talks broke down. {r.agent} will not talk again for two months.</p></>}</Load>}
  </DialogContent></Dialog>
}

function TalksBody({ name, id, demand, loan, note, path, close }: { name: string; id: number; demand: Contract | null; loan?: boolean; note?: string; path: string; close: () => void }) {
  const [d, setD] = useState<Contract>(demand ?? { wage: 1000, years: 1, role: 'REGULAR', signingFee: 0, appearance: 0, goal: 0, assist: 0, cleanSheet: 0, promotion: 0, loyalty: 0, rise: 0, release: null }), [a, setA] = useState<Answer | null>(null)
  const set = (x: Partial<Contract>) => setD(v => ({ ...v, ...x })), over = a !== null && a.verdict !== 'COUNTER'
  const send = useMutation({ mutationFn: (offer: Contract) => post<Answer>(path, offer), onSuccess: async r => { setA(r); if (r.verdict !== 'COUNTER') await worldChanged() }, onError: e => toast.error(e.message) })
  const role = <Choice label="Role you promise" value={d.role} onChange={v => set({ role: v })} options={Object.entries(ROLES)} />
  return <>
    <DialogHeader><div className="flex items-center gap-4"><Face id={id} name={name} size={58} /><div><DialogTitle className="text-2xl">{loan ? 'Loan talks' : 'Contract talks'}: {name}</DialogTitle><DialogDescription>{loan ? 'The clubs agree. Now the player decides, mostly by playing time.' : note ?? 'The form starts with what the agent asks for.'}</DialogDescription></div></div></DialogHeader>
    {demand && !loan && <p className="border border-line bg-card px-3 py-2 text-sm">The agent asks for <b>{money(demand.wage)}</b> a week for {demand.years} {demand.years === 1 ? 'year' : 'years'} as {ROLES[demand.role].toLowerCase()}{demand.signingFee > 0 && <>, with a signing fee of <b>{money(demand.signingFee)}</b></>}{demand.release && <>, and a release clause of <b>{money(demand.release)}</b></>}.</p>}
    {a && <div role="status" className={cn('border-l-4 bg-card px-3 py-2', a.verdict === 'ACCEPT' ? 'border-good' : a.verdict === 'REJECT' ? 'border-bad' : 'border-warn')}><p className="text-[17px] font-semibold">{{ ACCEPT: 'Agreed', COUNTER: 'They want more', REJECT: 'Talks are over' }[a.verdict]}</p><p className="text-sm">{a.reason}</p>
      {a.counter && <p className="mt-1 flex flex-wrap items-center gap-3 text-sm">Their terms: {money(a.counter.wage)} a week, {a.counter.years} {a.counter.years === 1 ? 'year' : 'years'}, {ROLES[a.counter.role].toLowerCase()}{a.counter.signingFee > 0 && `, ${money(a.counter.signingFee)} signing fee`}<Button size="sm" variant="secondary" disabled={send.isPending} onClick={() => { setD(a.counter!); send.mutate(a.counter!) }}>Accept their terms</Button></p>}</div>}
    {!over && (loan ? role : <><div className="grid gap-3 sm:grid-cols-3"><Money label="Weekly wage" value={d.wage} onChange={wage => set({ wage })} /><Choice label="Length" value={d.years} onChange={v => set({ years: Number(v) })} options={[1, 2, 3, 4, 5, 6].map(v => [v, `${v} ${v === 1 ? 'year' : 'years'}`])} />{role}
      <Money label="Signing fee" value={d.signingFee} step={10000} onChange={signingFee => set({ signingFee })} /><Money label="Release clause" value={d.release ?? 0} step={1000000} hint="0 means none" onChange={v => set({ release: v || null })} /><Choice label="Yearly rise" value={d.rise} onChange={v => set({ rise: Number(v) })} options={[...new Set([0, 0.03, 0.05, 0.1, 0.15, d.rise])].sort((x, y) => x - y).map(v => [v, v ? pct(v) : 'None'])} /></div>
      <details open={d.appearance + d.goal + d.assist + d.cleanSheet + d.loyalty + d.promotion > 0 || undefined}><summary className="cursor-pointer text-sm font-medium">Bonuses</summary><div className="mt-2 grid gap-3 sm:grid-cols-3"><Money label="Per match" value={d.appearance} step={500} onChange={appearance => set({ appearance })} /><Money label="Per goal" value={d.goal} step={500} onChange={goal => set({ goal })} /><Money label="Per assist" value={d.assist} step={500} onChange={assist => set({ assist })} /><Money label="Per clean sheet" value={d.cleanSheet} step={500} onChange={cleanSheet => set({ cleanSheet })} /><Money label="Loyalty, each summer" value={d.loyalty} step={10000} onChange={loyalty => set({ loyalty })} /><Money label="On promotion" value={d.promotion} step={10000} onChange={promotion => set({ promotion })} /></div></details></>)}
    <div className="flex justify-end">{over ? <Button onClick={close}>Close</Button> : <Button disabled={send.isPending || (!loan && d.wage < 100)} onClick={() => send.mutate(d)}>{loan ? 'Ask the player' : 'Make this offer'}</Button>}</div>
  </>
}
