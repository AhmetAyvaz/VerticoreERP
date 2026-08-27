import { useEffect, useState } from 'react'
import { Navigate } from 'react-router-dom'
import type { ReactNode } from 'react'
import { apiClient } from '../api/client'

/**
 * bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
 * REFACTORING" bölüm 9.B - "UI Directives: hasPermission('BTN_KEY') kontrolü ile yetkisiz
 * butonları DOM'dan kaldır veya disabled yap." `/api/users/me/permissions` (bkz.
 * UserPermissionService) TEK seferlik istekle çekilip modül-seviyesinde ÖNBELLEKLENİR
 * (SystemSettingsContext.tsx'teki AYNI "ağır bir kütüphane eklemek yerine tek, paylaşılan
 * cache" ilkesi) - her `usePermissions()` çağıran bileşen AYNI, tek isteği paylaşır.
 *
 * <p><b>Bilinçli kapsam kararı:</b> bu hook/`<RequirePermission>` bileşeni bu görevde
 * SADECE Kullanıcı Yönetimi'nin KENDİ yeni sayfalarına (bkz. App.tsx rotaları) uygulandı -
 * uygulamadaki YÜZLERCE mevcut butonu tek tek `hasPermission()` ile sarmak, bu görevin
 * kapsamının çok ötesine geçen, ayrı ve büyük bir refactor olurdu (dürüstçe belgelenmiş,
 * bu projedeki diğer "Faz 2" kapsam kararlarıyla AYNI ilke).
 */
let cachedPromise: Promise<Set<string>> | null = null

function fetchPermissions(): Promise<Set<string>> {
  if (!cachedPromise) {
    cachedPromise = apiClient.get<string[]>('/api/users/me/permissions').then((res) => new Set(res.data));
  }
  return cachedPromise
}

export function invalidatePermissionsCache() {
  cachedPromise = null
}

export function usePermissions(): { keys: Set<string>; hasPermission: (key: string) => boolean; loading: boolean } {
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

  return { keys, hasPermission: (key: string) => keys.has(key), loading }
}

/** Yetkisiz URL yönlendirmelerinde `/403-forbidden`e yönlendiren rota koruması. */
export function RequirePermission({ permission, children }: { permission: string; children: ReactNode }) {
  const { hasPermission, loading } = usePermissions()
  if (loading) return null
  if (!hasPermission(permission)) return <Navigate to="/403-forbidden" replace />
  return <>{children}</>
}
