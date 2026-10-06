import { useEffect, useRef } from 'react'
import { apiClient } from '../api/client'
import { useNotification } from '../layout/NotificationContext'
import { usePermissions } from './usePermissions'

// Modül düzeyinde: StrictMode çift bağlamasında ve sayfa geçişlerinde aynı bildirim tekrarlanmasın.
let lastProblem: number | null = null
let lastWaiting: number | null = null
let lastOverdue: number | null = null
let inFlight = false
let chequeInFlight = false

/** bkz. PROGRESS Faz T / T3 - vitrin siparişi hata/stok nedeniyle sorunlu duruma düşünce, ilgili izne sahip kullanıcının bildirim zilinde gerekçesiyle görünür. */
export function useStorefrontAttention() {
  const { hasPermission } = usePermissions()
  const { showNotification } = useNotification()
  const notify = useRef(showNotification)
  notify.current = showNotification
  const allowed = hasPermission('STOREFRONT.ORDERS')
  const chequeAllowed = hasPermission('FINANCE.CHEQUE_REVIEW')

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

  // bkz. PROGRESS Faz T / T6 - Finans: teyit bekleyen çek/senet ve teslim süresi geçmiş evrak uyarısı.
  useEffect(() => {
    if (!chequeAllowed) return
    const check = () => {
      if (chequeInFlight) return
      chequeInFlight = true
      apiClient
        .get<{ awaitingReview: number; overdue: number; oldestOverdueOrderNo?: string | null }>('/api/finance/store-cheques/attention')
        .then((r) => {
          if (r.data.awaitingReview > 0 && (lastWaiting === null || r.data.awaitingReview > lastWaiting)) {
            notify.current({ type: 'info', title: `Teyit bekleyen çek/senet (${r.data.awaitingReview})`, message: 'Finans > Çek/Senet Teyit ekranında fotoğrafları inceleyip onaylayın.' })
          }
          if (r.data.overdue > 0 && (lastOverdue === null || r.data.overdue > lastOverdue)) {
            notify.current({ type: 'warning', title: `Teslim süresi geçen çek/senet (${r.data.overdue})`, message: `${r.data.oldestOverdueOrderNo ?? ''} ve diğerleri: evrak henüz teslim alınmadı. Finans > Çek/Senet Teyit > Teslim Bekleyenler.` })
          }
          lastWaiting = r.data.awaitingReview
          lastOverdue = r.data.overdue
        })
        .catch(() => undefined)
        .finally(() => { chequeInFlight = false })
    }
    check()
    const timer = setInterval(check, 120_000)
    return () => clearInterval(timer)
  }, [chequeAllowed])
}
