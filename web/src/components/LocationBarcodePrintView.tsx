import JsBarcode from 'jsbarcode'
import { useEffect, useRef } from 'react'
import { Modal } from './Modal'

/**
 * bkz. UI/UX Yeniden Tasarım Paketi madde 13 - Depo Lokasyon Listesi barkod yazdırma. Modal
 * `document.body`ye portallandığından (bkz. Modal.tsx), yazdırma sırasında `#root` (sidebar +
 * sayfa içeriği) `body:has(.barcode-print-sheet)` CSS kuralıyla (bkz. index.css) tamamen gizlenip
 * yalnızca bu etiket sayfası basılır - ayrı bir yazdırma penceresi açmaya gerek kalmaz.
 */
export function LocationBarcodePrintView({
  items,
  onClose,
}: {
  items: { code: string; barcode: string; typeLabel?: string }[]
  onClose: () => void
}) {
  return (
    <Modal title={`Lokasyon Barkodları (${items.length})`} onClose={onClose} wide>
      <div className="barcode-print-sheet">
        <div className="no-print" style={{ display: 'flex', justifyContent: 'flex-end', marginBottom: '0.75rem' }}>
          <button type="button" className="btn btn-primary" onClick={() => window.print()}>
            Yazdır
          </button>
        </div>
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(180px, 1fr))', gap: '0.75rem' }}>
          {items.map((item) => (
            <LocationBarcodeLabel key={item.barcode} {...item} />
          ))}
        </div>
      </div>
    </Modal>
  )
}

function LocationBarcodeLabel({ code, barcode, typeLabel }: { code: string; barcode: string; typeLabel?: string }) {
  const svgRef = useRef<SVGSVGElement>(null)

  useEffect(() => {
    if (!svgRef.current) return
    try {
      JsBarcode(svgRef.current, barcode, {
        format: 'EAN13',
        width: 1.4,
        height: 42,
        fontSize: 12,
        margin: 4,
        displayValue: true,
      })
    } catch {
      /* geçersiz/eski (13 hane olmayan, ör. kullanıcı serbest metin) barkod - CODE128'e düş */
      JsBarcode(svgRef.current, barcode, { format: 'CODE128', width: 1.4, height: 42, fontSize: 12, margin: 4, displayValue: true })
    }
  }, [barcode])

  return (
    <div
      style={{
        border: '1px solid var(--color-border)',
        borderRadius: 'var(--radius-md, 6px)',
        padding: '0.5rem',
        textAlign: 'center',
        breakInside: 'avoid',
      }}
    >
      <div style={{ fontWeight: 700, fontSize: '0.85rem', marginBottom: '0.15rem' }}>{code}</div>
      {typeLabel && <div style={{ fontSize: '0.7rem', color: 'var(--color-text-muted)', marginBottom: '0.2rem' }}>{typeLabel}</div>}
      <svg ref={svgRef} style={{ maxWidth: '100%' }} />
    </div>
  )
}
