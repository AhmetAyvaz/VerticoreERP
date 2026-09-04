import { useEffect, useMemo, useState } from 'react'
import { Plus, Trash2 } from 'lucide-react'
import { apiClient } from '../../api/client'
import type { Customer, Product, StockVoucher, StockVoucherType, Supplier, Warehouse } from '../../api/types'
import { Modal } from '../../components/Modal'
import { SearchableSelect } from '../../components/SearchableSelect'
import { useNotification } from '../../layout/NotificationContext'

/**
 * bkz. PROGRESS madde 137 bölüm 2-3 - Merkezi Stok Fişleri Konsolunun TEK dinamik fiş formu.
 * Fiş türü seçimine göre alanlar değişir (Konsinye / Fire-Zayi-İmha / Depo Transfer /
 * Stok Açılış-Manuel Düzeltme). Dropdown menü YOKTUR; tek `[+ Yeni Fiş Ekle]` butonu bu modalı
 * açar. Sayım Farkı fişleri yalnızca Sayım Panelinden otomatik doğar - burada oluşturulamaz.
 */

type CreatableType = Exclude<StockVoucherType, 'COUNT_DIFF'>

const TYPE_OPTIONS: { value: CreatableType; label: string; hint: string }[] = [
  { value: 'CONSIGNMENT', label: '📦 Konsinye', hint: 'Cari ile konsinye giriş/çıkış - onayda resmi Konsinye İrsaliyesi kesilir' },
  { value: 'SCRAP', label: '⚠️ Fire / Zayi / İmha', hint: 'Stok düşer, maliyet üzerinden zarar/gider yevmiyesi atılır' },
  { value: 'TRANSFER', label: '🔄 Depo Transfer', hint: 'Çıkış deposundan hedef depoya - muhasebe etkisi yok' },
  { value: 'OPENING', label: '🚀 Stok Açılış / Manuel Düzeltme', hint: 'Dönem açılışı veya elle stok düzeltmesi' },
]

const SCRAP_REASONS = [
  { v: 'FIRE', l: 'Fire' },
  { v: 'BOZULMA', l: 'Bozulma' },
  { v: 'SKT_GECTI', l: 'SKT Geçti' },
  { v: 'CALINTI_KAYIP', l: 'Çalıntı / Kayıp' },
  { v: 'RESMI_IMHA', l: 'Resmi İmha' },
]

type Row = { productId: number | ''; quantity: string; vatRate: string; lineNote: string }

const emptyRow: Row = { productId: '', quantity: '', vatRate: '', lineNote: '' }

