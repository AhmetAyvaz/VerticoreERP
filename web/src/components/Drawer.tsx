import { useEffect } from 'react'
import type { ReactNode } from 'react'

/**
 * bkz. GÖREV bölüm 2 (madde 47) - "Ultra Geniş Slide-over Drawer" (en az %85
 * genişlik) - Yevmiye Fişi'nin 9 sütunlu geniş tablosunun `Modal.tsx`'in
 * standart 520-900px panelinde sıkışmasını/taşmasını önlemek için. Sağdan
 * kayarak açılır, `Modal.tsx` ile AYNI backdrop/Escape-ile-kapatma
 * davranışını izler (tutarlılık) ama genişlik/animasyon farklıdır.
 *
 * bkz. "ERP Frontend UI/UX İyileştirmeleri" master prompt (bölüm 3.A) - `width` prop'u
 * eklendi: varsayılan (verilmezse) YİNE %92 viewport/1600px (form/liste-tablosu senaryoları
 * için, DEĞİŞMEDİ); QuickDetailDrawer gibi daha dar/sabit-genişlikli kullanım durumları için
 * (örn. `width="700px"`) override edilebilir. `headerActions` - başlığın YANINA, [X] Kapat
 * butonunun SOLUNA ek aksiyon butonları (örn. Yazdır/PDF) koymak için.
 */
export function Drawer({
  title,
  onClose,
  children,
  width,
  headerActions,
}: {
  title: ReactNode
  onClose: () => void
  children: ReactNode
  width?: string
  headerActions?: ReactNode
}) {
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose()
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [onClose])

  return (
    <div className="drawer-backdrop" onClick={onClose}>
      <div className="drawer-panel" style={width ? { width, maxWidth: width } : undefined} onClick={(e) => e.stopPropagation()}>
        <div className="drawer-header">
          <h3>{title}</h3>
          <div style={{ display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
            {headerActions}
            <button type="button" className="modal-close" onClick={onClose} aria-label="Kapat">
              &times;
            </button>
          </div>
        </div>
        <div className="drawer-body">{children}</div>
      </div>
    </div>
  )
}
