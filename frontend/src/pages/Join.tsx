import { useMutation } from '@tanstack/react-query'
import { ArrowLeft, Loader2 } from 'lucide-react'
import { useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router'
import { toast } from 'sonner'

import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { post, useMeta, worldChanged } from '@/lib/api'

/** A friend enters the code and is given a club. */
export function Join() {
  const [params] = useSearchParams(), nav = useNavigate(), meta = useMeta()
  const [code, setCode] = useState(params.get('code') ?? ''), [manager, setManager] = useState(''), [nationality, setNationality] = useState(''), [style, setStyle] = useState('BALANCED')
  const join = useMutation({
    mutationFn: () => post<{ careerId: number; club: string }>('/friends/join', { code: code.trim(), manager: manager.trim(), nationality: nationality.trim(), style }),
    onSuccess: async r => { await worldChanged(); toast.success(`You are the new manager of ${r.club}`); void nav(`/career/${r.careerId}/friends`) }, onError: e => toast.error(e.message),
  })
  return (
    <div className="mx-auto max-w-md px-6 py-10">
      <Link to="/" className="mb-3 inline-flex items-center gap-1.5 text-sm text-muted-foreground hover:text-foreground"><ArrowLeft className="size-4" />Start</Link>
      <h1 className="mb-1 text-4xl font-bold">Join a friend</h1><p className="mb-5 text-muted-foreground">You get a club at random, in the league your host chose.</p>
      <form className="flex flex-col gap-3 border border-line bg-card p-4" onSubmit={e => { e.preventDefault(); join.mutate() }}>
        <label className="text-sm">Code from your host<Input className="num mt-1 text-xl uppercase tracking-[0.2em]" required maxLength={12} value={code} onChange={e => setCode(e.target.value)} autoComplete="off" /></label>
        <label className="text-sm">Your name<Input className="mt-1" required maxLength={60} value={manager} onChange={e => setManager(e.target.value)} autoComplete="off" /></label>
        <label className="text-sm">Nationality<Input className="mt-1" required maxLength={60} value={nationality} onChange={e => setNationality(e.target.value)} autoComplete="off" /></label>
        <label className="text-sm">Preferred football<select className="mt-1 block h-9 w-full border border-input bg-background px-2" value={style} onChange={e => setStyle(e.target.value)}>{meta.data?.styles.map(s => <option key={s.id} value={s.id}>{s.label}</option>)}</select></label>
        <Button size="lg" type="submit" disabled={join.isPending}>{join.isPending && <Loader2 className="animate-spin" />}Draw my club</Button>
      </form>
    </div>
  )
}
