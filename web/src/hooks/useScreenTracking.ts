import { useEffect, useRef } from 'react'
import { useLocation } from 'react-router-dom'
import { apiClient } from '../api/client'

const TICK_MS = 5_000
const ACTIVE_WINDOW_MS = 60_000

/**
 * Hangi ekranda ne kadar kalındığını ölçer: yalnızca sekme öndeyse ve son bir dakikada fare/klavye/kaydırma
 * etkileşimi olduysa süre sayılır (boşta ve arka plan süresi sayılmaz). Rota değişince ya da sekme kapanırken
 * o ekranın süresi tek seferde sunucuya bildirilir.
 */
export function useScreenTracking(enabled: boolean) {
  const { pathname } = useLocation()
  const routeRef = useRef(pathname)
  const secondsRef = useRef(0)
  const lastInteraction = useRef(Date.now())

  const flush = (route: string) => {
    const seconds = Math.round(secondsRef.current)
    secondsRef.current = 0
    if (seconds >= 2) {
      void apiClient.post('/api/activity/screen-visit', { route, seconds }).catch(() => undefined)
    }
  }

  useEffect(() => {
    if (!enabled) return
    const mark = () => {
      lastInteraction.current = Date.now()
    }
    const events: (keyof WindowEventMap)[] = ['mousemove', 'mousedown', 'keydown', 'scroll', 'touchstart']
    events.forEach((e) => window.addEventListener(e, mark, { passive: true }))
    const timer = window.setInterval(() => {
      if (document.visibilityState === 'visible' && Date.now() - lastInteraction.current < ACTIVE_WINDOW_MS) {
        secondsRef.current += TICK_MS / 1000
      }
    }, TICK_MS)
    const onHide = () => flush(routeRef.current)
    window.addEventListener('pagehide', onHide)
    return () => {
      window.clearInterval(timer)
      events.forEach((e) => window.removeEventListener(e, mark))
      window.removeEventListener('pagehide', onHide)
    }
  }, [enabled])

  useEffect(() => {
    if (!enabled) return
    if (routeRef.current !== pathname) {
      flush(routeRef.current)
      routeRef.current = pathname
    }
  }, [pathname, enabled])
}
