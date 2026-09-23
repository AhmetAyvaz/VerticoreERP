import { createContext, useContext, useEffect, useState } from 'react'
import { Navigate, useLocation } from 'react-router-dom'
import type { ReactNode } from 'react'
import { apiClient } from '../api/client'
import { useAuth } from '../auth/AuthContext'

/**
 * Tek izin ağacının frontend tarafı (madde 242 adım 4 - test.md SIS-02). Backend
 * (`UserPermissionService.effectivePermissionKeys`) izinleri GENİŞLETİLMİŞ döner: modül anahtarı modüldeki her
 * ekranı/butonu, buton anahtarı ekranını görüntülemeyi içerir; yönetici tüm anahtarlara sahiptir. Menü, rota
 * koruması, butonlar ve API aynı kataloğa (`PermissionCatalog.java`) bakar.
 *
 * <p>İzinler ve ekran→izin haritası (`/api/config/route-permissions`) oturum başına bir kez çekilip önbelleklenir;
 * giriş/çıkışta `invalidatePermissionsCache()` ile temizlenir.
 */
let permissionsPromise: Promise<Set<string>> | null = null
let routeMapPromise: Promise<RoutePermission[]> | null = null

export interface RoutePermission {
  route: string
  permissionKey: string
  label: string
  actions: string[]
}

function fetchPermissions(): Promise<Set<string>> {
  if (!permissionsPromise) {
    permissionsPromise = apiClient
      .get<string[]>('/api/users/me/permissions')
      .then((res) => new Set(res.data))
      .catch((err) => {
        permissionsPromise = null
        throw err
      })
  }
  return permissionsPromise
}

function fetchRouteMap(): Promise<RoutePermission[]> {
  if (!routeMapPromise) {
    routeMapPromise = apiClient
      .get<RoutePermission[]>('/api/config/route-permissions')
      .then((res) => res.data)
      .catch((err) => {
        routeMapPromise = null
        throw err
      })
  }
  return routeMapPromise
}

export function invalidatePermissionsCache() {
  permissionsPromise = null
  routeMapPromise = null
}

export function usePermissions(): {
  keys: Set<string>
  hasPermission: (key: string) => boolean
  isAdmin: boolean
  loading: boolean
} {
  const { role } = useAuth()
  const isAdmin = role === 'ADMIN'
  const [keys, setKeys] = useState<Set<string>>(new Set())
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    let cancelled = false
    fetchPermissions()
      .then((k) => {
        if (!cancelled) setKeys(k)
      })
      .catch(() => {})
      .finally(() => {
        if (!cancelled) setLoading(false)
      })
    return () => {
      cancelled = true
    }
  }, [])

  return {
    keys,
    isAdmin,
    hasPermission: (key: string) => isAdmin || keys.has(key),
    loading,
  }
}

/** Rotanın ait olduğu ekran - en uzun eşleşen rota öneki (`/sales/invoices/form` → Giden Faturalar). */
export function matchRoute(routeMap: RoutePermission[], pathname: string): RoutePermission | null {
  let best: RoutePermission | null = null
  for (const r of routeMap) {
    if ((pathname === r.route || pathname.startsWith(`${r.route}/`)) && (!best || r.route.length > best.route.length)) {
      best = r
    }
  }
  return best
}

const PagePermissionContext = createContext<RoutePermission | null>(null)

/**
 * İçinde bulunulan ekranın bir butonuna (`CREATE`, `UPDATE`, `DELETE`, `APPROVE`...) izin var mı. Ekranın katalogda
 * tanımlamadığı bir işlem için (ya da ekran bağlamı yoksa) `true` döner - karar backend'dedir, burada yalnızca
 * yetkisiz kullanıcıya işe yaramayacak butonu göstermemek amaçlanır.
 */
export function usePageAction(action: string): boolean {
  const page = useContext(PagePermissionContext)
  const { hasPermission, loading } = usePermissions()
  if (!page) return true
  const key = `${page.permissionKey}.${action}`
  if (!page.actions.includes(key)) return true
  if (loading) return false
  return hasPermission(key)
}

/**
 * Satır/araç çubuğu düğmesinin `title` metninden gereken izin: ekranın işlemi (`action`) ya da başka bir ekranın
 * tam anahtarı (`key`). Sıra önemli - ilk eşleşen kazanır.
 */
