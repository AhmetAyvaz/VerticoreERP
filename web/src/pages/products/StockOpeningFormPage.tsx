import { useEffect, useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Product, Warehouse } from '../../api/types'

interface Line {
  productId: string
  warehouseId: string
  quantity: string
  unitCost: string
}

const emptyLine = (): Line => ({ productId: '', warehouseId: '', quantity: '', unitCost: '0' })

/** bkz. GÖREV bölüm 3.B.1 - Stok Açılış Fişi: ürün kartından elle stok girilemediği için
 * (bkz. ProductForm.tsx "Mevcut Stok" salt-okunur alani) ilk stok girişi bu ekrandan, çoklu
 * kalemli tek seferlik bir fiş olarak yapılır (bkz. StockMovementController#createOpening,
 * yeni StockMovementType.ACILIS). Hizmet tipi ürünler stok tutmadığından ürün seçim listesine
 * dahil edilmez. DeliveryNoteFormPage.tsx'teki kalem (satir) ekleme/silme deseni izlenir. */
export function StockOpeningFormPage() {
  const navigate = useNavigate()
  const [products, setProducts] = useState<Product[]>([])
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [lines, setLines] = useState<Line[]>([emptyLine()])
  const [error, setError] = useState<string | null>(null)
  const [success, setSuccess] = useState(false)

  useEffect(() => {
    apiClient.get<Product[]>('/api/inventory/products').then((res) => setProducts(res.data.filter((p) => p.productType !== 'HIZMET')))
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((res) => setWarehouses(res.data))
  }, [])

  const updateLine = (index: number, patch: Partial<Line>) => {
    setLines((prev) => prev.map((l, i) => (i === index ? { ...l, ...patch } : l)))
  }
  const addLine = () => setLines((prev) => [...prev, emptyLine()])
  const removeLine = (index: number) => setLines((prev) => prev.filter((_, i) => i !== index))

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    setSuccess(false)
    try {
      await apiClient.post('/api/inventory/stock-movements/opening', {
        lines: lines
          .filter((l) => l.productId && l.quantity)
          .map((l) => ({
            productId: Number(l.productId),
            warehouseId: l.warehouseId ? Number(l.warehouseId) : undefined,
            quantity: Number(l.quantity),
            unitCost: l.unitCost ? Number(l.unitCost) : 0,
          })),
      })
      setSuccess(true)
      setLines([emptyLine()])
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Stok acilis fisi kaydedilemedi')
    }
  }

  return (
    <div>
      <h2>Stok Acilis Fisi</h2>
      <p className="form-hint">
        Urun kartindan stok miktari elle degistirilemez; ilk stok girisi (devir) bu fisle yapilir. Kaydedilen her satir
        ayri bir "ACILIS" tipi stok hareketi olusturur.
      </p>
      <form onSubmit={onSubmit} className="card">
        {error && <p className="form-error">{error}</p>}
        {success && <p style={{ color: 'var(--color-success)' }}>Stok acilis fisi kaydedildi.</p>}
        <table className="items-table">
          <thead>
            <tr>
              <th>Urun *</th>
              <th>Depo *</th>
              <th>Miktar *</th>
              <th>Birim Maliyet</th>
              <th></th>
            </tr>
          </thead>
          <tbody>
            {lines.map((line, index) => (
              <tr key={index}>
                <td>
                  <select value={line.productId} onChange={(e) => updateLine(index, { productId: e.target.value })} required>
                    <option value="">Urun seciniz</option>
                    {products.map((p) => (
                      <option key={p.id} value={p.id}>
                        {p.productName} ({p.unit ?? '-'})
                      </option>
                    ))}
                  </select>
                </td>
                <td>
                  <select value={line.warehouseId} onChange={(e) => updateLine(index, { warehouseId: e.target.value })} required>
                    <option value="">Depo seciniz</option>
                    {warehouses.map((w) => (
                      <option key={w.id} value={w.id}>
                        {w.warehouseName}
                      </option>
                    ))}
                  </select>
                </td>
                <td>
                  <input
                    type="number"
                    min="0.001"
                    step="0.001"
                    required
                    value={line.quantity}
                    onChange={(e) => updateLine(index, { quantity: e.target.value })}
                  />
                </td>
                <td>
                  <input type="number" value={line.unitCost} onChange={(e) => updateLine(index, { unitCost: e.target.value })} />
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
            Kaydet
          </button>
          <button type="button" className="btn btn-secondary" onClick={() => navigate('/inventory/products')}>
            Urun Listesine Don
          </button>
        </div>
      </form>
    </div>
  )
}
