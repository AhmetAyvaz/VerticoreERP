import { useEffect, useMemo, useState } from 'react'
import { apiClient } from '../api/client'
import { Modal } from './Modal'
import { UnitText } from '../hooks/useUnitLabel'

/**
 * bkz. PROGRESS madde 155 FAZ 9 — "Belge Çağır" (Source Reference Tracking), İSTEMCİ-TARAFLI.
 * Artık backend'de belge OLUŞTURMAZ: `/api/sales/source-documents` ile açık kaynak belgeleri
 * getirir, kullanıcının seçtiği kalemleri (seçili miktarlarla) `onImported(lines)` ile çağıran
 * forma verir. Form bunları mevcut state'ine ekler (kaynak rozetli, alanları kilitli). Belge +
 * kaynak stat değişimi ancak "Kaydet"te olur.
 */

export type BelgeCagirTarget = 'ORDER' | 'DELIVERY_NOTE' | 'INVOICE'
export type SourceKind = 'OFFER' | 'ORDER' | 'DELIVERY_NOTE'

export type ImportedLine = {
  sourceType: SourceKind
  documentId: number
  documentNumber: string
  sourceLineId: number
  productId: number | null
  productName: string | null
  stockCode: string | null
  unit: string | null
  unitPrice: number | null
  vatRate: number | null
  discountRate: number | null
  discount2: number | null
  discount3: number | null
  discountAmount: number | null
  lotNo: string | null
  serialNo: string | null
  expiryDate: string | null
  lineNote: string | null
  quantity: number
  remainingQuantity: number
  /** bkz. PROGRESS madde 161 FAZ 3 - kaynak belge hedeften farklı para biriminde ise dolu
   *  (unitPrice zaten hedef para birimine çevrilmiştir, bunlar denetim izi içindir). */
  originalCurrency: string | null
  originalUnitPrice: number | null
}

