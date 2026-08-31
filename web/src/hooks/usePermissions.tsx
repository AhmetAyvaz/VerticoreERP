import { useEffect, useState } from 'react'
import { Navigate } from 'react-router-dom'
import type { ReactNode } from 'react'
import { apiClient } from '../api/client'
import { useAuth } from '../auth/AuthContext'

/**
 * bkz. PROGRESS madde 115 (Full RBAC) - "Dinamik ve Tam Kapsamlı İstemci Yetkilendirme".
 * `/api/users/me/permissions` (bkz. UserPermissionService) TEK seferlik istekle çekilip
 * modül-seviyesinde ÖNBELLEKLENİR - her `usePermissions()` çağıran bileşen AYNI isteği paylaşır.
 *
 * <p><b>ADMIN fail-open:</b> `hasPermission(key)` ADMIN için (AuthContext'ten `role`) DAİMA
 * true döner - backend `UserPermissionService.effectivePermissionKeys`'in "ADMIN tüm anahtarlara
 * sahiptir" ilkesiyle TUTARLI ve `permissionCatalog.ts`'e yeni eklenip HENÜZ `permissions`
 * tablosuna sync edilmemiş bir anahtarın admin'den de gizlenmesini önler. ADMIN olmayanlar
 * için bilinmeyen anahtar fail-CLOSED (görünmez).
 */
let cachedPromise: Promise<Set<string>> | null = null

function fetchPermissions(): Promise<Set<string>> {
  if (!cachedPromise) {
    cachedPromise = apiClient.get<string[]>('/api/users/me/permissions').then((res) => new Set(res.data))
  }
  return cachedPromise
}

export function invalidatePermissionsCache() {
  cachedPromise = null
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

/**
 * Yetkisiz URL yönlendirmelerinde `/403-forbidden`e yönlendiren rota koruması.
 *
 * <p>bkz. PROGRESS madde 115 QA bulgusu (FINDING-7) - `permission` yerine (veya ek olarak)
 * `module` verilebilir: kullanıcı o modül anahtarına (ör. `ACCOUNTING`) VEYA o modüle ait
 * herhangi bir alt anahtara (`ACCOUNTING.` önekli) sahipse geçer. Bu granülerlik, seed
 * edilen `role_permissions` verisiyle uyumludur (roller çoğunlukla MODÜL anahtarı + birkaç
 * özel SAYFA anahtarı alır) ve iş modülü sayfalarını (Satış/Satın Alma/Stok/Finans/Muhasebe/
 * İK) adres çubuğundan yetkisiz erişime karşı korur. Admin daima geçer.
 */
export function RequirePermission({
  permission,
  module,
  children,
}: {
  permission?: string
  module?: string
  children: ReactNode
}) {
  const { hasPermission, keys, isAdmin, loading } = usePermissions()
  if (loading) return null
  const allowed =
    isAdmin ||
    (permission != null && hasPermission(permission)) ||
    (module != null && (keys.has(module) || [...keys].some((k) => k.startsWith(`${module}.`))))
  if (!allowed) return <Navigate to="/403-forbidden" replace />
  return <>{children}</>
}
