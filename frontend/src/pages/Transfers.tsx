import { useMutation } from '@tanstack/react-query'
import { useEffect, useMemo, useState, type ReactNode } from 'react'
import { useSearchParams } from 'react-router'
import { toast } from 'sonner'

import { DataTable, type Col } from '@/components/data-table'
import { useClub } from '@/components/fixture'
import { Face, levelColor, PlayerLink, Pos } from '@/components/football'
import { Empty, Load, Panel, Segmented } from '@/components/ui-kit'
import { Button } from '@/components/ui/button'
import { useFriends } from '@/features/friends'
import { FindPlayers } from '@/features/market/FindPlayers'
import { FriendsMarket } from '@/features/market/FriendsMarket'
import { Money, Talks, Target } from '@/features/market/forms'
import { TransferList } from '@/features/market/TransferList'
import { call, post, queryClient, useApi, worldChanged } from '@/lib/api'
import { date, money, pct, shortDate } from '@/lib/format'
import { cn } from '@/lib/utils'
import { SectionPlace } from '@/lib/sections'
import type { Deal, Market, MarketPerson, Registration, Squad } from '@/types/api'

const TABS = ['Deals', 'Friends', 'Transfer list', 'Find players', 'Registration', 'Rumours']
const STAGE: Record<string, string> = { OFFER: 'Offer made', COUNTERED: 'Club wants more', NEGOTIATION: 'Contract talks', AGREEMENT: 'Agreed, being completed', COMPLETED: 'Completed', COLLAPSED: 'Collapsed' }
const closed = (d: Deal) => d.stage === 'COMPLETED' || d.stage === 'COLLAPSED'

export default function Transfers() {
  const c = useClub(), [params, setParams] = useSearchParams(), shared = c.places > 1, tabs = TABS.filter(t => shared || t !== 'Friends'), tab = tabs.find(t => t === params.get('tab')) ?? 'Deals'
  // Friends make and answer offers on their own computers.
  useEffect(() => { if (!shared) return; const id = setInterval(() => void queryClient.invalidateQueries({ queryKey: [`/careers/${c.id}/market`], exact: true }), 5000); return () => clearInterval(id) }, [shared, c.id])
  const setTab = (t: string) => setParams(p => { p.set('tab', t); return p }, { replace: true })
  return <Load q={useApi<Market>(`/careers/${c.id}/market`)}>{m => <div className="flex flex-col gap-3">
    <div className="flex flex-wrap items-end gap-x-8 gap-y-2 land:flex-nowrap land:items-center land:gap-x-4"><h1 className="mr-2 text-3xl font-bold">Transfers</h1><Segmented label="View" value={tab} onChange={setTab} options={tabs.map(v => ({ value: v, label: v }))} />
      <dl className="ml-auto flex flex-wrap gap-x-7 land:shrink-0 land:gap-x-4 land:whitespace-nowrap land:[&_dd]:text-base! [&_dd]:text-xl [&_dd]:font-bold [&_dt]:text-xs [&_dt]:text-muted-foreground"><div><dt>Transfer window</dt><dd className={cn('num', m.windowOpen ? 'text-good' : 'text-muted-foreground')}>{m.windowOpen ? `Open, ${m.windowDays} ${m.windowDays === 1 ? 'day' : 'days'} left` : 'Closed'}</dd></div><div><dt>Transfer budget</dt><dd className="num">{money(m.transferBudget)}</dd></div>
        <div><dt>Weekly wages</dt><dd className={cn('num', m.wages > m.wageBudget && 'text-bad')}>{money(m.wages)} of {money(m.wageBudget)}</dd></div></dl></div>
    <SectionPlace />
    {tab === 'Deals' && <Deals m={m} seeAll={() => setTab('Transfer list')} />}{tab === 'Friends' && <FriendsMarket m={m} />}{tab === 'Transfer list' && <TransferList m={m} />}{tab === 'Find players' && <FindPlayers m={m} />}{tab === 'Registration' && <Register />}
    {tab === 'Rumours' && <Panel flush>{m.rumours.length ? <ul>{m.rumours.map((r, i) => <li key={i} className="flex gap-3 border-b border-line/60 px-3 py-2.5 last:border-0"><Face id={r.playerId} name={r.title} size={38} /><div className="min-w-0 flex-1"><PlayerLink id={r.playerId} className="font-semibold">{r.title}</PlayerLink><p className="text-sm text-muted-foreground">{r.body}</p></div><span className="shrink-0 text-right text-xs text-muted-foreground">{shortDate(r.day)}<span className="num block text-base text-foreground">{pct(r.certainty)} likely</span></span></li>)}</ul> : <Empty>No rumours yet. The papers start writing when clubs start talking.</Empty>}</Panel>}
  </div>}</Load>
}

