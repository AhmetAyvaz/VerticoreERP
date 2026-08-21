import { useEffect } from 'react'
import type { ReactNode } from 'react'

/**
 * bkz. GÖREV bölüm 2 (madde 47) - "Ultra Geniş Slide-over Drawer" (en az %85
 * genişlik) - Yevmiye Fişi'nin 9 sütunlu geniş tablosunun `Modal.tsx`'in
 * standart 520-900px panelinde sıkışmasını/taşmasını önlemek için. Sağdan
 * kayarak açılır, `Modal.tsx` ile AYNI backdrop/Escape-ile-kapatma
 * davranışını izler (tutarlılık) ama genişlik/animasyon farklıdır.
 */
export function Drawer({ title, onClose, children }: { title: string; onClose: () => void; children: ReactNode }) {
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose()
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [onClose])

  return (
    <div className="drawer-backdrop" onClick={onClose}>
      <div className="drawer-panel" onClick={(e) => e.stopPropagation()}>
        <div className="drawer-header">
          <h3>{title}</h3>
          <button type="button" className="modal-close" onClick={onClose} aria-label="Kapat">
            &times;
          </button>
        </div>
        <div className="drawer-body">{children}</div>
      </div>
    </div>
  )
}
