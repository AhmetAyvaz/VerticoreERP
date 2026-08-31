import { cloneElement, isValidElement, type ReactElement, type ReactNode } from 'react'
import { usePermissions } from '../hooks/usePermissions'

/**
 * bkz. PROGRESS madde 115 (Full RBAC) - tekil UI yetki koruması. Ekleme/Silme/Düzenleme/
 * Dışa Aktarma/Onaylama gibi aksiyon butonlarını sarar; kullanıcının `permission` anahtarına
 * sahip olmadığı durumda:
 *  - `mode="hide"` (varsayılan): children hiç render edilmez.
 *  - `mode="disable"`: children (tek bir element ise) `disabled` + açıklayıcı `title` ile pasif.
 *
 * `permissionCatalog.ts`'e eklenen her yeni anahtar, admin girişinde `POST /api/permissions/sync`
 * ile `permissions` tablosuna otomatik düşer (auto-registration) - manuel yetki kodlaması yok.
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
