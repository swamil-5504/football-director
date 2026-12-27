import { QueryClient, useQuery } from '@tanstack/react-query'

import { deviceKey, native, reach, server } from '@/lib/server'
import type { Career, MediaIndex, Meta } from '@/types/api'

export const queryClient = new QueryClient({ defaultOptions: { queries: { staleTime: 60_000, retry: 1, refetchOnWindowFocus: false } } })

/** An error whose message comes from the backend and is written for the player. */
export class ApiError extends Error {
  status: number
  constructor(status: number, message: string) { super(message); this.status = status }
}

export async function call<T>(method: string, path: string, body?: unknown, headers: Record<string, string> = {}): Promise<T> {
  let r: Response
  const key = deviceKey()
  try {
    r = await fetch(server() + '/api' + path, { method, headers: { ...(key ? { 'X-Device-Key': key } : {}), ...(body === undefined ? {} : { 'Content-Type': 'application/json' }), ...headers }, body: body === undefined ? undefined : JSON.stringify(body) })
  } catch { throw new ApiError(0, native ? 'The game is not answering. Check that it is running on the computer and that this phone uses the same Wi-Fi.' : 'The game server is not responding. Check that it is running.') }
  const text = await r.text()
  if (!r.ok) {
    let detail = r.status >= 502 ? 'The game server is not running. Start it with start.ps1.' : 'Something went wrong on the server.'
    try { detail = (JSON.parse(text) as { detail?: string }).detail ?? detail } catch { /* not JSON */ }
    throw new ApiError(r.status, detail)
  }
  return (text ? JSON.parse(text) : undefined) as T
}
export const get = <T,>(path: string) => call<T>('GET', path)
export const post = <T,>(path: string, body?: unknown) => call<T>('POST', path, body)
/** Decisions that change official records need an explicit confirmation header. */
export const decide = (path: string, body?: unknown) => call<void>('POST', path, body, { 'X-Official-Decision': 'confirmed' })

export const useApi = <T,>(path: string | null) => useQuery({ queryKey: [path], queryFn: () => get<T>(path!), enabled: path !== null })
export const useMeta = () => useQuery({ queryKey: ['/meta'], queryFn: () => get<Meta>('/meta'), staleTime: Infinity })
export const useMedia = () => useQuery({ queryKey: ['/media'], queryFn: async () => { const m = await get<MediaIndex>('/media'), at = (x: Record<string, string>) => Object.fromEntries(Object.entries(x).map(([k, v]) => [k, reach(v)])); return server() ? { ...m, players: at(m.players), badges: at(m.badges), stadiums: at(m.stadiums) } : m }, staleTime: Infinity })
export const useCareer = (id: string) => useApi<Career>(`/careers/${id}`)
/** Time moved on or a decision was made: everything about the world may have changed, reference data has not. */
export const worldChanged = () => queryClient.invalidateQueries({ predicate: q => !['/meta', '/media', '/clubs'].includes(String(q.queryKey[0])) })
