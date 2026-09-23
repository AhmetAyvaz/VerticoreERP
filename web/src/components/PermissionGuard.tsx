import { cloneElement, isValidElement, type ReactElement, type ReactNode } from 'react'
import { usePageAction, usePermissions } from '../hooks/usePermissions'

/**
 * bkz. PROGRESS madde 115 (Full RBAC) - tekil UI yetki koruması. Ekleme/Silme/Düzenleme/
 * Dışa Aktarma/Onaylama gibi aksiyon butonlarını sarar; kullanıcının `permission` anahtarına
 * sahip olmadığı durumda:
 *  - `mode="hide"` (varsayılan): children hiç render edilmez.
 *  - `mode="disable"`: children (tek bir element ise) `disabled` + açıklayıcı `title` ile pasif.
 *
 * İzin kataloğu backend'dedir (PermissionCatalog.java) - anahtarlar Rol ve İzin Yönetimi ağacında görünür.
 */
export function PermissionGuard({
  permission,
  mode = 'hide',
  fallback = null,
  children,
}: {
  permission: string
  mode?: 'hide' | 'disable'
  fallback?: ReactNode
  children: ReactNode
}) {
  const { hasPermission, loading } = usePermissions()

  if (loading) {
    // izinler yüklenene kadar gizle (yanıp sönmeyi önler); admin zaten anında true döner.
    return <>{fallback}</>
  }
  if (hasPermission(permission)) {
    return <>{children}</>
  }
  if (mode === 'disable' && isValidElement(children)) {
    const el = children as ReactElement<{ disabled?: boolean; title?: string }>
    return cloneElement(el, {
      disabled: true,
      title: 'Bu işlem için yetkiniz yok',
    })
  }
  return <>{fallback}</>
}

/**
 * İçinde bulunulan ekranın bir buton iznine (CREATE, APPROVE...) göre çocukları gösterir (madde 242 adım 4 - ekran
 * PageGuard bağlamından gelir; anahtar `<EKRAN>.<action>`). Ekran bu işlemi tanımlamıyorsa gösterir - karar API'de.
 */
export function IfPageAction({ action, children }: { action: string; children: ReactNode }) {
  return usePageAction(action) ? <>{children}</> : null
}
