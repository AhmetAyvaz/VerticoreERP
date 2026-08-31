import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import { API_FORBIDDEN_EVENT } from '../api/client'

/**
 * bkz. "GLOBAL NOTIFICATION & TOAST POPUP SYSTEM ARCHITECTURE" master promptu bölüm 4 - tüm
 * uygulamanın tek satırla (`showNotification({...})`) tetiklediği global bildirim mimarisi.
 *
 * <p>İKİ AYRI liste bilinçli olarak tutulur: {@code toasts} (ekranda o an GÖRÜNEN, en fazla 4
 * kart - bkz. bölüm 2 "FIFO Mantığı") ve {@code notifications} (KALICI, Header Bildirim
 * Merkezi'nin okuduğu TAM geçmiş - bir Toast ekrandan kalksa/kapatılsa bile burada durur, bkz.
 * bölüm 3 "Kalıcı Bildirim Senaryosu"). Bir bildirim tetiklendiğinde HER İKİ listeye de AYNI ANDA
 * (aynı id ile) yazılır; Toast'ın kalkması yalnızca {@code toasts}'tan çıkarır, {@code
 * notifications}'a dokunmaz.
 */
export type NotificationType = 'success' | 'error' | 'warning' | 'info'

export interface AppNotification {
  id: string
  type: NotificationType
  title: string
  message: string
  createdAt: number
  isRead: boolean
}

export interface ShowNotificationInput {
  type: NotificationType
  title: string
  message: string
  /** ms cinsinden Toast'ın ekranda kalma süresi - varsayılan 10000ms (bkz. GÖREV bölüm 4). */
  duration?: number
}

export interface ToastItem extends AppNotification {
  duration: number
}

const MAX_VISIBLE_TOASTS = 4
const DEFAULT_DURATION = 10000

interface NotificationContextValue {
  toasts: ToastItem[]
  notifications: AppNotification[]
  unreadCount: number
  showNotification: (input: ShowNotificationInput) => void
  dismissToast: (id: string) => void
  markAsRead: (id: string) => void
  markAllAsRead: () => void
  clearAll: () => void
}

const NotificationContext = createContext<NotificationContextValue | undefined>(undefined)

let nextId = 0
function generateId() {
  nextId += 1
  return `notif-${Date.now()}-${nextId}`
}

export function NotificationProvider({ children }: { children: ReactNode }) {
  const [toasts, setToasts] = useState<ToastItem[]>([])
  const [notifications, setNotifications] = useState<AppNotification[]>([])
  // bkz. GÖREV bölüm 2 "Bellek Sızıntısı Koruması" - bileşen unmount olsa/manuel kapatılsa
  // bile referans temizlensin diye açık bir Map kullanılır (yalnızca id -> boolean; asıl
  // zamanlayıcı ve pause/resume mantığı ToastCard'ın KENDİ useEffect'inde yaşar - burada
  // sadece "hâlâ var mı" defteri tutulur, ayrı bir global setTimeout YOKTUR).
  const liveToastIds = useRef<Set<string>>(new Set())

  const dismissToast = useCallback((id: string) => {
    liveToastIds.current.delete(id)
    setToasts((prev) => prev.filter((t) => t.id !== id))
  }, [])

  const showNotification = useCallback((input: ShowNotificationInput) => {
    const id = generateId()
    const duration = input.duration ?? DEFAULT_DURATION
    const base: AppNotification = {
      id,
      type: input.type,
      title: input.title,
      message: input.message,
      createdAt: Date.now(),
      isRead: false,
    }
    // Kalıcı liste - Header Bildirim Merkezi'nde SONSUZA dek (Temizle'ye kadar) durur.
    setNotifications((prev) => [base, ...prev])
    // Görünen Toast listesi - FIFO limiti (Kural: en fazla 4, 5. gelince en eskisi düşer).
    liveToastIds.current.add(id)
    setToasts((prev) => {
      const next = [...prev, { ...base, duration }]
      return next.length > MAX_VISIBLE_TOASTS ? next.slice(next.length - MAX_VISIBLE_TOASTS) : next
    })
  }, [])

  const markAsRead = useCallback((id: string) => {
    setNotifications((prev) => prev.map((n) => (n.id === id ? { ...n, isRead: true } : n)))
  }, [])

  const markAllAsRead = useCallback(() => {
    setNotifications((prev) => prev.map((n) => ({ ...n, isRead: true })))
  }, [])

  const clearAll = useCallback(() => {
    setNotifications([])
  }, [])

  // bkz. PROGRESS madde 115 QA bulgusu (FINDING-8) - apiClient'ın 403'te yayınladığı global
  // olayı yakalayıp kullanıcıya görünür bir uyarı gösterir (aksi halde yetki hatası sessizce
  // yutuluyordu). Kısa sürede gelen çoklu 403 (bir sayfanın paralel istekleri) tek toast'a
  // indirgenir.
  const lastForbiddenAt = useRef(0)
  useEffect(() => {
    const handler = (e: Event) => {
      const now = Date.now()
      if (now - lastForbiddenAt.current < 3000) return
      lastForbiddenAt.current = now
      const detail = (e as CustomEvent<string>).detail
      showNotification({
        type: 'warning',
        title: 'Yetkiniz Yok',
        message: typeof detail === 'string' && detail ? detail : 'Bu işlem için yetkiniz yok.',
      })
    }
    window.addEventListener(API_FORBIDDEN_EVENT, handler)
    return () => window.removeEventListener(API_FORBIDDEN_EVENT, handler)
  }, [showNotification])

  const unreadCount = useMemo(() => notifications.filter((n) => !n.isRead).length, [notifications])

  const value = useMemo<NotificationContextValue>(
    () => ({ toasts, notifications, unreadCount, showNotification, dismissToast, markAsRead, markAllAsRead, clearAll }),
    [toasts, notifications, unreadCount, showNotification, dismissToast, markAsRead, markAllAsRead, clearAll],
  )

  return <NotificationContext.Provider value={value}>{children}</NotificationContext.Provider>
}

export function useNotification() {
  const ctx = useContext(NotificationContext)
  if (!ctx) throw new Error('useNotification, NotificationProvider disinda cagrildi')
  return ctx
}
