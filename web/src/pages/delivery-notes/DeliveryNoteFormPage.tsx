import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { Customer, Product, Supplier, Warehouse } from '../../api/types'
import { todayLocalDate } from '../../utils/date'

interface Line {
  productId: string
  quantity: string
  unitPrice: string
}

/** bkz. serp-spec.md SS1.7 (Satis) / SS2.6 (Satin Alma) - Irsaliye Olusturma, docs/ui-patterns.md SS5. */
export function DeliveryNoteFormPage({ direction }: { direction: 'SALES' | 'PURCHASE' }) {
  const [parties, setParties] = useState<(Customer | Supplier)[]>([])
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [products, setProducts] = useState<Product[]>([])
  const [partyId, setPartyId] = useState('')
  const [warehouseId, setWarehouseId] = useState('')
  const [deliveryDate, setDeliveryDate] = useState(() => todayLocalDate())
  const [lines, setLines] = useState<Line[]>([{ productId: '', quantity: '1', unitPrice: '0' }])
  const [error, setError] = useState<string | null>(null)
  const [success, setSuccess] = useState(false)

  const partyEndpoint = direction === 'SALES' ? '/api/sales/customers' : '/api/purchases/suppliers'
  const partyType = direction === 'SALES' ? 'CUSTOMER' : 'SUPPLIER'
  const title = direction === 'SALES' ? 'Irsaliye Olustur (Satis)' : 'Gelen Irsaliye Kaydi (Satin Alma)'
  const partyLabel = direction === 'SALES' ? 'Musteri' : 'Tedarikci'

  useEffect(() => {
    apiClient.get<(Customer | Supplier)[]>(partyEndpoint).then((res) => setParties(res.data))
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((res) => setWarehouses(res.data))
    apiClient.get<Product[]>('/api/inventory/products').then((res) => setProducts(res.data))
  }, [direction])

  const updateLine = (index: number, patch: Partial<Line>) => {
    setLines((prev) => prev.map((l, i) => (i === index ? { ...l, ...patch } : l)))
  }
  const addLine = () => setLines((prev) => [...prev, { productId: '', quantity: '1', unitPrice: '0' }])
  const removeLine = (index: number) => setLines((prev) => prev.filter((_, i) => i !== index))

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    setSuccess(false)
    try {
      await apiClient.post('/api/delivery-notes', {
        direction,
        partyType,
        partyId: Number(partyId),
        warehouseId: warehouseId ? Number(warehouseId) : undefined,
        deliveryDate,
        items: lines
          .filter((l) => l.productId)
          .map((l) => ({ productId: Number(l.productId), quantity: Number(l.quantity), unitPrice: Number(l.unitPrice) })),
      })
      setSuccess(true)
      setLines([{ productId: '', quantity: '1', unitPrice: '0' }])
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Irsaliye kaydedilemedi')
    }
  }

  return (
    <div>
      <h2>{title}</h2>
      <div className="card">
        {error && <p className="form-error">{error}</p>}
        {success && <p className="saved-hint">Irsaliye kaydedildi, stok guncellendi</p>}
        <form onSubmit={onSubmit}>
          <div className="card-field-grid">
            <label>
              {partyLabel}
              <select value={partyId} onChange={(e) => setPartyId(e.target.value)} required>
                <option value="">Seciniz</option>
                {parties.map((p) => (
                  <option key={p.id} value={p.id}>
                    {p.companyName}
                  </option>
                ))}
              </select>
            </label>
            <label>
              Depo
              <select value={warehouseId} onChange={(e) => setWarehouseId(e.target.value)}>
                <option value="">Seciniz</option>
                {warehouses.map((w) => (
                  <option key={w.id} value={w.id}>
                    {w.warehouseName}
                  </option>
                ))}
              </select>
            </label>
            <label>
              Tarih
              <input type="date" value={deliveryDate} onChange={(e) => setDeliveryDate(e.target.value)} required />
            </label>
          </div>
          <table className="items-table">
            <thead>
              <tr>
                <th>Urun</th>
                <th>Miktar</th>
                <th>Birim Fiyat</th>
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
              Irsaliyeyi Kaydet
            </button>
          </div>
        </form>
      </div>
    </div>
  )
}
