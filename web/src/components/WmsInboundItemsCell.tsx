import { Eye } from 'lucide-react'
import { useRef, useState } from 'react'
import { createPortal } from 'react-dom'
import type { WmsInboundItem } from '../api/types'
import { Modal } from './Modal'
import { UnitText } from '../hooks/useUnitLabel'

/**
 * bkz. kullanıcı talebi - Mal Kabul Listesi "Kalemler" hücresi, Yevmiye Fiş Listesi'nin
 * "Satır (Hesaplar)" hücresiyle (bkz. JournalEntryAccountsCell.tsx) AYNI etkileşim deseni:
 *  - Mouse üzerine gelince: kalemleri özetleyen küçük bir hover popover (document.body'ye
 *    portal - tablo `overflow`ından bağımsız), mouse çekilince kaybolur, TIKLAMA gerekmez.
 *  - Göz ikonuna TIKLANINCA: tam "Kalemler" modalı (ürün / birim / beklenen-kabul edilen
 *    miktar / lot-seri / hedef lokasyon).
 */
export function WmsInboundItemsCell({ items, title }: { items: WmsInboundItem[]; title?: string }) {
  const iconRef = useRef<HTMLButtonElement>(null)
  const [hoverPos, setHoverPos] = useState<{ top: number; left: number } | null>(null)
  const [modalOpen, setModalOpen] = useState(false)

  const openHover = () => {
    const r = iconRef.current?.getBoundingClientRect()
    if (r) setHoverPos({ top: r.bottom + 6, left: Math.max(8, r.left - 200) })
  }

  return (
    <span style={{ display: 'inline-flex', alignItems: 'center', gap: '0.35rem' }}>
      <button
        ref={iconRef}
        type="button"
        className="icon-btn"
        title="Kalemleri göster"
        onMouseEnter={openHover}
        onMouseLeave={() => setHoverPos(null)}
        onClick={() => {
          setHoverPos(null)
          setModalOpen(true)
        }}
        style={{ display: 'inline-flex', alignItems: 'center', gap: '0.3rem' }}
      >
        <Eye size={13} /> {items.length} kalem
      </button>

      {hoverPos &&
        createPortal(
          <div
            style={{
              position: 'fixed',
              top: hoverPos.top,
              left: hoverPos.left,
              zIndex: 9998,
              background: 'var(--color-surface, #fff)',
              border: '1px solid var(--color-border)',
              borderRadius: 'var(--radius-sm, 6px)',
              boxShadow: '0 8px 24px rgba(0,0,0,0.14)',
              padding: '0.55rem 0.7rem',
              minWidth: 260,
              maxWidth: 380,
              fontSize: '0.78rem',
            }}
          >
            <div style={{ fontWeight: 700, marginBottom: '0.35rem' }}>Kalemler</div>
            {items.map((it, idx) => (
              <div key={idx} style={{ display: 'flex', justifyContent: 'space-between', gap: '0.75rem', padding: '0.12rem 0' }}>
                <span>{it.productName ?? `#${it.productId}`}</span>
                <span style={{ whiteSpace: 'nowrap', color: 'var(--color-text-muted)' }}>
                  {it.acceptedQty ?? 0}/{it.expectedQty} <UnitText code={it.unit} />
                </span>
              </div>
            ))}
          </div>,
          document.body,
        )}

      {modalOpen && (
        <Modal title={title ? `Kalemler — ${title}` : 'Kalemler'} onClose={() => setModalOpen(false)} wide>
          <div style={{ overflowX: 'auto' }}>
            <table className="items-table">
              <thead>
                <tr>
                  <th>Ürün</th>
                  <th>Birim</th>
                  <th style={{ textAlign: 'right' }}>Beklenen</th>
                  <th style={{ textAlign: 'right' }}>Kabul Edilen</th>
                  <th>Lot/Seri</th>
                  <th>Hedef Lokasyon</th>
                </tr>
              </thead>
              <tbody>
                {items.map((it, idx) => (
                  <tr key={idx}>
                    <td>{it.productName ?? `#${it.productId}`}</td>
                    <td><UnitText code={it.unit} fallback="-" /></td>
                    <td style={{ textAlign: 'right' }}>{it.expectedQty}</td>
                    <td style={{ textAlign: 'right' }}>{it.acceptedQty ?? 0}</td>
                    <td>{it.lotNo ?? it.serialNo ?? '-'}</td>
                    <td>{it.targetLocationCode ?? '-'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <div className="card-actions" style={{ marginTop: '1rem' }}>
            <button type="button" className="btn btn-secondary" onClick={() => setModalOpen(false)}>
              Kapat
            </button>
          </div>
        </Modal>
      )}
    </span>
  )
}
