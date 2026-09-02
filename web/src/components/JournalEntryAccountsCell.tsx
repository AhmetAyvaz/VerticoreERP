import { Eye } from 'lucide-react'
import { useRef, useState } from 'react'
import { createPortal } from 'react-dom'
import type { JournalEntry } from '../api/types'
import { Modal } from './Modal'

const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

/**
 * bkz. PROGRESS madde 124 bölüm 4 - Yevmiye Fiş Listesi "SATIR (HESAPLAR)" hücresi:
 *  - Hesap kodu rozetleri (eskiden olduğu gibi) + küçük bir "göz" ikonu.
 *  - İkonun ÜZERİNE gelince: borç/alacak hesap kodu + adı + tutarını özetleyen şık bir
 *    hover popover (`document.body`ye portal - tablo `overflow`ından bağımsız).
 *  - İkona TIKLAYINCA: geniş "Fiş Hesap Detayları" modalı (kod / ad / borç / alacak / açıklama
 *    + toplam satırı), "Kapat" ile kapanır.
 */
export function JournalEntryAccountsCell({ entry }: { entry: JournalEntry }) {
  const lines = entry.lines ?? []
  const codes = entry.lineAccountCodes ?? lines.map((l) => l.accountCode)
  const iconRef = useRef<HTMLButtonElement>(null)
  const [hoverPos, setHoverPos] = useState<{ top: number; left: number } | null>(null)
  const [modalOpen, setModalOpen] = useState(false)

  const totalDebit = lines.reduce((s, l) => s + (l.debit ?? 0), 0)
  const totalCredit = lines.reduce((s, l) => s + (l.credit ?? 0), 0)

  const openHover = () => {
    const r = iconRef.current?.getBoundingClientRect()
    if (r) setHoverPos({ top: r.bottom + 6, left: Math.max(8, r.left - 180) })
  }

  return (
    <span style={{ display: 'flex', alignItems: 'center', gap: '0.35rem', maxWidth: '100%', minWidth: 0 }}>
      <span
        style={{
          display: 'flex',
          gap: '0.25rem',
          overflow: 'hidden',
          flexWrap: 'nowrap',
          minWidth: 0,
        }}
      >
        {codes.map((code, idx) => (
          <span
            key={idx}
            className="status-badge status-default"
            style={{ fontSize: '0.72rem', flexShrink: 0 }}
          >
            {code}
          </span>
        ))}
      </span>
      {lines.length > 0 && (
        <button
          ref={iconRef}
          type="button"
          className="icon-btn"
          title="Hesap detayları"
          style={{ flexShrink: 0 }}
          onMouseEnter={openHover}
          onMouseLeave={() => setHoverPos(null)}
          onClick={() => {
            setHoverPos(null)
            setModalOpen(true)
          }}
        >
          <Eye size={15} />
        </button>
      )}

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
            <div style={{ fontWeight: 700, marginBottom: '0.35rem' }}>Hesap Özeti</div>
            {lines.map((l, idx) => (
              <div key={idx} style={{ display: 'flex', justifyContent: 'space-between', gap: '0.75rem', padding: '0.12rem 0' }}>
                <span>
                  <strong>{l.accountCode}</strong> {l.accountName ?? ''}
                </span>
                <span style={{ whiteSpace: 'nowrap', color: (l.debit ?? 0) > 0 ? '#059669' : '#dc2626' }}>
                  {(l.debit ?? 0) > 0 ? `B ${money(l.debit)}` : `A ${money(l.credit)}`}
                </span>
              </div>
            ))}
          </div>,
          document.body,
        )}

      {modalOpen && (
        <Modal title={`Fiş Hesap Detayları — ${entry.entryNumber ?? ''}`} onClose={() => setModalOpen(false)} wide>
          <div style={{ marginBottom: '0.75rem', color: 'var(--color-text-muted)', fontSize: '0.85rem' }}>
            {entry.entryDate} · {entry.description ?? '-'}
          </div>
          <div style={{ overflowX: 'auto' }}>
            <table className="items-table">
              <thead>
                <tr>
                  <th>Hesap Kodu</th>
                  <th>Hesap Adı</th>
                  <th style={{ textAlign: 'right' }}>Borç</th>
                  <th style={{ textAlign: 'right' }}>Alacak</th>
                  <th>Açıklama</th>
                </tr>
              </thead>
              <tbody>
                {lines.map((l, idx) => (
                  <tr key={idx}>
                    <td>
                      <span className="status-badge status-default" style={{ fontSize: '0.72rem' }}>
                        {l.accountCode}
                      </span>
                    </td>
                    <td>{l.accountName ?? '-'}</td>
                    <td style={{ textAlign: 'right' }}>{(l.debit ?? 0) > 0 ? money(l.debit) : ''}</td>
                    <td style={{ textAlign: 'right' }}>{(l.credit ?? 0) > 0 ? money(l.credit) : ''}</td>
                    <td>{l.description ?? '-'}</td>
                  </tr>
                ))}
              </tbody>
              <tfoot>
                <tr style={{ fontWeight: 700 }}>
                  <td colSpan={2} style={{ textAlign: 'right' }}>
                    Toplam
                  </td>
                  <td style={{ textAlign: 'right' }}>{money(totalDebit)}</td>
                  <td style={{ textAlign: 'right' }}>{money(totalCredit)}</td>
                  <td />
                </tr>
              </tfoot>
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