function Deals({ m, seeAll }: { m: Market; seeAll: () => void }) {
  const c = useClub(), friends = useFriends(c).data?.friends, [open, setOpen] = useState<Deal | null>(null), [talk, setTalk] = useState<Deal | null>(null), [ask, setAsk] = useState<{ id: number; fee: number } | null>(null)
  const act = useMutation({ mutationFn: (f: () => Promise<unknown>) => f(), onSuccess: async () => { setAsk(null); await worldChanged() }, onError: e => toast.error(e.message) })
  const base = `/careers/${c.id}/market`, reply = (d: Deal, r: string, asking?: number) => act.mutate(() => post(`${base}/deals/${d.id}/reply`, { reply: r, asking }))
  const terms = (d: Deal) => d.loan ? `Loan until ${date(d.loan.until)}, ${pct(d.loan.wageShare)} of the wage${d.loan.fee ? `, ${money(d.loan.fee)} fee` : ''}${d.loan.option ? `, ${d.loan.obligation ? 'must buy' : 'may buy'} for ${money(d.loan.option)}` : ''}` : d.offer ? `${money(d.offer.fee)}${d.offer.instalments ? ` over ${d.offer.instalments + 1} years` : ''}${d.offer.addOn ? `, ${money(d.offer.addOn)} more after ${d.offer.addOnMatches} matches` : ''}${d.offer.sellOn ? `, ${pct(d.offer.sellOn)} of the next sale` : ''}` : d.kind === 'RENEWAL' ? 'New contract' : 'Free transfer'
  const row = (d: Deal, actions: ReactNode) => <li key={d.id} className="flex flex-wrap items-center gap-3 border-b border-line/60 px-3 py-2.5 last:border-0"><Face id={d.player.id} name={d.player.name} size={42} />
    <div className="min-w-52 flex-1"><p><PlayerLink id={d.player.id} className="font-semibold">{d.player.name}</PlayerLink>{d.other && d.kind !== 'RENEWAL' && <span className="text-sm text-muted-foreground"> {d.buying ? 'from' : 'to'} {d.other}{friends?.filter(f => !f.you && f.club === d.other).map(f => <span key={f.clubId} className="text-primary"> ({f.manager})</span>)}</span>}</p><p className="text-sm">{terms(d)}</p>{d.reason && <p className="text-xs text-muted-foreground">{d.reason}</p>}</div>
    <div className="text-sm"><p className={cn('font-medium', d.stage === 'COMPLETED' ? 'text-good' : d.stage === 'COLLAPSED' ? 'text-muted-foreground' : 'text-warn')}>{!d.buying && d.stage === 'OFFER' ? 'Waiting for your answer' : STAGE[d.stage]}</p>{!closed(d) && d.answerBy && <p className="text-xs text-muted-foreground">{!d.buying && d.stage === 'OFFER' ? 'Answer by' : 'Next step'} {shortDate(d.answerBy)}</p>}{d.stage === 'COUNTERED' && d.asking && <p className="num text-base">{money(d.asking)} asked</p>}</div>
    <div className="flex flex-wrap gap-1.5">{actions}</div></li>
  const live = m.deals.filter(d => !closed(d)), ins = live.filter(d => d.buying), outs = live.filter(d => !d.buying), done = m.deals.filter(closed)
  return <>
    <div className="grid items-start gap-3 xl:grid-cols-2">
      <Panel flush title="Players you want">{ins.length ? <ul>{ins.map(d => row(d, <>{d.stage === 'COUNTERED' && <Button size="sm" onClick={() => setOpen(d)}>Improve offer</Button>}{d.stage === 'NEGOTIATION' && d.kind !== 'RENEWAL' && <Button size="sm" onClick={() => setTalk(d)}>Talk to player</Button>}{d.kind !== 'RENEWAL' && <Button size="sm" variant="ghost" disabled={act.isPending} onClick={() => act.mutate(() => call('DELETE', `${base}/deals/${d.id}`))}>Withdraw</Button>}</>))}</ul> : <Empty>No open deals. Look under “Find players” for a target.</Empty>}</Panel>
      <Panel flush first={outs.length > 0 && !ins.length} title="Offers for your players">{outs.length ? <ul>{outs.map(d => row(d, d.stage === 'OFFER' && (ask?.id === d.id ? <span className="flex items-end gap-2"><Money label="Your price" value={ask.fee} step={100000} onChange={fee => setAsk({ id: d.id, fee })} /><Button size="sm" disabled={act.isPending} onClick={() => reply(d, 'COUNTER', ask.fee)}>Send</Button><Button size="sm" variant="ghost" onClick={() => setAsk(null)}>Cancel</Button></span> : <><Button size="sm" disabled={act.isPending} onClick={() => reply(d, 'ACCEPT')}>Accept</Button>{d.offer && <Button size="sm" variant="secondary" onClick={() => setAsk({ id: d.id, fee: Math.round(d.offer!.fee * 1.3) })}>Ask for more</Button>}<Button size="sm" variant="ghost" disabled={act.isPending} onClick={() => reply(d, 'REJECT')}>Reject</Button></>)))}</ul> : <Empty>No club has made an offer.</Empty>}</Panel>
    </div>
    {m.loans.length > 0 && <Panel flush title="Loans"><ul>{m.loans.map(l => { const ours = l.parent === c.club; return <li key={l.playerId} className="flex flex-wrap items-center gap-3 border-b border-line/60 px-3 py-2 text-sm last:border-0"><Face id={l.playerId} name={l.name} size={30} /><PlayerLink id={l.playerId} className="font-semibold">{l.name}</PlayerLink><span className="text-muted-foreground">{ours ? `at ${l.club}` : `from ${l.parent}`} until {date(l.until)}</span>{ours && l.terms.recall && m.windowOpen && <Button size="sm" variant="secondary" className="ml-auto" disabled={act.isPending} onClick={() => act.mutate(() => post(`${base}/loans/${l.playerId}/recall`))}>Recall</Button>}</li> })}</ul></Panel>}
    {done.length > 0 && <Panel flush title="Finished in the last 60 days"><ul>{done.map(d => row(d, null))}</ul></Panel>}
    <div className="grid items-start gap-3 xl:grid-cols-2"><Expiring /><Listed seeAll={seeAll} /></div>
    {open && <Target player={open.player.id} deal={open} close={() => setOpen(null)} />}{talk && <Talks deal={talk} close={() => setTalk(null)} />}
  </>
}

