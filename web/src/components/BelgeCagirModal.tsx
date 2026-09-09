import { useEffect, useMemo, useState } from 'react'
import { apiClient } from '../api/client'
import { Modal } from './Modal'

/**
 * bkz. PROGRESS madde 155 FAZ 3 — "Belge Çağır" (Source Reference Tracking).
 * Hedef belge (Sipariş / İrsaliye / Fatura) oluştururken açık kaynak belgelerin kalemlerini
 * seçili miktarlarla TEK bir hedef taslağına aktarır. Aktarım sonrası çağıran sayfa oluşan
 * taslağa yönlendirir (fiyatlar kaynak belgeden KİLİTLİ gelir).
 */

export type BelgeCagirTarget = 'ORDER' | 'DELIVERY_NOTE' | 'INVOICE'

type Line = {
  sourceLineId: number
  productId: number | null
  productName: string | null
  stockCode: string | null
  unit: string | null
  unitPrice: number | null
  documentQuantity: number
  consumedQuantity: number
  remainingQuantity: number
}
type Doc = {
  id: number
  number: string
  date: string
  currency: string
  statusLabel: string
  grandTotal: number | null
  fulfilledPercent: number
  lines: Line[]
}
type Group = { sourceType: string; label: string; documents: Doc[] }
type TransferResult = { targetType: string; id: number; number: string }

const nf = (n: number) => n.toLocaleString('tr-TR', { maximumFractionDigits: 3 })