export function DynamicVoucherModal({
  initial,
  onClose,
  onSaved,
}: {
  initial?: StockVoucher | null
  onClose: () => void
  onSaved: () => void
}) {
  const { showNotification } = useNotification()
  const editing = !!initial?.id

  const [products, setProducts] = useState<Product[]>([])
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [customers, setCustomers] = useState<Customer[]>([])
  const [suppliers, setSuppliers] = useState<Supplier[]>([])
  const [saving, setSaving] = useState(false)

  const [voucherType, setVoucherType] = useState<CreatableType>((initial?.voucherType as CreatableType) ?? 'SCRAP')
  const [voucherDate, setVoucherDate] = useState(initial?.voucherDate ?? new Date().toISOString().slice(0, 10))
  const [direction, setDirection] = useState<'IN' | 'OUT'>((initial?.direction as 'IN' | 'OUT') ?? 'OUT')
  const [warehouseId, setWarehouseId] = useState<number | ''>(initial?.warehouseId ?? '')
  const [sourceWarehouseId, setSourceWarehouseId] = useState<number | ''>(initial?.sourceWarehouseId ?? '')
  const [targetWarehouseId, setTargetWarehouseId] = useState<number | ''>(initial?.targetWarehouseId ?? '')
  const [partyType, setPartyType] = useState<'CUSTOMER' | 'SUPPLIER'>((initial?.partyType as 'CUSTOMER' | 'SUPPLIER') ?? 'CUSTOMER')
  const [partyId, setPartyId] = useState<number | ''>(initial?.partyId ?? '')
  const [reasonCode, setReasonCode] = useState(initial?.reasonCode ?? 'FIRE')
  const [referenceNo, setReferenceNo] = useState(initial?.referenceNo ?? '')
  const [vatAdjustment, setVatAdjustment] = useState(initial?.vatAdjustment ?? true)
  const [notes, setNotes] = useState(initial?.notes ?? '')
  const [rows, setRows] = useState<Row[]>(
    initial?.items?.length
      ? initial.items.map((it) => ({
          productId: it.productId,
          quantity: String(it.quantity ?? ''),
          vatRate: it.vatRate ? String(it.vatRate) : '',
          lineNote: it.lineNote ?? '',
        }))
      : [{ ...emptyRow }],
  )

  useEffect(() => {
    apiClient.get<Product[]>('/api/inventory/products').then((r) => setProducts(r.data))
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((r) => setWarehouses(r.data.filter((w) => w.isActive !== false)))
    apiClient.get<Customer[]>('/api/sales/customers').then((r) => setCustomers(r.data)).catch(() => {})
    apiClient.get<Supplier[]>('/api/purchases/suppliers').then((r) => setSuppliers(r.data)).catch(() => {})
  }, [])

  // Konsinye yön → cari tipi eşlemesi (OUT: malımız müşteride, IN: tedarikçi malı bizde).
  useEffect(() => {
    if (voucherType === 'CONSIGNMENT') {
      setPartyType(direction === 'OUT' ? 'CUSTOMER' : 'SUPPLIER')
    }
  }, [voucherType, direction])

  // SCRAP daima çıkış yönlüdür.
  useEffect(() => {
    if (voucherType === 'SCRAP') setDirection('OUT')
  }, [voucherType])

  const updateRow = (i: number, patch: Partial<Row>) => setRows((prev) => prev.map((r, idx) => (idx === i ? { ...r, ...patch } : r)))
  const addRow = () => setRows((prev) => [...prev, { ...emptyRow }])
  const removeRow = (i: number) => setRows((prev) => (prev.length === 1 ? prev : prev.filter((_, idx) => idx !== i)))

  const parties = partyType === 'CUSTOMER' ? customers : suppliers
  const partyLabel = (p: Customer | Supplier) => {
    const code = partyType === 'CUSTOMER' ? (p as Customer).customerCode : (p as Supplier).supplierCode
    return code ? `${p.companyName} (${code})` : p.companyName
  }

  const showVat = voucherType === 'SCRAP' && vatAdjustment

  const canSubmit = useMemo(() => {
    const linesOk = rows.some((r) => r.productId !== '' && Number(r.quantity) > 0)
    if (!linesOk) return false
    if (voucherType === 'TRANSFER') return sourceWarehouseId !== '' && targetWarehouseId !== '' && sourceWarehouseId !== targetWarehouseId
    if (voucherType === 'CONSIGNMENT') return partyId !== '' && warehouseId !== ''
    return warehouseId !== ''
  }, [rows, voucherType, sourceWarehouseId, targetWarehouseId, partyId, warehouseId])

  const submit = async () => {
    if (!canSubmit) return
    setSaving(true)
    const header: StockVoucher = {
      voucherType,
      voucherDate,
      direction: voucherType === 'TRANSFER' ? 'OUT' : direction,
      warehouseId: voucherType === 'TRANSFER' ? undefined : Number(warehouseId),
      sourceWarehouseId: voucherType === 'TRANSFER' ? Number(sourceWarehouseId) : undefined,
      targetWarehouseId: voucherType === 'TRANSFER' ? Number(targetWarehouseId) : undefined,
      partyType: voucherType === 'CONSIGNMENT' ? partyType : undefined,
      partyId: voucherType === 'CONSIGNMENT' ? Number(partyId) : undefined,
      reasonCode: voucherType === 'SCRAP' ? reasonCode : undefined,
      referenceNo: voucherType === 'SCRAP' ? referenceNo || undefined : undefined,
      vatAdjustment: voucherType === 'SCRAP' ? vatAdjustment : false,
      notes: notes || undefined,
      items: [],
    }
    const items = rows
      .filter((r) => r.productId !== '' && Number(r.quantity) > 0)
      .map((r) => ({
        productId: Number(r.productId),
        quantity: Number(r.quantity),
        vatRate: r.vatRate ? Number(r.vatRate) : undefined,
        lineNote: r.lineNote || undefined,
      }))
    try {
      if (editing) {
        await apiClient.put(`/api/inventory/vouchers/${initial!.id}`, { header, items })
      } else {
        await apiClient.post('/api/inventory/vouchers', { header, items })
      }
      showNotification({ type: 'success', title: 'Kaydedildi', message: 'Stok fişi TASLAK olarak kaydedildi. Konsoldan onaylayarak kesinleştirin.' })
      onSaved()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Fiş kaydedilemedi' })
    } finally {
      setSaving(false)
    }
  }

  return (
    <Modal title={editing ? `Fiş Düzenle · ${initial?.voucherNo ?? ''}` : 'Yeni Stok Fişi'} onClose={onClose} wide>
      <div className="form-grid-3">
        <label>
          Fiş Türü
          <select value={voucherType} onChange={(e) => setVoucherType(e.target.value as CreatableType)} disabled={editing}>
            {TYPE_OPTIONS.map((t) => (
              <option key={t.value} value={t.value}>{t.label}</option>
            ))}
          </select>
        </label>
        <label>
          Fiş Tarihi
          <input type="date" value={voucherDate} onChange={(e) => setVoucherDate(e.target.value)} />
        </label>
        <div style={{ alignSelf: 'end', fontSize: '0.8rem', color: 'var(--color-text-muted)' }}>
          {TYPE_OPTIONS.find((t) => t.value === voucherType)?.hint}
        </div>
      </div>

      {/* A) Konsinye */}
      {voucherType === 'CONSIGNMENT' && (
        <div className="form-grid-3">
          <label>
            İşlem Yönü
            <select value={direction} onChange={(e) => setDirection(e.target.value as 'IN' | 'OUT')}>
              <option value="OUT">Çıkış — Bizim malımız cariye</option>
              <option value="IN">Giriş — Cari malı bize</option>
            </select>
          </label>
          <label>
            İlişkili Cari ({partyType === 'CUSTOMER' ? 'Müşteri' : 'Tedarikçi'})
            <SearchableSelect
              value={partyId}
              onChange={(id) => setPartyId(id)}
              options={parties}
              getId={(p) => p.id ?? 0}
              getLabel={partyLabel}
              placeholder="Cari seç…"
            />
          </label>
          <label>
            Depo
            <select value={warehouseId} onChange={(e) => setWarehouseId(e.target.value ? Number(e.target.value) : '')}>
              <option value="">Seçiniz…</option>
              {warehouses.map((w) => <option key={w.id} value={w.id}>{w.warehouseName}</option>)}
            </select>
          </label>
        </div>
      )}

      {/* B) Fire / Zayi / İmha */}
      {voucherType === 'SCRAP' && (
        <div className="form-grid-3">
          <label>
            Hareket Nedeni
            <select value={reasonCode} onChange={(e) => setReasonCode(e.target.value)}>
              {SCRAP_REASONS.map((r) => <option key={r.v} value={r.v}>{r.l}</option>)}
            </select>
          </label>
          <label>
            Referans Belge No (takdir/imha tutanağı)
            <input value={referenceNo} onChange={(e) => setReferenceNo(e.target.value)} placeholder="Opsiyonel" />
          </label>
          <label>
            Depo
            <select value={warehouseId} onChange={(e) => setWarehouseId(e.target.value ? Number(e.target.value) : '')}>
              <option value="">Seçiniz…</option>
              {warehouses.map((w) => <option key={w.id} value={w.id}>{w.warehouseName}</option>)}
            </select>
          </label>
          <label className="field-checkbox" style={{ gridColumn: '1 / -1' }}>
            <input type="checkbox" checked={vatAdjustment} onChange={(e) => setVatAdjustment(e.target.checked)} />
            KDV Düzeltmesi (KDVK 30/c) — belgeli zayi ise işareti kaldırın. İşaretliyse onayda 391 Hesaplanan
            KDV satırı ürün kartının varsayılan alış KDV oranıyla eklenir.
          </label>
        </div>
      )}

      {/* C) Depo Transfer */}
      {voucherType === 'TRANSFER' && (
        <div className="form-grid-3">
          <label>
            Çıkış Deposu (Kaynak)
            <select value={sourceWarehouseId} onChange={(e) => setSourceWarehouseId(e.target.value ? Number(e.target.value) : '')}>
              <option value="">Seçiniz…</option>
              {warehouses.map((w) => <option key={w.id} value={w.id}>{w.warehouseName}</option>)}
            </select>
          </label>
          <label>
            Hedef Depo
            <select value={targetWarehouseId} onChange={(e) => setTargetWarehouseId(e.target.value ? Number(e.target.value) : '')}>
              <option value="">Seçiniz…</option>
              {warehouses.map((w) => <option key={w.id} value={w.id}>{w.warehouseName}</option>)}
            </select>
          </label>
          {sourceWarehouseId !== '' && sourceWarehouseId === targetWarehouseId && (
            <div className="form-error" style={{ alignSelf: 'end' }}>Kaynak ve hedef depo aynı olamaz.</div>
          )}
        </div>
      )}

      {/* E) Stok Açılış / Manuel Düzeltme */}
      {voucherType === 'OPENING' && (
        <div className="form-grid-3">
          <label>
            İşlem Yönü
            <select value={direction} onChange={(e) => setDirection(e.target.value as 'IN' | 'OUT')}>
              <option value="IN">Giriş — Stok arttır</option>
              <option value="OUT">Çıkış — Stok azalt</option>
            </select>
          </label>
          <label>
            Depo
            <select value={warehouseId} onChange={(e) => setWarehouseId(e.target.value ? Number(e.target.value) : '')}>
              <option value="">Seçiniz…</option>
              {warehouses.map((w) => <option key={w.id} value={w.id}>{w.warehouseName}</option>)}
            </select>
          </label>
        </div>
      )}

      <label style={{ marginTop: 'var(--space-3)' }}>
        Açıklama / Not
        <textarea value={notes} onChange={(e) => setNotes(e.target.value)} rows={2} placeholder="Opsiyonel…" />
      </label>

      <h4 style={{ marginTop: 'var(--space-4)', marginBottom: 'var(--space-2)' }}>Kalemler</h4>
      <table className="items-table">
        <thead>
          <tr>
            <th>Ürün</th>
            <th style={{ width: '120px' }}>Miktar</th>
            {showVat && <th style={{ width: '90px' }}>KDV %</th>}
            <th>Satır Notu</th>
            <th style={{ width: '48px' }} />
          </tr>
        </thead>
        <tbody>
          {rows.map((row, i) => {
            const product = products.find((p) => p.id === row.productId)
            return (
              <tr key={i}>
                <td style={{ minWidth: '16rem' }}>
                  <SearchableSelect
                    value={row.productId}
                    onChange={(id) => updateRow(i, { productId: id })}
                    options={products}
                    getId={(p) => p.id ?? 0}
                    getLabel={(p) => `${p.stockCode ?? ''} — ${p.productName ?? ''}`}
                    placeholder="Ürün…"
                    tableCell
                  />
                </td>
                <td>
                  <input
                    type="number"
                    min="0"
                    step="0.001"
                    value={row.quantity}
                    onChange={(e) => updateRow(i, { quantity: e.target.value })}
                  />
                  {product?.unit ? <span className="form-hint"> {product.unit}</span> : null}
                </td>
                {showVat && (
                  <td>
                    <input
                      type="number"
                      step="1"
                      value={row.vatRate}
                      placeholder={product?.purchaseVatRate ? String(product.purchaseVatRate) : '20'}
                      onChange={(e) => updateRow(i, { vatRate: e.target.value })}
                    />
                  </td>
                )}
                <td>
                  <input value={row.lineNote} onChange={(e) => updateRow(i, { lineNote: e.target.value })} placeholder="Opsiyonel" />
                </td>
                <td>
                  <button type="button" className="btn btn-danger btn-sm" onClick={() => removeRow(i)} disabled={rows.length === 1}>
                    <Trash2 size={14} />
                  </button>
                </td>
              </tr>
            )
          })}
        </tbody>
      </table>
      <div className="card-actions">
        <button type="button" className="btn btn-secondary btn-sm" onClick={addRow}><Plus size={14} /> Satır Ekle</button>
      </div>

      <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 'var(--space-2)', marginTop: 'var(--space-4)' }}>
        <button type="button" className="btn btn-secondary" onClick={onClose} disabled={saving}>İptal</button>
        <button type="button" className="btn btn-primary" onClick={submit} disabled={!canSubmit || saving}>
          {saving ? 'Kaydediliyor…' : editing ? 'Değişiklikleri Kaydet' : 'TASLAK Fiş Oluştur'}
        </button>
      </div>
    </Modal>
  )
}