type Line = {
  sourceLineId: number
  productId: number | null
  productName: string | null
  stockCode: string | null
  unit: string | null
  unitPrice: number | null
  vatRate: number | null
  discountRate: number | null
  discount2: number | null
  discount3: number | null
  discountAmount: number | null
  lotNo: string | null
  serialNo: string | null
  expiryDate: string | null
  lineNote: string | null
  documentQuantity: number
  consumedQuantity: number
  remainingQuantity: number
  originalCurrency: string | null
  originalUnitPrice: number | null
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

const nf = (n: number) => n.toLocaleString('tr-TR', { maximumFractionDigits: 3 })

export function BelgeCagirModal({
  targetType,
  customerId,
  currency,
  direction,
  onClose,
  onImported,
  importedQtyByLineId,
}: {
  targetType: BelgeCagirTarget
  /** bkz. PROGRESS madde 161 FAZ 2 - PURCHASE'da bu id tedarikçi id'sidir (parametre adı
   *  geriye dönük uyum için customerId olarak kalır, anlamı direction'a göre değişir). */
  customerId?: number | null
  currency?: string | null
  /** bkz. PROGRESS madde 161 FAZ 2 - satın alma paritesi; verilmezse SALES (mevcut davranış). */
  direction?: 'SALES' | 'PURCHASE'
  onClose: () => void
  onImported: (lines: ImportedLine[]) => void
  /** bkz. PROGRESS madde 155 FAZ 10 — kaynak kalem id → o an formdaki toplam miktar. Modal
   *  "kalan"ı bu miktarı DÜŞEREK gösterir; kalan 0'a inince satır kilitlenir ("EKLENDİ"). */
  importedQtyByLineId?: Record<number, number>
}) {
  const [groups, setGroups] = useState<Group[]>([])
  const [activeTab, setActiveTab] = useState(0)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [expanded, setExpanded] = useState<Set<number>>(new Set())
  const [amounts, setAmounts] = useState<Record<string, string>>({})

  const importedQty = useMemo(() => importedQtyByLineId ?? {}, [importedQtyByLineId])
  /** Kaynak kalemin GERÇEK kalan miktarı: DTO kalanı − formda o kalem için mevcut miktar. */
  const netRemaining = (l: Line) => Math.max(0, l.remainingQuantity - (importedQty[l.sourceLineId] ?? 0))

  useEffect(() => {
    setLoading(true)
    const params = new URLSearchParams({ targetType })
    if (customerId) params.set('customerId', String(customerId))
    if (currency) params.set('currency', currency)
    if (direction) params.set('direction', direction)
    apiClient
      .get<Group[]>(`/api/sales/source-documents?${params.toString()}`)
      .then((r) => {
        setGroups(r.data)
        setExpanded(new Set(r.data[0]?.documents.map((d) => d.id) ?? []))
      })
      .catch((e) => setError(e?.response?.data?.message ?? 'Kaynak belgeler yüklenemedi'))
      .finally(() => setLoading(false))
  }, [targetType, customerId, currency, direction])

  const group = groups[activeTab]
  // bkz. GIB_GONDERIM_DENETIM_RAPORU.md BUG-3 - anahtar sourceType İÇERMİYORDU: Sipariş ve
  // İrsaliye tabloları ayrı id-sekansları kullandığından aynı sayısal id'ye sahip bir sipariş
  // ile bir irsaliye state'i çakışabiliyordu. sourceType eklendi.
  const key = (sourceType: string, docId: number, lineId: number) => `${sourceType}:${docId}:${lineId}`

  const toggleLine = (g: Group, doc: Doc, line: Line, on: boolean) => {
    setAmounts((prev) => {
      const next = { ...prev }
      if (on) next[key(g.sourceType, doc.id, line.sourceLineId)] = String(netRemaining(line))
      else delete next[key(g.sourceType, doc.id, line.sourceLineId)]
      return next
    })
  }

  const selected = useMemo(() => {
    let count = 0
    let total = 0
    for (const g of groups) {
      for (const d of g.documents) {
        for (const l of d.lines) {
          const v = Number(amounts[key(g.sourceType, d.id, l.sourceLineId)] ?? NaN)
          if (v > 0) {
            count++
            total += v * Number(l.unitPrice ?? 0)
          }
        }
      }
    }
    return { count, total }
  }, [amounts, groups])

  /** bkz. GIB_GONDERIM_DENETIM_RAPORU.md BUG-3 - ÖNCEDEN yalnızca aktif sekmenin (`group`)
   * belgeleri taranıyordu; kullanıcı birden fazla sekmede (örn. fatura hedefinde "Açık
   * İrsaliyeler" + "Açık Siparişler") kalem işaretleyip kaydettiğinde, aktif OLMAYAN
   * sekmedeki seçimler sessizce kayboluyordu - alttaki "Seçilen kalem" sayacı ise TÜM
   * sekmelerin toplamını gösterdiği için kullanıcı bunu fark edemiyordu. Artık TÜM `groups`
   * taranır, sayaçla davranış birebir tutarlı. */
  const doImport = () => {
    setError(null)
    const out: ImportedLine[] = []
    for (const g of groups) {
      for (const d of g.documents) {
        for (const l of d.lines) {
          const v = Number(amounts[key(g.sourceType, d.id, l.sourceLineId)] ?? 0)
          if (v <= 0) continue
          if (v > netRemaining(l) + 1e-9) {
            setError(`${l.productName ?? 'Kalem'}: aktarılacak miktar kalan (${nf(netRemaining(l))}) miktarını aşamaz.`)
            return
          }
          out.push({
            sourceType: g.sourceType as SourceKind,
            documentId: d.id,
            documentNumber: d.number,
            sourceLineId: l.sourceLineId,
            productId: l.productId,
            productName: l.productName,
            stockCode: l.stockCode,
            unit: l.unit,
            unitPrice: l.unitPrice,
            vatRate: l.vatRate,
            discountRate: l.discountRate,
            discount2: l.discount2,
            discount3: l.discount3,
            discountAmount: l.discountAmount,
            lotNo: l.lotNo,
            serialNo: l.serialNo,
            expiryDate: l.expiryDate,
            lineNote: l.lineNote,
            quantity: v,
            remainingQuantity: l.remainingQuantity,
            originalCurrency: l.originalCurrency,
            originalUnitPrice: l.originalUnitPrice,
          })
        }
      }
    }
    if (!out.length) {
      setError('En az bir kalem için miktar giriniz.')
      return
    }
    onImported(out)
  }

  return (
    <Modal title="🔗 Belge Çağır — Kaynak Belge Kalemleri" onClose={onClose} wide>
      {loading ? (
        <p className="form-hint">Yükleniyor…</p>
      ) : (
        <>
          <div className="pill-tabs" style={{ marginBottom: '0.9rem' }}>
            {groups.map((g, i) => (
              <button
                key={g.sourceType + i}
                type="button"
                className={`pill-tab${i === activeTab ? ' pill-tab-active' : ''}`}
                onClick={() => setActiveTab(i)}
              >
                {g.label}
                <span className="pill-tab-count">{g.documents.length}</span>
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
                            const k = key(group.sourceType, doc.id, l.sourceLineId)
                            const checked = amounts[k] !== undefined
                            // bkz. PROGRESS madde 155 FAZ 10 — kalan = DTO kalanı − formdaki mevcut miktar.
                            const rem = netRemaining(l)
                            const inForm = importedQty[l.sourceLineId] ?? 0
                            const done = rem <= 1e-9
                            return (
                              <tr key={l.sourceLineId} style={done ? { opacity: 0.45 } : undefined}>
                                <td>
                                  <input
                                    type="checkbox"
                                    checked={checked}
                                    disabled={done}
                                    onChange={(e) => toggleLine(group, doc, l, e.target.checked)}
                                  />
                                </td>
                                <td>
                                  {l.stockCode ? `${l.stockCode} · ` : ''}
                                  {l.productName ?? '-'}
                                  {done && <span className="status-badge status-badge-gray" style={{ marginLeft: 6 }}>EKLENDİ</span>}
                                  {!done && inForm > 0 && (
                                    <span className="status-badge status-badge-blue" style={{ marginLeft: 6 }}>
                                      formda {nf(inForm)}
                                    </span>
                                  )}
                                  {/* bkz. PROGRESS madde 161 FAZ 3 - kur dönüşümü uygulandıysa bilgilendirici satır. */}
                                  {l.originalCurrency && l.originalUnitPrice != null && (
                                    <div className="form-hint" style={{ marginTop: 2 }}>
                                      🔁 {l.originalUnitPrice.toLocaleString('tr-TR', { maximumFractionDigits: 4 })}{' '}
                                      {l.originalCurrency} → {(l.unitPrice ?? 0).toLocaleString('tr-TR', { maximumFractionDigits: 2 })}{' '}
                                      (bugünkü TCMB kuru — kaydetmeden önce kontrol edin)
                                    </div>
                                  )}
                                </td>
                                <td style={{ textAlign: 'right' }}>
                                  {nf(l.documentQuantity)} <UnitText code={l.unit} />
                                </td>
                                <td style={{ textAlign: 'right' }}>{nf(l.consumedQuantity + inForm)}</td>
                                <td style={{ textAlign: 'right', fontWeight: 600 }}>{nf(rem)}</td>
                                <td style={{ textAlign: 'right' }}>
                                  <input
                                    type="number"
                                    step="0.001"
                                    min={0}
                                    max={rem}
                                    disabled={!checked}
                                    value={amounts[k] ?? ''}
                                    onChange={(e) => setAmounts((prev) => ({ ...prev, [k]: e.target.value }))}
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
              <button type="button" className="btn btn-secondary" onClick={onClose}>
                Kapat
              </button>
              <button type="button" className="btn btn-primary" onClick={doImport} disabled={selected.count === 0}>
                📥 Seçilenleri Forma Ekle
              </button>
            </span>
          </div>
        </>
      )}
    </Modal>
  )
}
