import { useEffect } from 'react'
import type { ReactNode } from 'react'
import { createPortal } from 'react-dom'

/**
 * bkz. docs/ui-patterns.md SS1 (Tek Form Kaynagi). Liste sayfalarindaki
 * Ekle/Duzenle aksiyonlarinin ikisi de bu bilesen icinde ayni form
 * bilesenini acar.
 *
 * bkz. PROGRESS madde 121 - `.modal-backdrop` (`position: fixed`) `document.body`ye
 * PORTAL edilir. Aksi halde modal, `backdrop-filter` içeren bir ata (`.page-header`,
 * `.data-table-container` gibi) altında render edildiğinde CSS spesifikasyonu geregi
 * o ata `position: fixed` için CONTAINING BLOCK + yeni bir stacking context olur;
 * modal o dar kutunun içine hapsolup tablonun ARKASINDA kalırdı (İşlemler dropdown'ından
 * açılan `ExcelImportModal`'de görüldü). Portal ile modal her zaman viewport köküne,
 * ata katmanlama sınırlarından bağımsız açılır.
 */
export function Modal({
  title,
  onClose,
  children,
  wide,
}: {
  title: string
  onClose: () => void
  children: ReactNode
  /** bkz. PROGRESS.md madde 34 - sekmeli/coklu-sutun tanimlama formlari (Musteri/Tedarikci/Urun/Kasa-Banka) icin genis modal standardi (min. 800px). */
  wide?: boolean
}) {
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose()
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [onClose])

  return createPortal(
    <div className="modal-backdrop" onClick={onClose} role="dialog" aria-modal="true" aria-label={title}>
      <div className={`modal-panel${wide ? ' modal-panel-wide' : ''}`} onClick={(e) => e.stopPropagation()}>
        <div className="modal-header">
          <h3>{title}</h3>
          <button type="button" className="modal-close" onClick={onClose} aria-label="Kapat">
            &times;
          </button>
        </div>
        <div className="modal-body">{children}</div>
      </div>
    </div>,
    document.body,
  )
}
