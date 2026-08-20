import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { Customer, Invoice, Product, Supplier } from '../../api/types'
import { todayLocalDate } from '../../utils/date'

interface Line {
  productId: string
  quantity: string
  unitPrice: string
  vatRate: string
}

/** bkz. serp-spec.md SS1.13 (Satis Iadesi) / SS2.8 (Satin Alma Iadesi), docs/ui-patterns.md SS5. */
export function ReturnFormPage({ direction }: { direction: 'SALES' | 'PURCHASE' }) {
  const [invoices, setInvoices] = useState<Invoice[]>([])
  const [parties, setParties] = useState<(Customer | Supplier)[]>([])
  const [products, setProducts] = useState<Product[]>([])
  const [originalInvoiceId, setOriginalInvoiceId] = useState('')
  const [reason, setReason] = useState('')
  const [creditNoteDate, setCreditNoteDate] = useState(() => todayLocalDate())
  const [lines, setLines] = useState<Line[]>([{ productId: '', quantity: '1', unitPrice: '0', vatRate: '20' }])
  const [error, setError] = useState<string | null>(null)
  const [success, setSuccess] = useState<{ id: number } | null>(null)

  const invoiceEndpoint = direction === 'SALES' ? '/api/sales/invoices' : '/api/purchases/invoices'
  const partyEndpoint = direction === 'SALES' ? '/api/sales/customers' : '/api/purchases/suppliers'
  const partyType = direction === 'SALES' ? 'CUSTOMER' : 'SUPPLIER'

  useEffect(() => {
    apiClient.get<Invoice[]>(invoiceEndpoint).then((res) => setInvoices(res.data))
    apiClient.get<(Customer | Supplier)[]>(partyEndpoint).then((res) => setParties(res.data))
    apiClient.get<Product[]>('/api/inventory/products').then((res) => setProducts(res.data))
  }, [direction])

  const selectedInvoice = invoices.find((i) => String(i.id) === originalInvoiceId)

  const updateLine = (index: number, patch: Partial<Line>) => {
    setLines((prev) => prev.map((l, i) => (i === index ? { ...l, ...patch } : l)))
  }
  const addLine = () => setLines((prev) => [...prev, { productId: '', quantity: '1', unitPrice: '0', vatRate: '20' }])
  const removeLine = (index: number) => setLines((prev) => prev.filter((_, i) => i !== index))

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    setSuccess(null)
    if (!selectedInvoice) {
      setError('Orijinal fatura seciniz')
      return
    }
    try {
      const res = await apiClient.post('/api/returns', {
        direction,
        originalInvoiceId: Number(originalInvoiceId),
        partyType,
        partyId: direction === 'SALES' ? selectedInvoice.customerId : (selectedInvoice as any).supplierId,
        creditNoteDate,
        reason: reason || undefined,
        items: lines
          .filter((l) => l.productId)
          .map((l) => ({
            productId: Number(l.productId),
            quantity: Number(l.quantity),
            unitPrice: Number(l.unitPrice),
            vatRate: Number(l.vatRate),
          })),
      })
      setSuccess({ id: res.data.id })
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Iade kaydedilemedi')
    }
  }

  const approve = async () => {
    if (!success) return
    setError(null)
    try {
      await apiClient.post(`/api/returns/${success.id}/approve`)
      setSuccess(null)
      setOriginalInvoiceId('')
      setLines([{ productId: '', quantity: '1', unitPrice: '0', vatRate: '20' }])
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Iade onaylanamadi')
    }
  }

  return (
    <div>
      <h2>{direction === 'SALES' ? 'Iade Olustur (Satis)' : 'Iade Olustur (Satin Alma)'}</h2>
      <div className="card">
        {error && <p className="form-error">{error}</p>}
        {success && (
          <div className="card-actions" style={{ marginTop: 0, marginBottom: 'var(--space-4)' }}>
            <p className="saved-hint" style={{ margin: 0 }}>
              Iade taslak olarak kaydedildi (#{success.id}).
            </p>
            <button type="button" className="btn btn-primary btn-sm" onClick={approve}>
              Onayla
            </button>
          </div>
        )}
        <form onSubmit={onSubmit}>
          <div className="card-field-grid">
            <label>
              Orijinal Fatura
              <select value={originalInvoiceId} onChange={(e) => setOriginalInvoiceId(e.target.value)} required>
                <option value="">Seciniz</option>
                {invoices.map((inv) => (
                  <option key={inv.id} value={inv.id}>
                    {inv.invoiceNumber}
                  </option>
                ))}
              </select>
            </label>
            <label>
              Tarih
              <input type="date" value={creditNoteDate} onChange={(e) => setCreditNoteDate(e.target.value)} required />
            </label>
            <label>
              Neden
              <input value={reason} onChange={(e) => setReason(e.target.value)} />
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
              {lines.map((line, index) => (
                <tr key={index}>
                  <td>
                    <select value={line.productId} onChange={(e) => updateLine(index, { productId: e.target.value })}>
                      <option value="">Urun seciniz</option>
                      {products.map((p) => (
                        <option key={p.id} value={p.id}>
                          {p.productName}
                        </option>
                      ))}
                    </select>
                  </td>
                  <td>
                    <input type="number" value={line.quantity} onChange={(e) => updateLine(index, { quantity: e.target.value })} />
                  </td>
                  <td>
                    <input type="number" value={line.unitPrice} onChange={(e) => updateLine(index, { unitPrice: e.target.value })} />
                  </td>
                  <td>
                    <input type="number" value={line.vatRate} onChange={(e) => updateLine(index, { vatRate: e.target.value })} />
                  </td>
                  <td>
                    <button type="button" className="btn btn-danger btn-sm" onClick={() => removeLine(index)}>
                      Sil
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={addLine}>
              + Kalem Ekle
            </button>
          </div>
          <div className="card-actions">
            <button type="submit" className="btn btn-primary">
              Iadeyi Kaydet
            </button>
          </div>
        </form>
      </div>
    </div>
  )
}
