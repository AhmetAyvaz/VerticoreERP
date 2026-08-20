import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { Customer, Invoice, InvoiceItem, Product } from '../../api/types'
import { StatusBadge } from '../../components/StatusBadge'
import { todayLocalDate } from '../../utils/date'

const emptyItem: InvoiceItem = { productId: 0, quantity: 1, unitPrice: 0, vatRate: 20 }

/** bkz. serp-spec.md SS1.3 (Satis Faturasi Olusturma) ve SS1.5 (Satis Hareketleri), docs/ui-patterns.md SS5. */
export function SalesInvoiceFormPage() {
  const [invoices, setInvoices] = useState<Invoice[]>([])
  const [customers, setCustomers] = useState<Customer[]>([])
  const [products, setProducts] = useState<Product[]>([])

  const [customerId, setCustomerId] = useState<number | ''>('')
  const [paymentType, setPaymentType] = useState<'CASH' | 'CREDIT'>('CREDIT')
  const [items, setItems] = useState<InvoiceItem[]>([{ ...emptyItem }])
  const [error, setError] = useState<string | null>(null)

  const loadInvoices = () => {
    apiClient.get<Invoice[]>('/api/sales/invoices').then((res) => setInvoices(res.data))
  }

  useEffect(() => {
    loadInvoices()
    apiClient.get<Customer[]>('/api/sales/customers').then((res) => setCustomers(res.data))
    apiClient.get<Product[]>('/api/inventory/products').then((res) => setProducts(res.data))
  }, [])

  const updateItem = (index: number, patch: Partial<InvoiceItem>) => {
    setItems((prev) => prev.map((it, i) => (i === index ? { ...it, ...patch } : it)))
  }

  const addItemRow = () => setItems((prev) => [...prev, { ...emptyItem }])
  const removeItemRow = (index: number) => setItems((prev) => prev.filter((_, i) => i !== index))

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    try {
      await apiClient.post('/api/sales/invoices', {
        customerId: customerId || undefined,
        invoiceDate: todayLocalDate(),
        paymentType,
        source: 'STANDARD',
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
      await apiClient.post(`/api/sales/invoices/${id}/approve`)
      loadInvoices()
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Fatura onaylanamadi')
    }
  }

  return (
    <div>
      <h2>Satis Faturasi</h2>
      <div className="card">
        <form onSubmit={onSubmit}>
          <div className="card-field-grid">
            <label>
              Musteri
              <select value={customerId} onChange={(e) => setCustomerId(e.target.value ? Number(e.target.value) : '')} required>
                <option value="">Seciniz</option>
                {customers.map((c) => (
                  <option key={c.id} value={c.id}>
                    {c.companyName}
                  </option>
                ))}
              </select>
            </label>
            <label>
              Odeme Tipi
              <select value={paymentType} onChange={(e) => setPaymentType(e.target.value as 'CASH' | 'CREDIT')}>
                <option value="CREDIT">Vadeli</option>
                <option value="CASH">Pesin</option>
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
        <h3 className="card-title">Satis Hareketleri</h3>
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
