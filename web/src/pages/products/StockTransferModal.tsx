import { useEffect, useState } from 'react'
import { Plus, Trash2 } from 'lucide-react'
import { apiClient } from '../../api/client'
import type { Product, StockTransfer, StockTransferItem, Warehouse } from '../../api/types'
import { useNotification } from '../../layout/NotificationContext'

/**
 * bkz. "DEPO TRANSFER FİŞİ MİMARİSİ VE STOK BUTONLARI UI STANDARTLAŞTIRMASI" master promptu
 * bölüm 2 ("Transfer Builder") ve bölüm 3 (6 katı iş kuralı). Backend tarafı (Kural 2 - eksi
 * stok, Kural 4 - atomiklik, Kural 5 - maliyet eşitliği) {@link StockTransferService}'te
 * uygulanır; burada YALNIZCA "hemen fark edilsin" diye ucuz olan 2 kural (Kural 1 - aynı depo,
 * Kural 3 - pozitif miktar) frontend'de de canlı önceden doğrulanır - form yine de nihai
 * kararı backend'e bırakır (bkz. onSubmit, hata mesajı backend'den olduğu gibi gösterilir).
 */
type Row = { productId: number | ''; quantity: number | ''; unitCost: number | ''; availableStock: number | null }

const emptyRow: Row = { productId: '', quantity: '', unitCost: '', availableStock: null }