/** Own contracts with less than two years left, the shortest first. */
function Expiring() {
  const c = useClub(), q = useApi<Squad>(`/careers/${c.id}/squad`), [who, setWho] = useState<{ id: number; name: string } | null>(null), limit = `${Number(c.today.slice(0, 4)) + 2}${c.today.slice(4)}`
  return <Panel flush title="Your contracts running out"><Load q={q}>{s => { const l = s.players.filter(p => !p.parentId && p.contractUntil < limit).sort((a, b) => a.contractUntil.localeCompare(b.contractUntil) || b.ability - a.ability); return l.length ? <ul className="max-h-[420px] overflow-y-auto">{l.map(p => <li key={p.id} className="flex items-center gap-3 border-b border-line/60 px-3 py-1.5 text-sm last:border-0"><Face id={p.id} name={p.name} size={30} /><PlayerLink id={p.id} className="min-w-0 flex-1 truncate font-semibold">{p.name}</PlayerLink><span className="num text-[17px] font-semibold" style={{ color: levelColor(p.ability) }}>{Math.round(p.ability)}</span><span className="w-24 text-right text-muted-foreground">{date(p.contractUntil)}</span><Button size="sm" variant="secondary" onClick={() => setWho(p)}>New contract</Button></li>)}</ul> : <Empty>Every contract runs for at least two more years.</Empty> }}</Load>
    {who && <Talks player={who} close={() => setWho(null)} />}</Panel>
}

function Listed({ seeAll }: { seeAll: () => void }) {
  const c = useClub(), [who, setWho] = useState<number | null>(null)
  return <Panel flush title="Listed by other clubs" action={<Button size="sm" variant="ghost" onClick={seeAll}>See all</Button>}><Load q={useApi<MarketPerson[]>(`/careers/${c.id}/market/players?listed=true`)}>{l => l.length ? <ul className="max-h-[420px] overflow-y-auto">{[...l].sort((a, b) => b.ability - a.ability).slice(0, 30).map(p => <li key={p.id} className="flex items-center gap-3 border-b border-line/60 px-3 py-1.5 text-sm last:border-0"><Face id={p.id} name={p.name} size={30} /><span className="min-w-0 flex-1 truncate"><PlayerLink id={p.id} className="font-semibold">{p.name}</PlayerLink><span className="text-muted-foreground"> {p.club}</span></span><Pos value={p.positions.split(',')[0]} /><span className="num text-[17px] font-semibold" style={{ color: levelColor(p.ability) }}>{Math.round(p.ability)}</span><span className="w-20 text-right">{p.listed === 'LOAN' ? 'For loan' : money(p.value)}</span><Button size="sm" variant="secondary" onClick={() => setWho(p.id)}>Approach</Button></li>)}</ul> : <Empty>No club has listed a player yet.</Empty>}</Load>
    {who && <Target player={who} close={() => setWho(null)} />}</Panel>
}

