import { Capacitor } from '@capacitor/core'
import { Preferences } from '@capacitor/preferences'

/** True inside the Android or the iOS app, where the screens travel with the app and the game itself runs on a server. */
export const native = Capacitor.isNativePlatform()
const here = ['localhost', '127.0.0.1'].includes(location.hostname)

let address = '', key: string | null = null

/** Where the game runs; empty when the screens came from there. */
export const server = () => address
/** The secret that says which careers belong to this phone. The computer the game runs on needs none. */
export const deviceKey = () => key
/** An address the server gave, such as a picture's, as this device can reach it. */
export const reach = (path: string) => (path.startsWith('/') ? address + path : path)

/** "192.168.1.20" is enough: the usual port and http are filled in for a computer at home. */
export function tidy(typed: string): string | null {
  const s = typed.trim().replace(/\/+$/, '')
  if (!s) return null
  try {
    const u = new URL(/^https?:\/\//i.test(s) ? s : (/^(\d{1,3}\.){3}\d{1,3}(:\d+)?$/.test(s) || /^[\w-]+(\.local)?(:\d+)?$/.test(s) ? 'http://' : 'https://') + s)
    if (u.protocol === 'http:' && !u.port && !/:80$/.test(s)) u.port = '8080'
    return u.origin
  } catch { return null }
}

export async function chooseServer(to: string) { address = to; await Preferences.set({ key: 'server', value: to }) }

/** Asks an address for something only the game knows. */
export async function answers(at: string): Promise<boolean> {
  try { const r = await fetch(at + '/api/meta', { signal: AbortSignal.timeout(8000) }); return r.ok && Array.isArray((await r.json() as { formations?: unknown }).formations) } catch { return false }
}

/** Must finish before the first request. The key is kept where the system does not clear it, because losing it loses the careers. */
export async function prepare() {
  if (!native && here) return
  key = (await Preferences.get({ key: 'device-key' })).value
  if (!key) {
    key = Array.from(crypto.getRandomValues(new Uint8Array(32)), b => b.toString(16).padStart(2, '0')).join('')
    await Preferences.set({ key: 'device-key', value: key })
  }
  if (native) address = (await Preferences.get({ key: 'server' })).value ?? tidy(String(import.meta.env.VITE_SERVER ?? '')) ?? ''
}
