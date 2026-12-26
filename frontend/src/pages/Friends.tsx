import { Copy } from 'lucide-react'
import { Link } from 'react-router'
import { toast } from 'sonner'

import { useClub } from '@/components/fixture'
import { Load, Panel } from '@/components/ui-kit'
import { Button } from '@/components/ui/button'
import { doing, useAway, useFriends } from '@/features/friends'

export function Friends() {
  const c = useClub(), q = useFriends(c), away = useAway(c)
  if (c.places < 2) return <p className="p-4 text-muted-foreground">This is a career for one manager. Start a new one from the first screen to play with friends.</p>
  return <Load q={q}>{t => {
    const host = t.friends.some(f => f.you && f.host), full = t.friends.length === t.places
    const copy = (s: string) => navigator.clipboard?.writeText(s).then(() => toast('Copied'), () => toast.error('Copying is not possible here. Select the text instead.'))
    return (
      <div className="grid items-start gap-3 lg:grid-cols-[1.4fr_1fr]">
        <Panel title="Managers" flush><ul>{t.friends.map(f => (
          <li key={f.clubId} className="flex items-center gap-3 border-b border-line/60 px-3 py-2.5"><span className="min-w-0 flex-1"><Link to={`/career/${c.id}/club/${f.clubId}`} className="num block text-lg font-semibold leading-tight hover:underline">{f.club}</Link><span className="text-sm text-muted-foreground">{f.manager}{f.you && ' (you)'}{f.host && ', host'}</span></span>
            <span className="text-sm">{doing(f)}</span>
            {(f.you || host) && <Button size="sm" variant="secondary" disabled={away.isPending} onClick={() => away.mutate({ clubId: f.clubId, away: !f.away })}>{f.away ? f.you ? 'I am back' : 'Friend is back' : 'Let the assistant manage'}</Button>}</li>))}</ul></Panel>
        <Panel title={full ? 'Everyone is here' : 'Invite your friends'}>
          {full ? <p className="text-sm text-muted-foreground">Time moves on when everybody has pressed Continue. When two of you meet, open the match together: the home side starts it and both can pause.</p> : <div className="flex flex-col gap-3 text-sm">
            <p>Your friends have to be on the same Wi-Fi as this computer.</p>
            {t.addresses.length ? <><p>They open this address and enter the code:</p>{t.addresses.map(a => <p key={a} className="flex items-center gap-2"><span className="num text-lg">{a}</span><Button size="icon" variant="ghost" aria-label={`Copy ${a}`} onClick={() => copy(`${a}/join?code=${t.code}`)}><Copy /></Button></p>)}</> : host ? <p role="note" className="border-l-[3px] border-primary pl-3">Other computers cannot reach the game yet. Close it and start it with <code>friends.ps1</code>.</p> : null}
            <p className="num text-4xl font-bold tracking-[0.2em]">{t.code}</p></div>}
        </Panel>
      </div>)
  }}</Load>
}
