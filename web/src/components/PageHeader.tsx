import { HelpButton } from '../help/HelpButton'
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
 *
 * <p>bkz. "GLOBAL LİSTE EKRANLARI UI/UX STANDARTLAŞTIRMASI (DESIGN SYSTEM)"
 * master prompt bölüm 1.A - GÖREV "ortak bir bileşen... oluştur VEYA MEVCUT
 * OLANLARI bu tasarıma %100 uyacak şekilde güncelle" diyor; bu bileşen 45+
 * sayfada ZATEN kullanıldığından (bkz. PROGRESS.md madde 93) İKİNCİ yol
 * seçildi - yeniden kullanılabilir bir sayfa başlığı zaten TEK, paylaşılan
 * bir yerde tanımlıydı, yeniden inşa etmeye gerek yoktu. Değişenler: ekmek
 * kırıntısı ayracı "/" -> "›" (GÖREV'in "aralarda `>` ayraç" istediği),
 * başlık artık gerçek bir `<h1>` (sayfanın semantik ana başlığı), YENİ
 * opsiyonel `subtitle` (başlığın altında 1 satırlık gri açıklama) eklendi.
 */
export function PageHeader({
  breadcrumb,
  title,
  subtitle,
  badge,
  actions,
}: {
  breadcrumb: string[]
  title: string
  /** bkz. GÖREV bölüm 1.A "Alt Açıklama Metni" - opsiyonel, verilmezse hiç render edilmez. */
  subtitle?: string
  badge?: PageHeaderBadge
  actions?: ReactNode
}) {
  const BadgeIcon = badge?.icon
  return (
    <div className="page-header">
      <div className="page-header-left">
        <div className="page-header-breadcrumb">{breadcrumb.join(' › ')}</div>
        <div className="title-with-help">
          <h1 className="page-header-title">{title}</h1>
          <HelpButton />
        </div>
        {subtitle && <div className="page-header-subtitle">{subtitle}</div>}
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