export function BelgeCagirModal({
  targetType,
  customerId,
  currency,
  warehouseId,
  documentDate,
  onClose,
  onTransferred,
}: {
  targetType: BelgeCagirTarget
  customerId?: number | null
  currency?: string | null
  warehouseId?: number | null
  documentDate?: string | null
  onClose: () => void
  onTransferred: (result: TransferResult) => void
}) {
  const [groups, setGroups] = useState<Group[]>([])
  const [activeTab, setActiveTab] = useState(0)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [expanded, setExpanded] = useState<Set<number>>(new Set())
  // seçili kalem miktarları: `${docId}:${lineId}` → miktar string
  const [amounts, setAmounts] = useState<Record<string, string>>({})

  useEffect(() => {
    setLoading(true)
    const params = new URLSearchParams({ targetType })
    if (customerId) params.set('customerId', String(customerId))
    if (currency) params.set('currency', currency)
    apiClient
      .get<Group[]>(`/api/sales/source-documents?${params.toString()}`)
      .then((r) => {
        setGroups(r.data)
        setExpanded(new Set(r.data[0]?.documents.map((d) => d.id) ?? []))
      })
      .catch((e) => setError(e?.response?.data?.message ?? 'Kaynak belgeler yüklenemedi'))
      .finally(() => setLoading(false))
  }, [targetType, customerId, currency])

  const group = groups[activeTab]
  const key = (docId: number, lineId: number) => `${docId}:${lineId}`

  const toggleLine = (doc: Doc, line: Line, on: boolean) => {
    setAmounts((prev) => {
      const next = { ...prev }
      if (on) next[key(doc.id, line.sourceLineId)] = String(line.remainingQuantity)
      else delete next[key(doc.id, line.sourceLineId)]
      return next
    })
  }

  const selected = useMemo(() => {
    let count = 0
    let total = 0
    for (const g of groups) {
      for (const d of g.documents) {
        for (const l of d.lines) {
          const v = Number(amounts[key(d.id, l.sourceLineId)] ?? NaN)
          if (v > 0) {
            count++
            total += v * Number(l.unitPrice ?? 0)
          }
        }
      }
    }
    return { count, total }
  }, [amounts, groups])

  const submit = async () => {
    setError(null)
    // seçili grubu (aktif sekme) baz al — karışık türde aktarım yok
    const g = group
    if (!g) return
    const selections: { sourceType: string; documentId: number; lines: { sourceLineId: number; quantity: number }[] }[] =
      []
    for (const d of g.documents) {
      const lines: { sourceLineId: number; quantity: number }[] = []
      for (const l of d.lines) {
        const v = Number(amounts[key(d.id, l.sourceLineId)] ?? 0)
        if (v <= 0) continue
        if (v > l.remainingQuantity + 1e-9) {
          setError(`${l.productName ?? 'Kalem'}: aktarılacak miktar kalan (${nf(l.remainingQuantity)}) miktarını aşamaz.`)
          return
        }
        lines.push({ sourceLineId: l.sourceLineId, quantity: v })
      }
      if (lines.length) selections.push({ sourceType: g.sourceType, documentId: d.id, lines })
    }
    if (!selections.length) {
      setError('En az bir kalem için miktar giriniz.')
      return
    }
    setSubmitting(true)
    try {
      const { data } = await apiClient.post<TransferResult>('/api/sales/source-documents/transfer', {
        targetType,
        warehouseId: warehouseId ?? undefined,
        documentDate: documentDate ?? undefined,
        selections,
      })
      onTransferred(data)
    } catch (e) {
      const err = e as { response?: { data?: { message?: string } } }
      setError(err.response?.data?.message ?? 'Aktarım başarısız oldu')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <Modal title="🔗 Belge Çağır — Aktarılabilir Kaynak Belgeler" onClose={onClose} wide>
      {loading ? (
        <p className="form-hint">Yükleniyor…</p>
      ) : (
        <>
          <div className="tab-bar" style={{ marginBottom: '0.75rem' }}>
            {groups.map((g, i) => (
              <button
                key={g.sourceType + i}
                type="button"
                className={`tab-btn${i === activeTab ? ' tab-btn-active' : ''}`}
                onClick={() => setActiveTab(i)}
              >
                {g.label} ({g.documents.length})
              </button>
            ))}
          </div>

          {!group || group.documents.length === 0 ? (
            <p className="form-hint">Bu cari için aktarılabilir kaynak belge bulunamadı.</p>
          ) : (
            <div style={{ maxHeight: '52vh', overflowY: 'auto' }}>
              {group.documents.map((doc) => {
                const open = expanded.has(doc.id)
                return (
                  <div key={doc.id} className="card" style={{ marginBottom: '0.5rem', padding: '0.5rem 0.75rem' }}>
                    <button
                      type="button"
                      onClick={() =>
                        setExpanded((prev) => {
                          const n = new Set(prev)
                          n.has(doc.id) ? n.delete(doc.id) : n.add(doc.id)
                          return n
                        })
                      }
                      style={{
                        display: 'flex',
                        width: '100%',
                        alignItems: 'center',
                        gap: '0.5rem',
                        background: 'none',
                        border: 0,
                        cursor: 'pointer',
                        padding: 0,
                        font: 'inherit',
                      }}
                    >
                      <span>{open ? '▾' : '▸'}</span>
                      <strong>{doc.number}</strong>
                      <span style={{ color: 'var(--color-text-muted)' }}>{doc.date}</span>
                      <span className="status-badge status-default">%{nf(doc.fulfilledPercent)} aktarıldı</span>
                      {doc.grandTotal != null && (
                        <span style={{ marginLeft: 'auto' }}>
                          {doc.grandTotal.toLocaleString('tr-TR', { minimumFractionDigits: 2 })} {doc.currency}
                        </span>
                      )}
                    </button>
                    {open && (
                      <table className="items-table" style={{ marginTop: '0.5rem', minWidth: '640px' }}>
                        <thead>
                          <tr>
                            <th style={{ width: 32 }} />
                            <th>Ürün / Hizmet</th>
                            <th style={{ textAlign: 'right' }}>Belge Mik.</th>
                            <th style={{ textAlign: 'right' }}>Aktarılan</th>
                            <th style={{ textAlign: 'right' }}>Kalan</th>
                            <th style={{ textAlign: 'right', width: 120 }}>Aktarılacak</th>
                          </tr>
                        </thead>
                        <tbody>
                          {doc.lines.map((l) => {
                            const k = key(doc.id, l.sourceLineId)
                            const checked = amounts[k] !== undefined
                            return (
                              <tr key={l.sourceLineId}>
                                <td>
                                  <input
                                    type="checkbox"
                                    checked={checked}
                                    onChange={(e) => toggleLine(doc, l, e.target.checked)}
                                  />
                                </td>
                                <td>
                                  {l.stockCode ? `${l.stockCode} · ` : ''}
                                  {l.productName ?? '-'}
                                </td>
                                <td style={{ textAlign: 'right' }}>
                                  {nf(l.documentQuantity)} {l.unit ?? ''}
                                </td>
                                <td style={{ textAlign: 'right' }}>{nf(l.consumedQuantity)}</td>
                                <td style={{ textAlign: 'right' }}>{nf(l.remainingQuantity)}</td>
                                <td style={{ textAlign: 'right' }}>
                                  <input
                                    type="number"
                                    step="0.001"
                                    min={0}
                                    max={l.remainingQuantity}
                                    disabled={!checked}
                                    value={amounts[k] ?? ''}
                                    onChange={(e) =>
                                      setAmounts((prev) => ({ ...prev, [k]: e.target.value }))
                                    }
                                    style={{ width: 100, textAlign: 'right' }}
                                  />
                                </td>
                              </tr>
                            )
                          })}
                        </tbody>
                      </table>
                    )}
                  </div>
                )
              })}
            </div>
          )}

          {error && (
            <p className="form-error" style={{ marginTop: '0.5rem' }}>
              {error}
            </p>
          )}

          <div
            className="card-actions"
            style={{ marginTop: '0.75rem', justifyContent: 'space-between', alignItems: 'center' }}
          >
            <span className="form-hint">
              Seçilen kalem: {selected.count} · Tahmini tutar:{' '}
              {selected.total.toLocaleString('tr-TR', { minimumFractionDigits: 2 })}
            </span>
            <span style={{ display: 'flex', gap: '0.5rem' }}>
              <button type="button" className="btn btn-secondary" onClick={onClose} disabled={submitting}>
                İptal
              </button>
              <button
                type="button"
                className="btn btn-primary"
                onClick={submit}
                disabled={submitting || selected.count === 0}
              >
                {submitting ? 'Aktarılıyor…' : '📥 Seçilen Kalemleri Aktar'}
              </button>
            </span>
          </div>
        </>
      )}
    </Modal>
  )
}
