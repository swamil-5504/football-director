import { useEffect } from 'react'

/** Keeps the screen on, for a match nobody touches for minutes. Devices that cannot do this simply go dark as usual. */
export function useAwake(on: boolean) {
  useEffect(() => {
    if (!on || !('wakeLock' in navigator)) return
    let lock: WakeLockSentinel | undefined, over = false
    const ask = () => { if (document.visibilityState === 'visible') navigator.wakeLock.request('screen').then(l => { if (over) void l.release(); else lock = l }, () => {}) }
    ask()
    document.addEventListener('visibilitychange', ask)
    return () => { over = true; document.removeEventListener('visibilitychange', ask); void lock?.release().catch(() => {}) }
  }, [on])
}
