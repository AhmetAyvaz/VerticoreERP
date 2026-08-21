import type { LucideIcon } from 'lucide-react'
import type { ReactNode } from 'react'

export interface PageHeaderBadge {
  icon: LucideIcon
  text: string
}

/**
 * bkz. GÖREV bölüm 4 (Yeni Sayfa Başlığı Alanı Tasarımı). Eskiden her Liste
 * ekraninin en ustunde ham bir `<h2>Baslik</h2>` + "+ Ekle" satiri vardi -
 * Top Bar zaten aktif sayfa basligini gosterdigi icin bu gorsel bir tekrar
 * yaratiyordu. Bu bilesen onun yerine gecer: solda ince bir breadcrumb +
 * kurumsal baslik, sagda (opsiyonel) bir ozet rozeti (orn. "42 Aktif Urun")
 * ve sayfa aksiyonlari (orn. "+ Ekle").
 */
export function PageHeader({
  breadcrumb,
  title,
  badge,
  actions,
}: {
  breadcrumb: string[]
  title: string
  badge?: PageHeaderBadge
  actions?: ReactNode
}) {
  const BadgeIcon = badge?.icon
  return (
    <div className="page-header">
      <div className="page-header-left">
        <div className="page-header-breadcrumb">{breadcrumb.join(' / ')}</div>
        <h2 className="page-header-title">{title}</h2>
      </div>
      <div className="page-header-right">
        {badge && (
          <span className="page-header-badge">
            {BadgeIcon && <BadgeIcon size={13} strokeWidth={2.25} />}
            {badge.text}
          </span>
        )}
        {actions}
      </div>
    </div>
  )
}
