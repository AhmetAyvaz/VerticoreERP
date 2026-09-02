import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { Product, ProductType, Warehouse } from '../../api/types'
import { FormPageHeader } from '../../components/FormPageHeader'
import { useNotification } from '../../layout/NotificationContext'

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
  const [products, setProducts] = useState<Product[]>([])
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [lines, setLines] = useState<Line[]>([emptyLine()])
  const { showNotification } = useNotification()

  useEffect(() => {
    // bkz. PROGRESS madde 125 bölüm 1 - "Hizmet" (is_service) tipli ürünler stok tutmadığından
    // açılış fişi ürün listesine dahil edilmez (eski sabit 'HIZMET' kontrolü yerine dinamik bayrak).
    Promise.all([
      apiClient.get<Product[]>('/api/inventory/products'),
      apiClient.get<ProductType[]>('/api/inventory/product-types').catch(() => ({ data: [] as ProductType[] })),
    ]).then(([prodRes, typeRes]) => {
      const serviceCodes = new Set(typeRes.data.filter((t) => t.isService).map((t) => t.code))
      const fallback = serviceCodes.size === 0
      setProducts(
        prodRes.data.filter((p) => (fallback ? p.productType !== 'HIZMET' : !serviceCodes.has(p.productType ?? ''))),
      )
    })
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((res) => setWarehouses(res.data))
  }, [])

  const updateLine = (index: number, patch: Partial<Line>) => {
    setLines((prev) => prev.map((l, i) => (i === index ? { ...l, ...patch } : l)))
  }
  const addLine = () => setLines((prev) => [...prev, emptyLine()])
  const removeLine = (index: number) => setLines((prev) => prev.filter((_, i) => i !== index))

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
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
      showNotification({ type: 'success', title: 'Stok Açılış Fişi Kaydedildi', message: 'Stok açılış fişi başarıyla kaydedildi.' })
      setLines([emptyLine()])
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Stok Açılış Fişi Kaydedilemedi', message: err.response?.data?.message ?? 'Stok acilis fisi kaydedilemedi' })
    }
  }

  return (
    <div className="form-page">
      <FormPageHeader backRoute="/inventory/products" backLabel="Stok Listesine Dön" title="Stok Açılış Fişi" formId="stock-opening-form" />
      <div className="form-page-body">
        <p className="form-hint">
          Ürün kartından stok miktarı elle değiştirilemez; ilk stok girişi (devir) bu fişle yapılır. Kaydedilen her satır
          ayrı bir "AÇILIŞ" tipi stok hareketi oluşturur.
        </p>
        <form id="stock-opening-form" onSubmit={onSubmit} className="card">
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
        </form>
      </div>
    </div>
  )
}
