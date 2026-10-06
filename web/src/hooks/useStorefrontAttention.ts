import { useEffect, useRef } from 'react'
import { apiClient } from '../api/client'
import { useNotification } from '../layout/NotificationContext'
import { usePermissions } from './usePermissions'

// Modül düzeyinde: StrictMode çift bağlamasında ve sayfa geçişlerinde aynı bildirim tekrarlanmasın.
let lastProblem: number | null = null
let inFlight = false

/** bkz. PROGRESS Faz T / T3 - vitrin siparişi hata/stok nedeniyle sorunlu duruma düşünce, ilgili izne sahip kullanıcının bildirim zilinde gerekçesiyle görünür. */
export function useStorefrontAttention() {
  const { hasPermission } = usePermissions()
  const { showNotification } = useNotification()
  const notify = useRef(showNotification)
  notify.current = showNotification
  const allowed = hasPermission('STOREFRONT.ORDERS')

  useEffect(() => {
    if (!allowed) return
    const check = () => {
      if (inFlight) return
      inFlight = true
      apiClient
        .get<{ problem: number; latestProblemNo?: string | null; latestProblemReason?: string | null }>('/api/storefront/orders/attention')
        .then((r) => {
          if (r.data.problem > 0 && (lastProblem === null || r.data.problem > lastProblem)) {
            notify.current({
              type: 'warning',
              title: `Sorunlu vitrin siparişi (${r.data.problem})`,
              message: `${r.data.latestProblemNo ?? ''}: ${r.data.latestProblemReason ?? 'gerekçe yok'}\nSatış > Siparişler > Sorunlu sekmesinden inceleyin.`,
            })
          }
          lastProblem = r.data.problem
        })
        .catch(() => undefined)
        .finally(() => { inFlight = false })
    }
    check()
    const timer = setInterval(check, 120_000)
    return () => clearInterval(timer)
  }, [allowed])
}
