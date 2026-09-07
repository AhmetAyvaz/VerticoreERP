import { useRef, useState, type ReactNode } from 'react'
import { ChevronDown, FileSpreadsheet, Printer } from 'lucide-react'
import { PortalMenu } from './PortalMenu'

/**
 * bkz. "UI/UX Standardizasyonu, Sayfa Yapılandırması ve Refactoring Yönergesi" madde 1.1 -
 * Rapor/hareket sayfalarında sayfa başlığının sağındaki "İşlemler" (Actions) dropdown'ı:
 * müstakil Excel/PDF/Yazdır butonları KALDIRILIR, hepsi tek dropdown'a toplanır.
 *
 * `ReorderAlertsPage`'teki (PROGRESS madde 125) inline desen DRY'landı - `PortalMenu` +
 * `.btn btn-secondary` + `.dropdown-item` görsel desenıyle birebir aynı.
 */
export function ReportActionsMenu({
  onExcel,
  onPdf,
  onPrint,
  excelLabel = "Excel'e Aktar",
  pdfLabel = 'PDF İndir',
  extraItems,
}: {
  onExcel?: () => void
  /** Verilmezse `window.print` kullanılır. */
  onPdf?: () => void
  /** Verilmezse `window.print` kullanılır. */
  onPrint?: () => void
  excelLabel?: string
  pdfLabel?: string
  /** Menüye eklenecek sayfaya özel ekstra `.dropdown-item` düğmeleri. */
  extraItems?: ReactNode
}) {
  const [open, setOpen] = useState(false)
  const ref = useRef<HTMLButtonElement>(null)
  const pdf = onPdf ?? (() => window.print())
  const print = onPrint ?? (() => window.print())

  return (
    <>
      <button ref={ref} type="button" className="btn btn-secondary no-print" onClick={() => setOpen((v) => !v)}>
        İşlemler <ChevronDown size={14} />
      </button>
      <PortalMenu open={open} anchorRef={ref} onClose={() => setOpen(false)} align="right" minWidth={200}>
        {onExcel && (
          <button type="button" className="dropdown-item" onClick={() => { setOpen(false); onExcel() }}>
            <FileSpreadsheet size={14} /> {excelLabel}
          </button>
        )}
        <button type="button" className="dropdown-item" onClick={() => { setOpen(false); pdf() }}>
          <Printer size={14} /> {pdfLabel}
        </button>
        <button type="button" className="dropdown-item" onClick={() => { setOpen(false); print() }}>
          <Printer size={14} /> Yazdır
        </button>
        {extraItems}
      </PortalMenu>
    </>
  )
}
