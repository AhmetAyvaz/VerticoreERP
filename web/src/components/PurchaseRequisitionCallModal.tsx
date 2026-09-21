import { useEffect, useMemo, useState } from 'react'
import { apiClient } from '../api/client'
import type { PurchaseRequisition } from '../api/types'
import { Modal } from './Modal'
import { UnitText } from '../hooks/useUnitLabel'

/**
 * bkz. PROGRESS madde 157 - Satın Alma Siparişi "Belge Çağır (Onaylı Talepler)". Onaylı İç
 * Talep kalemlerini forma aktarır (ürün + miktar + birim; fiyat kullanıcıdan). Kısmi aktarım +
 * birleştirme (madde 155 FAZ 10 BelgeCagirModal deseni).
 */
export type RequisitionImportedLine = {
  requisitionId: number
  requisitionNo: string
  sourceLineId: number
  productId: number | null
  productName: string | null
  unit: string | null
  quantity: number
  remainingQuantity: number
}

export function PurchaseRequisitionCallModal({
  importedQtyByLineId,
  onClose,
  onImported,
}: {
  importedQtyByLineId: Record<number, number>
  onClose: () => void
  onImported: (lines: RequisitionImportedLine[]) => void
}) {
  const [rows, setRows] = useState<PurchaseRequisition[]>([])
  const [loading, setLoading] = useState(true)
  const [qty, setQty] = useState<Record<number, string>>({})
  const [checked, setChecked] = useState<Set<number>>(new Set())

  useEffect(() => {
    apiClient
      .get<PurchaseRequisition[]>('/api/purchases/requisitions/approved-for-order')
      .then((r) => setRows(r.data))
      .catch(() => setRows([]))
      .finally(() => setLoading(false))
  }, [])

  const netRemaining = (lineId: number, remaining: number) =>
    Math.max(0, remaining - (importedQtyByLineId[lineId] ?? 0))

  const nf = useMemo(() => new Intl.NumberFormat('tr-TR', { maximumFractionDigits: 3 }), [])

  const toggle = (lineId: number, rem: number) => {
    setChecked((prev) => {
      const next = new Set(prev)
      if (next.has(lineId)) next.delete(lineId)
      else {
        next.add(lineId)
        setQty((q) => ({ ...q, [lineId]: q[lineId] ?? String(netRemaining(lineId, rem)) }))
      }
      return next
    })
  }

  const doImport = () => {
    const out: RequisitionImportedLine[] = []
    for (const r of rows) {
      for (const it of r.items) {
        if (!it.id || !checked.has(it.id)) continue
        const rem = Number(it.remainingOrderQuantity ?? it.quantity ?? 0)
        const netRem = netRemaining(it.id, rem)
        const v = Math.min(Number(qty[it.id] ?? netRem) || 0, netRem)
        if (v <= 0) continue
        out.push({
          requisitionId: r.id!,
          requisitionNo: r.requisitionNo ?? '',
          sourceLineId: it.id,
          productId: it.productId ?? null,
          productName: it.productName ?? null,
          unit: it.unit ?? null,
          quantity: v,
          remainingQuantity: rem,
        })
      }
    }
    if (out.length === 0) return
    onImported(out)
  }

  const selectedCount = checked.size

  return (
    <Modal title="Belge Çağır — Onaylı Satınalma Talepleri" onClose={onClose} wide>
      {loading ? (
        <p>Yükleniyor…</p>
      ) : rows.length === 0 ? (
        <p style={{ color: 'var(--color-text-muted)' }}>Aktarılabilecek onaylı talep yok.</p>
      ) : (
        <div style={{ display: 'grid', gap: 16 }}>
          {rows.map((r) => (
            <div key={r.id} style={{ border: '1px solid var(--color-border)', borderRadius: 8, padding: 12 }}>
              <div style={{ fontWeight: 700, marginBottom: 8 }}>
                🔗 {r.requisitionNo}
                <span style={{ fontWeight: 400, color: 'var(--color-text-muted)', marginLeft: 8 }}>
                  {r.requesterDept ?? ''} · İhtiyaç: {r.neededByDate ?? '-'}
                </span>
              </div>
              <table className="items-table">
                <thead>
                  <tr>
                    <th style={{ width: 32 }}></th>
                    <th>ÜRÜN</th>
                    <th style={{ textAlign: 'right' }}>TALEP MİK.</th>
                    <th style={{ textAlign: 'right' }}>AKTARILAN</th>
                    <th style={{ textAlign: 'right' }}>KALAN</th>
                    <th style={{ textAlign: 'right' }}>AKTARILACAK</th>
                  </tr>
                </thead>
                <tbody>
                  {r.items.map((it) => {
                    const rem = Number(it.remainingOrderQuantity ?? it.quantity ?? 0)
                    const inForm = importedQtyByLineId[it.id!] ?? 0
                    const netRem = netRemaining(it.id!, rem)
                    const done = netRem <= 1e-9
                    return (
                      <tr key={it.id} style={done ? { opacity: 0.5 } : undefined}>
                        <td>
                          <input type="checkbox" checked={checked.has(it.id!)} disabled={done} onChange={() => toggle(it.id!, rem)} />
                        </td>
                        <td>
                          {it.productName ?? it.description ?? `Ürün #${it.productId}`}
                          {!done && inForm > 0 && (
                            <span className="status-badge status-badge-blue" style={{ marginLeft: 6 }}>formda {nf.format(inForm)}</span>
                          )}
                          {done && <span className="status-badge status-badge-green" style={{ marginLeft: 6 }}>EKLENDİ</span>}
                        </td>
                        <td style={{ textAlign: 'right' }}>{nf.format(Number(it.quantity ?? 0))} <UnitText code={it.unit} /></td>
                        <td style={{ textAlign: 'right' }}>{nf.format(Number(it.orderedQuantity ?? 0))}</td>
                        <td style={{ textAlign: 'right', fontWeight: 700 }}>{nf.format(netRem)}</td>
                        <td style={{ textAlign: 'right' }}>
                          <input
                            type="number" step="0.001" min={0} max={netRem}
                            value={qty[it.id!] ?? ''}
                            disabled={done || !checked.has(it.id!)}
                            onChange={(e) => setQty((q) => ({ ...q, [it.id!]: e.target.value }))}
                            style={{ width: 90 }}
                          />
                        </td>
                      </tr>
                    )
                  })}
                </tbody>
              </table>
            </div>
          ))}
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
            <span style={{ color: 'var(--color-text-muted)' }}>Seçilen kalem: {selectedCount}</span>
            <div style={{ display: 'flex', gap: 8 }}>
              <button type="button" onClick={onClose}>Kapat</button>
              <button type="button" className="btn-primary" disabled={selectedCount === 0} onClick={doImport}>
                Seçilenleri Forma Ekle
              </button>
            </div>
          </div>
        </div>
      )}
    </Modal>
  )
}
