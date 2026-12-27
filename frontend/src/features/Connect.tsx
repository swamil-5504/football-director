import { Loader2 } from 'lucide-react'
import { useState } from 'react'

import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { queryClient } from '@/lib/api'
import { answers, chooseServer, server, tidy } from '@/lib/server'

/** The app's first screen: which computer runs the game. */
export function Connect({ onDone, onCancel }: { onDone: () => void; onCancel?: () => void }) {
  const [typed, setTyped] = useState(server().replace(/^http:\/\//, '')), [busy, setBusy] = useState(false), [error, setError] = useState('')
  const go = async (e: React.FormEvent) => {
    e.preventDefault()
    const at = tidy(typed)
    if (!at) { setError('That is not an address. It looks like 192.168.1.20'); return }
    setBusy(true); setError('')
    if (await answers(at)) { await chooseServer(at); queryClient.clear(); onDone() }
    else setError(`No game found at ${at.replace(/^http:\/\//, '')}. Check that friends.ps1 is running on the computer and that this phone uses the same Wi-Fi.`)
    setBusy(false)
  }
  return (
    <main className="mx-auto flex min-h-dvh max-w-md flex-col justify-center gap-6 px-5 pb-[calc(env(safe-area-inset-bottom)+1.5rem)] pt-[calc(env(safe-area-inset-top)+1.5rem)]">
      <div><h1 className="text-5xl font-bold leading-[0.95]">Football Director</h1><p className="mt-3 text-muted-foreground">Connect this phone to the computer that runs your football world.</p></div>
      <form className="flex flex-col gap-4 border border-line bg-card p-4" onSubmit={e => void go(e)}>
        <label className="text-sm">Address of the game<Input className="mt-1 h-12" required value={typed} onChange={e => setTyped(e.target.value)} placeholder="192.168.1.20" inputMode="url" autoCapitalize="none" autoCorrect="off" spellCheck={false} autoComplete="off" /></label>
        {error && <p role="alert" className="text-sm text-bad">{error}</p>}
        <Button size="lg" type="submit" disabled={busy}>{busy && <Loader2 className="animate-spin" />}{busy ? 'Looking for the game' : 'Connect'}</Button>
        {onCancel && <Button size="lg" type="button" variant="secondary" disabled={busy} onClick={onCancel}>Cancel</Button>}
      </form>
      <p className="text-sm text-muted-foreground">On the computer, start <b className="font-medium text-foreground">friends.ps1</b>. It shows the address to type here. If the phone asks whether the app may find devices on your network, allow it.</p>
    </main>
  )
}
