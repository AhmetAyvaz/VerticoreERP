import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { Product, Supplier } from '../../api/types'
import { StatusBadge } from '../../components/StatusBadge'
import { todayLocalDate } from '../../utils/date'

interface PurchaseInvoiceItem {
  productId: number
  quantity: number
  unitPrice: number
  vatRate: number
}

interface PurchaseInvoice {
  id?: number
  invoiceNumber?: string
  supplierId?: number
  invoiceDate: string
  status?: string
  grandTotal?: number
  items: PurchaseInvoiceItem[]
}

const emptyItem: PurchaseInvoiceItem = { productId: 0, quantity: 1, unitPrice: 0, vatRate: 20 }

/** bkz. serp-spec.md SS2.3 (Satin Alma Faturasi Giris) ve SS2.4 (Satin Alma Hareketleri), docs/ui-patterns.md SS5. */
export function PurchaseInvoiceFormPage() {
  const [invoices, setInvoices] = useState<PurchaseInvoice[]>([])
  const [suppliers, setSuppliers] = useState<Supplier[]>([])
  const [products, setProducts] = useState<Product[]>([])

  const [supplierId, setSupplierId] = useState<number | ''>('')
  const [items, setItems] = useState<PurchaseInvoiceItem[]>([{ ...emptyItem }])
  const [error, setError] = useState<string | null>(null)

  const loadInvoices = () => {
    apiClient.get<PurchaseInvoice[]>('/api/purchases/invoices').then((res) => setInvoices(res.data))
  }

  useEffect(() => {
    loadInvoices()
    apiClient.get<Supplier[]>('/api/purchases/suppliers').then((res) => setSuppliers(res.data))
    apiClient.get<Product[]>('/api/inventory/products').then((res) => setProducts(res.data))
  }, [])

  const updateItem = (index: number, patch: Partial<PurchaseInvoiceItem>) => {
    setItems((prev) => prev.map((it, i) => (i === index ? { ...it, ...patch } : it)))
  }
  const addItemRow = () => setItems((prev) => [...prev, { ...emptyItem }])
  const removeItemRow = (index: number) => setItems((prev) => prev.filter((_, i) => i !== index))

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    try {
      await apiClient.post('/api/purchases/invoices', {
        supplierId: supplierId || undefined,
        invoiceDate: todayLocalDate(),
        items: items.filter((it) => it.productId),
      })
      setItems([{ ...emptyItem }])
      loadInvoices()
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Fatura olusturulamadi')
    }
  }

  const onApprove = async (id?: number) => {
    if (!id) return
    setError(null)
    try {
      await apiClient.post(`/api/purchases/invoices/${id}/approve`)
      loadInvoices()
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Fatura onaylanamadi')
    }
  }

  return (
    <div>
      <h2>Satin Alma Faturasi</h2>
      <div className="card">
        <form onSubmit={onSubmit}>
          <div className="card-field-grid">
            <label>
              Tedarikci
              <select value={supplierId} onChange={(e) => setSupplierId(e.target.value ? Number(e.target.value) : '')} required>
                <option value="">Seciniz</option>
                {suppliers.map((s) => (
                  <option key={s.id} value={s.id}>
                    {s.companyName}
                  </option>
                ))}
              </select>
            </label>
          </div>

          <table className="items-table">
            <thead>
              <tr>
                <th>Urun</th>
                <th>Miktar</th>
                <th>Birim Fiyat</th>
                <th>KDV %</th>
                <th></th>
              </tr>
            </thead>
            <tbody>
              {items.map((item, index) => (
                <tr key={index}>
                  <td>
                    <select
                      value={item.productId || ''}
                      onChange={(e) => updateItem(index, { productId: Number(e.target.value) })}
                      required
                    >
                      <option value="">Seciniz</option>
                      {products.map((p) => (
                        <option key={p.id} value={p.id}>
                          {p.productName}
                        </option>
                      ))}
                    </select>
                  </td>
                  <td>
                    <input
                      type="number"
                      step="0.001"
                      value={item.quantity}
                      onChange={(e) => updateItem(index, { quantity: Number(e.target.value) })}
                    />
                  </td>
                  <td>
                    <input
                      type="number"
                      step="0.01"
                      value={item.unitPrice}
                      onChange={(e) => updateItem(index, { unitPrice: Number(e.target.value) })}
                    />
                  </td>
                  <td>
                    <input
                      type="number"
                      step="0.01"
                      value={item.vatRate}
                      onChange={(e) => updateItem(index, { vatRate: Number(e.target.value) })}
                    />
                  </td>
                  <td>
                    <button type="button" className="btn btn-danger btn-sm" onClick={() => removeItemRow(index)}>
                      Sil
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={addItemRow}>
              + Kalem Ekle
            </button>
          </div>
          {error && <p className="form-error">{error}</p>}
          <div className="card-actions">
            <button type="submit" className="btn btn-primary">
              Fatura Olustur (DRAFT)
            </button>
          </div>
        </form>
      </div>

      <div className="card">
        <h3 className="card-title">Satin Alma Hareketleri</h3>
        <table>
          <thead>
            <tr>
              <th>No</th>
              <th>Tarih</th>
              <th>Durum</th>
              <th>Genel Toplam</th>
              <th></th>
            </tr>
          </thead>
          <tbody>
            {invoices.map((inv) => (
              <tr key={inv.id}>
                <td>{inv.invoiceNumber}</td>
                <td>{inv.invoiceDate}</td>
                <td>
                  <StatusBadge status={inv.status} />
                </td>
                <td>{inv.grandTotal ?? 0}</td>
                <td>
                  {inv.status === 'DRAFT' && (
                    <button className="btn btn-primary btn-sm" onClick={() => onApprove(inv.id)}>
                      Onayla
                    </button>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  )
}