function Register() {
  const c = useClub(), path = `/careers/${c.id}/registration`
  return <Load q={useApi<Registration>(path)}>{r => <RegisterForm key={JSON.stringify(r.players.map(p => p.registered)) + r.own} r={r} path={path} />}</Load>
}

function RegisterForm({ r, path }: { r: Registration; path: string }) {
  const [on, setOn] = useState(() => new Set(r.players.filter(p => p.registered).map(p => p.id))), open = r.windowDays >= 0, dirty = r.players.some(p => p.registered !== on.has(p.id)), needs = r.players.filter(p => on.has(p.id) && p.needsPlace)
  const save = useMutation({ mutationFn: (players: number[] | null) => call<Registration>('PUT', path, { players }), onSuccess: v => { queryClient.setQueryData([path], v); toast.success('Registration submitted') }, onError: e => toast.error(e.message) })
  const table = useMemo<Col<Registration['players'][number]>[]>(() => [
    { id: 'on', head: 'In', title: 'Registered', value: p => Number(on.has(p.id)), cell: p => <input type="checkbox" aria-label={`Register ${p.name}`} className="size-4 accent-[var(--primary)]" disabled={!open} checked={on.has(p.id)} onChange={() => setOn(s => { const n = new Set(s); if (!n.delete(p.id)) n.add(p.id); return n })} /> },
    { id: 'name', head: 'Player', value: p => p.name, ascending: true, cell: p => <span className="flex items-center gap-2.5"><Face id={p.id} name={p.name} size={26} /><PlayerLink id={p.id} className="font-semibold">{p.name}</PlayerLink></span> },
    { id: 'age', head: 'Age', value: p => p.age, align: 'right' }, { id: 'home', head: 'Homegrown', value: p => Number(p.homegrown), cell: p => (p.homegrown ? 'Yes' : 'No') }, { id: 'place', head: 'Needs a place', value: p => Number(p.needsPlace), cell: p => (p.needsPlace ? 'Yes' : <span className="text-muted-foreground">No, young enough</span>) },
  ], [on, open])
  return <div className="grid items-start gap-3 xl:grid-cols-[minmax(0,1fr)_340px]"><Panel flush><DataTable rows={r.players} cols={table} rowKey={p => p.id} sort={{ id: 'on', desc: true }} caption="Registration list" /></Panel>
    <Panel title="League list"><div className="flex flex-col gap-3 text-sm">
      {r.rules.squad > 0 ? <dl className="grid grid-cols-[1fr_auto] gap-y-1.5 [&_dd]:text-right"><dt>Places used</dt><dd className={cn('num text-lg font-bold', needs.length > r.rules.squad && 'text-bad')}>{needs.length} of {r.rules.squad}</dd>{r.rules.otherMax > 0 && <><dt>Not homegrown</dt><dd className={cn('num text-lg font-bold', needs.filter(p => !p.homegrown).length > r.rules.otherMax && 'text-bad')}>{needs.filter(p => !p.homegrown).length} of {r.rules.otherMax}</dd></>}</dl> : <p>This league does not limit the size of the list.</p>}
      {r.rules.homegrown > 0 && <p>At least {r.rules.homegrown} homegrown players.</p>}{r.rules.nationals > 0 && <p>At least {r.rules.nationals} players from this country.</p>}{r.rules.exemptAge > 0 && <p>Players aged {r.rules.exemptAge} or younger when the season starts need no place.</p>}
      {r.problems.map(p => <p key={p} className="text-bad">{p}</p>)}
      <p className="text-muted-foreground">{open ? `The list closes in ${r.windowDays} ${r.windowDays === 1 ? 'day' : 'days'}. ` : 'The list is closed until the next window. '}{r.own ? 'You chose this list yourself.' : 'Your staff keep this list up to date.'} Players who are left out cannot play.</p>
      <div className="flex flex-wrap gap-2"><Button disabled={!open || !dirty || save.isPending} onClick={() => save.mutate([...on])}>Submit list</Button>{r.own && <Button variant="secondary" disabled={!open || save.isPending} onClick={() => save.mutate(null)}>Leave it to the staff</Button>}</div></div></Panel></div>
}