const TITLE_RULES: { re: RegExp; action?: string; key?: (page: RoutePermission) => string }[] = [
  { re: /^(Tahsilat|Ödeme) Ekle/i, key: () => 'FINANCE.TRANSACTIONS.CREATE' },
  { re: /^İade Et/i, key: (p) => (p.permissionKey.startsWith('PURCHASE') ? 'PURCHASE.RETURNS.CREATE' : 'SALES.RETURNS.CREATE') },
  { re: /^Sil\b/i, action: 'DELETE' },
  { re: /^(Düzenle|Duzenle)\b/i, action: 'UPDATE' },
  { re: /^Onayla|^Kabul Edildi Olarak/i, action: 'APPROVE' },
  { re: /^Reddet/i, action: 'REJECT' },
  { re: /^İptal/i, action: 'CANCEL' },
  { re: /GİB|^Tekrar Gönder|^Sorgula/i, action: 'SEND_GIB' },
  { re: /^Kaydet$|^Onaya Gönder/i, action: 'SUBMIT' },
  { re: /^Kopyala/i, action: 'CREATE' },
  { re: /Faturaya Dönüştür|Faturalaştır|Fatura Oluştur/i, action: 'CONVERT_INVOICE' },
  { re: /İrsaliye(ye)? (Dönüştür|Oluştur)/i, action: 'CONVERT_DESPATCH' },
  { re: /Siparişe Dönüştür/i, action: 'CONVERT_ORDER' },
  { re: /^Kabul Et/i, action: 'ACCEPT' },
  { re: /Muhasebeleştir|Kesinleştir|Yevmiyeye Aktar/i, action: 'POST' },
  { re: /Ters Kayıt/i, action: 'REVERSE' },
]

/**
 * DataTable satır düğmelerini ekranın buton izinlerine göre süzmek için: `can(title)` false ise düğme çizilmez.
 * Ekran bu işlemi katalogda tanımlamıyorsa ya da başlık tanınmıyorsa `true` (karar API'de).
 */
export function useTitleActionFilter(): (title: string) => boolean {
  const page = useContext(PagePermissionContext)
  const { hasPermission, loading } = usePermissions()
  return (title: string) => {
    if (!page) return true
    const rule = TITLE_RULES.find((r) => r.re.test(title.trim()))
    if (!rule) return true
    if (rule.key) {
      if (loading) return false
      return hasPermission(rule.key(page))
    }
    let key = `${page.permissionKey}.${rule.action}`
    if (!page.actions.includes(key)) {
      // Reddet/Kaydet gibi işlemleri ayrı buton olarak tanımlamayan ekranlarda onay/düzenleme iznine düşer.
      const fallback = rule.action === 'REJECT' ? 'APPROVE' : rule.action === 'SUBMIT' ? 'UPDATE' : null
      if (!fallback || !page.actions.includes(`${page.permissionKey}.${fallback}`)) return true
      key = `${page.permissionKey}.${fallback}`
    }
    if (loading) return false
    return hasPermission(key)
  }
}

/** Ekran bağlamını (varsa) döner - DataTable gibi paylaşılan bileşenler için. */
export function useCurrentPagePermission(): RoutePermission | null {
  return useContext(PagePermissionContext)
}

/**
 * İçerik alanının ekran-seviyesi yetki koruması (menü ve API ile AYNI izin): adres çubuğundan yetkisiz ekrana
 * gidilirse `/403-forbidden`. Eşleşen ekranın bilgisi alt bileşenlere (`usePageAction`) bağlam olarak iletilir.
 */
export function PageGuard({ children }: { children: ReactNode }) {
  const { pathname } = useLocation()
  const { hasPermission, loading } = usePermissions()
  const [routeMap, setRouteMap] = useState<RoutePermission[] | null>(null)

  useEffect(() => {
    let cancelled = false
    fetchRouteMap()
      .then((m) => {
        if (!cancelled) setRouteMap(m)
      })
      .catch(() => {
        if (!cancelled) setRouteMap([])
      })
    return () => {
      cancelled = true
    }
  }, [])

  if (loading || routeMap === null) return null
  const page = matchRoute(routeMap, pathname)
  if (page && !hasPermission(page.permissionKey)) {
    return <Navigate to="/403-forbidden" replace />
  }
  return <PagePermissionContext.Provider value={page}>{children}</PagePermissionContext.Provider>
}

/**
 * Tek bir izin anahtarı isteyen rota koruması (ekran haritası dışındaki özel durumlar için).
 */
export function RequirePermission({ permission, children }: { permission: string; children: ReactNode }) {
  const { hasPermission, loading } = usePermissions()
  if (loading) return null
  if (!hasPermission(permission)) return <Navigate to="/403-forbidden" replace />
  return <>{children}</>
}