export function StockTransferModal({
  products,
  onClose,
  onSaved,
}: {
  products: Product[]
  onClose: () => void
  onSaved: () => void
}) {
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [sourceWarehouseId, setSourceWarehouseId] = useState<number | ''>('')
  const [targetWarehouseId, setTargetWarehouseId] = useState<number | ''>('')
  const [transferDate, setTransferDate] = useState(() => new Date().toISOString().slice(0, 16))
  const [notes, setNotes] = useState('')
  const [rows, setRows] = useState<Row[]>([{ ...emptyRow }])
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const { showNotification } = useNotification()

  useEffect(() => {
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((res) => setWarehouses(res.data.filter((w) => w.isActive !== false)))
  }, [])

  // Kural 2 - "Mevcut Stok" rozeti: Çıkış Deposu VEYA satırdaki ürün değişince o kombinasyon
  // için canlı bakiye yeniden okunur.
  useEffect(() => {
    if (!sourceWarehouseId) {
      setRows((prev) => prev.map((r) => ({ ...r, availableStock: null })))
      return
    }
    rows.forEach((row, index) => {
      if (!row.productId) return
      apiClient
        .get<number>('/api/inventory/stock-transfers/warehouse-balance', { params: { warehouseId: sourceWarehouseId, productId: row.productId } })
        .then((res) => setRows((prev) => prev.map((r, i) => (i === index ? { ...r, availableStock: res.data } : r))))
    })
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [sourceWarehouseId, rows.map((r) => r.productId).join(',')])

  const sameWarehouse = sourceWarehouseId !== '' && targetWarehouseId !== '' && sourceWarehouseId === targetWarehouseId

  const updateRow = (index: number, patch: Partial<Row>) => setRows((prev) => prev.map((r, i) => (i === index ? { ...r, ...patch } : r)))

  const onProductChange = (index: number, productId: number) => {
    const product = products.find((p) => p.id === productId)
    updateRow(index, { productId, unitCost: product?.purchasePrice ?? 0, availableStock: null })
  }

  const addRow = () => setRows((prev) => [...prev, { ...emptyRow }])
  const removeRow = (index: number) => setRows((prev) => prev.filter((_, i) => i !== index))

  const canSubmit =
    !sameWarehouse &&
    sourceWarehouseId !== '' &&
    targetWarehouseId !== '' &&
    rows.length > 0 &&
    rows.every((r) => r.productId !== '' && Number(r.quantity) > 0)

  const onSubmit = async () => {
    if (!canSubmit) return
    setSaving(true)
    setError(null)
    try {
      const payload: StockTransfer = {
        transferDate: new Date(transferDate).toISOString(),
        sourceWarehouseId: Number(sourceWarehouseId),
        targetWarehouseId: Number(targetWarehouseId),
        notes: notes || undefined,
        items: rows.map(
          (r): StockTransferItem => ({
            productId: Number(r.productId),
            quantity: Number(r.quantity),
            unitCost: r.unitCost === '' ? undefined : Number(r.unitCost),
          }),
        ),
      }
      const res = await apiClient.post<StockTransfer>('/api/inventory/stock-transfers', payload)
      // bkz. "GLOBAL NOTIFICATION & TOAST POPUP SYSTEM ARCHITECTURE" master promptu bölüm 4 -
      // showNotification()'ın ilk gerçek tüketicisi (aynı görev, aynı commit).
      showNotification({
        type: 'success',
        title: 'Transfer Fişi Kaydedildi',
        message: `${res.data.transferNumber} numaralı transfer fişi başarıyla oluşturuldu.`,
      })
      onSaved()
    } catch (e) {
      const message = (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? 'Transfer kaydedilemedi.'
      setError(message)
      showNotification({ type: 'error', title: 'Transfer Fişi Kaydedilemedi', message })
    } finally {
      setSaving(false)
    }
  }

  return (
    <div>
      {error && (
        <div className="form-error" style={{ marginBottom: 'var(--space-3)' }}>
          {error}
        </div>
      )}
      <div className="form-grid-2">
        <label>
          Evrak No
          <input type="text" value="Kaydedince otomatik atanır (TRF-...)" disabled />
        </label>
        <label>
          Transfer Tarihi
          <input type="datetime-local" value={transferDate} onChange={(e) => setTransferDate(e.target.value)} required />
        </label>
        <label>
          Çıkış Deposu (Kaynak)
          <select value={sourceWarehouseId} onChange={(e) => setSourceWarehouseId(e.target.value ? Number(e.target.value) : '')} required>
            <option value="">Seçiniz...</option>
            {warehouses.map((w) => (
              <option key={w.id} value={w.id}>
                {w.warehouseName}
              </option>
            ))}
          </select>
        </label>
        <label>
          Giriş Deposu (Hedef)
          <select value={targetWarehouseId} onChange={(e) => setTargetWarehouseId(e.target.value ? Number(e.target.value) : '')} required>
            <option value="">Seçiniz...</option>
            {warehouses.map((w) => (
              <option key={w.id} value={w.id}>
                {w.warehouseName}
              </option>
            ))}
          </select>
        </label>
      </div>
      {sameWarehouse && (
        // Kural 1 - Aynı Depo Engeli: canlı uyarı.
        <div className="form-error" style={{ marginTop: 'var(--space-2)' }}>
          Çıkış Deposu ile Giriş Deposu aynı olamaz.
        </div>
      )}
      <label style={{ marginTop: 'var(--space-3)' }}>
        Açıklama / Not
        <textarea value={notes} onChange={(e) => setNotes(e.target.value)} rows={2} placeholder="Opsiyonel..." />
      </label>

      <h4 style={{ marginTop: 'var(--space-4)', marginBottom: 'var(--space-2)' }}>Kalemler</h4>
      <table className="items-table">
        <thead>
          <tr>
            <th>Ürün</th>
            <th style={{ width: '140px' }}>Mevcut Stok</th>
            <th style={{ width: '120px' }}>Transfer Miktarı</th>
            <th style={{ width: '90px' }}>Birim</th>
            <th style={{ width: '130px' }}>Birim Maliyet</th>
            <th style={{ width: '50px' }} />
          </tr>
        </thead>
        <tbody>
          {rows.map((row, index) => {
            const product = products.find((p) => p.id === row.productId)
            const overStock = row.availableStock != null && Number(row.quantity) > row.availableStock
            return (
              <tr key={index}>
                <td>
                  <select value={row.productId} onChange={(e) => onProductChange(index, Number(e.target.value))} required>
                    <option value="">Ürün seç...</option>
                    {products.map((p) => (
                      <option key={p.id} value={p.id}>
                        {p.stockCode} - {p.productName}
                      </option>
                    ))}
                  </select>
                </td>
                <td>
                  {row.availableStock != null ? (
                    <span style={{ color: overStock ? 'var(--color-danger)' : 'var(--color-text-muted)', fontWeight: overStock ? 600 : 400 }}>
                      Mevcut: {row.availableStock} {product?.unit ?? ''}
                    </span>
                  ) : (
                    '-'
                  )}
                </td>
                <td>
                  <input
                    type="number"
                    min="0"
                    step="0.001"
                    value={row.quantity}
                    onChange={(e) => updateRow(index, { quantity: e.target.value === '' ? '' : Number(e.target.value) })}
                    required
                  />
                </td>
                <td>{product?.unit ?? '-'}</td>
                <td>
                  <input type="number" step="0.01" value={row.unitCost} disabled />
                </td>
                <td>
                  <button type="button" className="btn btn-danger btn-sm" onClick={() => removeRow(index)} disabled={rows.length === 1}>
                    <Trash2 size={14} />
                  </button>
                </td>
              </tr>
            )
          })}
        </tbody>
      </table>
      <div className="card-actions">
        <button type="button" className="btn btn-secondary" onClick={addRow}>
          <Plus size={14} /> Satır Ekle
        </button>
      </div>

      <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 'var(--space-2)', marginTop: 'var(--space-4)' }}>
        <button type="button" className="btn btn-secondary" onClick={onClose} disabled={saving}>
          İptal
        </button>
        <button type="button" className="btn btn-primary" onClick={onSubmit} disabled={!canSubmit || saving}>
          {saving ? 'Kaydediliyor...' : 'Transfer Fişini Kaydet'}
        </button>
      </div>
    </div>
  )
}
