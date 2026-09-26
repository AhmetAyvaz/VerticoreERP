import { HelpButton } from '../help/HelpButton'
import { ArrowLeft } from 'lucide-react'
import type { ReactNode } from 'react'
import { useNavigate } from 'react-router-dom'

/**
 * bkz. GÖREV bölüm 3.1 (madde 44) - Tam Sayfa Form Donusumu: sabit ust
 * aksiyon bari. Sayfa kaydirilsa dahi `.topbar`'in (z-index:40) hemen
 * altinda sabit kalir (bkz. index.css `.form-page-header`, z-index:30,
 * `top: var(--topbar-height)`). "Vazgec" `backRoute`'a doner, "Kaydet"
 * cagiran formun kendi submit handler'ini tetikler (form disinda oldugu
 * icin `form` HTML attribute'u ile forma baglanir).
 */
export function FormPageHeader({
  backRoute,
  backLabel = 'Listeye Dön',
  title,
  formId,
  hideActions,
  saving,
  savingLabel,
  extraActions,
  hideSave,
}: {
  backRoute: string
  backLabel?: string
  title: string
  /** Kaydet butonunun `type="submit"` olarak baglandigi form'un id'si (bkz. `<form id={formId}>`). */
  formId?: string
  /** Formun kendi eylem düğmeleri (Taslak/Onayla vb.) gövdede kalıyorsa: yalnız geri bağlantısı + başlık (+ extraActions) gösterilir. */
  hideActions?: boolean
  saving?: boolean
  /** bkz. GÖREV bölüm 2 (madde 45) - `saving` true iken "Kaydediliyor..." yerine gosterilecek ozel metin
   * (orn. asenkron Sistem Barkodu uretimi surerken "Barkod Bekleniyor..."). Verilmezse varsayilan kullanilir. */
  savingLabel?: string
  extraActions?: ReactNode
  /** bkz. "FATURA & İRSALİYE STATÜ SADELEŞTİRMESİ, TABLO SÜTUN REFACTORING, CARİ DETAY VE İADE
   * EKRANLARI TEMİZLİĞİ" master prompt bölüm 3 - tablolardan Cari ismine tıklayınca açılan Salt
   * Okunur detay sayfasında "Kaydet" butonu tamamen gizlenir, "Vazgeç" "Kapat"a döner. */
  hideSave?: boolean
}) {
  const navigate = useNavigate()

  return (
    <div className="form-page-header">
      <div className="form-page-header-left">
        <button type="button" className="form-page-back" onClick={() => navigate(backRoute)}>
          <ArrowLeft size={16} /> {backLabel}
        </button>
        <h2 className="form-page-title">{title}</h2>
        <HelpButton />
      </div>
      <div className="form-page-actions">
        {extraActions}
        {!hideActions && (
          <button type="button" className="btn btn-secondary" onClick={() => navigate(backRoute)}>
            {hideSave ? 'Kapat' : 'Vazgeç'}
          </button>
        )}
        {!hideActions && !hideSave && (
          <button type="submit" form={formId} className="btn btn-primary" disabled={saving}>
            {saving ? (savingLabel ?? 'Kaydediliyor...') : 'Kaydet'}
          </button>
        )}
      </div>
    </div>
  )
}
