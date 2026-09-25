import { useEffect } from 'react'
import { apiClient } from '../api/client'

const HEARTBEAT_MS = 45_000
const ACTIVE_WINDOW_MS = 60_000

/**
 * Platform panosundaki aktif/pasif/kullanmıyor ayrımını besler: yaklaşık 45 sn'de bir sunucuya "buradayım" der;
 * `active` yalnızca sekme öndeyse ve son bir dakikada fare/klavye/kaydırma etkileşimi olduysa true gelir.
 */
export function usePresence(enabled: boolean) {
  useEffect(() => {
    if (!enabled) return
    let lastInteraction = Date.now()
    const mark = () => {
      lastInteraction = Date.now()
    }
    const events: (keyof WindowEventMap)[] = ['mousemove', 'mousedown', 'keydown', 'scroll', 'touchstart']
    events.forEach((e) => window.addEventListener(e, mark, { passive: true }))
    const beat = () => {
      const active = document.visibilityState === 'visible' && Date.now() - lastInteraction < ACTIVE_WINDOW_MS
      void apiClient.post('/api/auth/heartbeat', { active }).catch(() => undefined)
    }
    beat()
    const timer = window.setInterval(beat, HEARTBEAT_MS)
    return () => {
      window.clearInterval(timer)
      events.forEach((e) => window.removeEventListener(e, mark))
    }
  }, [enabled])
}
