import { useMemo, useState } from 'react'
import type { Order } from '../../api/types'
import { Modal } from '../../components/Modal'
import { qty } from './orderShared'

type Target = 'delivery-note' | 'invoice'

/**
 * bkz. PROGRESS madde 116 bölüm 10/14 - Sipariş → İrsaliye/Fatura dönüşümünde KISMİ sevkiyat:
 * kullanıcı kalem başına dönüştürülecek miktarı seçer (varsayılan = kalan). Sipariş miktarını
 * (kalan) aşamaz - hem burada hem backend'de guard.
 */
export function OrderConvertModal({
  order,
  target,
  kind,
  onClose,
  onConvert,
}: {
  order: Order
  target: Target
  kind: 'SALES' | 'PURCHASE'
  onClose: () => void
  onConvert: (lines: { orderItemId: number; quantity: number }[]) => Promise<void>
}) {
  const done = (it: Order['items'][number]) =>
    kind === 'SALES' ? Number(it.dispatchedQuantity ?? 0) : Number(it.receivedQuantity ?? 0)
  const remaining = (it: Order['items'][number]) => Number(it.quantity ?? 0) - done(it)

  const eligible = useMemo(() => order.items.filter((it) => remaining(it) > 0), [order.items])

  const [amounts, setAmounts] = useState<Record<number, string>>(() =>
    Object.fromEntries(eligible.map((it) => [it.id!, String(remaining(it))])),
  )
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const titleWord = target === 'delivery-note' ? 'İrsaliye' : 'Fatura'
  const qtyWord = kind === 'SALES' ? (target === 'delivery-note' ? 'Sevk' : 'Fatura') : (target === 'delivery-note' ? 'Mal Kabul' : 'Fatura')

  const submit = async () => {
    setError(null)
    const lines: { orderItemId: number; quantity: number }[] = []
    for (const it of eligible) {
      const v = Number(amounts[it.id!] ?? 0)
      if (v <= 0) continue
      if (v > remaining(it)) {
        setError(`${it.productName ?? 'Kalem'}: ${qtyWord} miktarı kalan (${qty(remaining(it))}) miktarını aşamaz.`)
        return
      }
      lines.push({ orderItemId: it.id!, quantity: v })
    }
    if (lines.length === 0) {
      setError('En az bir kalem için miktar girilmelidir.')
      return
    }
    setSubmitting(true)
    try {
      await onConvert(lines)
      onClose()
    } catch (e: any) {
      setError(e?.response?.data?.error ?? e?.response?.data?.message ?? 'Dönüşüm başarısız.')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <Modal title={`${order.orderNumber} → ${titleWord} Taslağı`} onClose={onClose} wide>
      <p className="form-hint" style={{ marginTop: 0 }}>
        Kalem başına dönüştürülecek miktarı belirleyin. Stok hareketi bu adımda DEĞİL, oluşan {titleWord}'nin onayında işlenir.
      </p>
      <div style={{ width: '100%', overflowX: 'auto' }}>
        <table className="items-table" style={{ minWidth: '600px' }}>
          <thead>
            <tr>
              <th style={{ width: '40%' }}>ÜRÜN</th>
              <th>SİPARİŞ MİK.</th>
              <th>{kind === 'SALES' ? 'SEVK EDİLEN' : 'ALINAN'}</th>
              <th>KALAN</th>
              <th>{qtyWord.toUpperCase()} MİKTARI</th>
            </tr>
          </thead>
          <tbody>
            {eligible.map((it) => (
              <tr key={it.id}>
                <td>{it.productName ?? `#${it.productId}`}</td>
                <td style={{ textAlign: 'right' }}>{qty(it.quantity)}</td>
                <td style={{ textAlign: 'right' }}>{qty(done(it))}</td>
                <td style={{ textAlign: 'right' }}>{qty(remaining(it))}</td>
                <td>
                  <input
                    type="number"
                    step="0.001"
                    min={0}
                    max={remaining(it)}
                    value={amounts[it.id!] ?? ''}
                    onChange={(e) => setAmounts((p) => ({ ...p, [it.id!]: e.target.value }))}
                    style={{ width: '110px' }}
                  />
                </td>
              </tr>
            ))}
            {eligible.length === 0 && (
              <tr>
                <td colSpan={5} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                  Dönüştürülecek kalan kalem yok.
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>
      {error && (
        <div className="status-badge status-cancelled" style={{ display: 'block', marginTop: '0.75rem', padding: '0.5rem 0.75rem' }}>
          {error}
        </div>
      )}
      <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.5rem', marginTop: '1rem' }}>
        <button type="button" className="btn btn-secondary" onClick={onClose} disabled={submitting}>
          Vazgeç
        </button>
        <button type="button" className="btn btn-primary" onClick={submit} disabled={submitting || eligible.length === 0}>
          {submitting ? 'Oluşturuluyor...' : `${titleWord} Taslağı Oluştur`}
        </button>
      </div>
    </Modal>
  )
}
