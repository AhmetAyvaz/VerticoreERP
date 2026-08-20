import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { Product, Supplier } from '../../api/types'
import { isFieldActive, isFieldRequired, useFieldDefinitions } from '../../hooks/useFieldDefinitions'
import { todayLocalDate } from '../../utils/date'

const SCREEN_KEY = 'purchases.invoices.form'

interface PurchaseInvoiceItem {
  productId: number
  quantity: number
  unitPrice: number
  vatRate: number
}

const emptyItem: PurchaseInvoiceItem = { productId: 0, quantity: 1, unitPrice: 0, vatRate: 20 }

/** bkz. serp-spec.md SS2.3 (Satin Alma Faturasi Giris), docs/ui-patterns.md SS5, SS0.1/SS1/SS4/SS13.
 * Bu ekranin altindaki "Satin Alma Hareketleri" gomulu dokum kaldirildi (bkz. docs/ui-patterns.md) -
 * tam ozellikli hali ayri ekranda (PurchaseTransactionsPage) var. Onayla aksiyonu ayni mantikla o
 * ekrana tasindi. */
export function PurchaseInvoiceFormPage() {
  const { fields } = useFieldDefinitions(SCREEN_KEY)
  const [suppliers, setSuppliers] = useState<Supplier[]>([])
  const [products, setProducts] = useState<Product[]>([])

  const [supplierId, setSupplierId] = useState<number | ''>('')
  const [items, setItems] = useState<PurchaseInvoiceItem[]>([{ ...emptyItem }])
  const [error, setError] = useState<string | null>(null)

  const supplierIdActive = isFieldActive(fields, 'supplier_id')
  const supplierIdRequired = isFieldRequired(fields, 'supplier_id')
  const productIdActive = isFieldActive(fields, 'product_id')
  const productIdRequired = isFieldRequired(fields, 'product_id')
  const quantityActive = isFieldActive(fields, 'quantity')
  const quantityRequired = isFieldRequired(fields, 'quantity')
  const unitPriceActive = isFieldActive(fields, 'unit_price')
  const unitPriceRequired = isFieldRequired(fields, 'unit_price')
  const vatRateActive = isFieldActive(fields, 'vat_rate')

  useEffect(() => {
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
        supplierId: supplierIdActive ? supplierId || undefined : undefined,
        invoiceDate: todayLocalDate(),
        items: items.filter((it) => it.productId),
      })
      setItems([{ ...emptyItem }])
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Fatura olusturulamadi')
    }
  }

  return (
    <div>
      <h2>Satin Alma Faturasi</h2>
      <div className="card">
        <form onSubmit={onSubmit}>
          <div className="card-field-grid">
            {supplierIdActive && (
              <label>
                Tedarikci{supplierIdRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                <select
                  value={supplierId}
                  onChange={(e) => setSupplierId(e.target.value ? Number(e.target.value) : '')}
                  required={supplierIdRequired}
                >
                  <option value="">Seciniz</option>
                  {suppliers.map((s) => (
                    <option key={s.id} value={s.id}>
                      {s.companyName}
                    </option>
                  ))}
                </select>
              </label>
            )}
          </div>

          <table className="items-table">
            <thead>
              <tr>
                {productIdActive && <th>Urun{productIdRequired && ' *'}</th>}
                {quantityActive && <th>Miktar{quantityRequired && ' *'}</th>}
                {unitPriceActive && <th>Birim Fiyat{unitPriceRequired && ' *'}</th>}
                {vatRateActive && <th>KDV %</th>}
                <th></th>
              </tr>
            </thead>
            <tbody>
              {items.map((item, index) => (
                <tr key={index}>
                  {productIdActive && (
                    <td>
                      <select
                        value={item.productId || ''}
                        onChange={(e) => updateItem(index, { productId: Number(e.target.value) })}
                        required={productIdRequired}
                      >
                        <option value="">Seciniz</option>
                        {products.map((p) => (
                          <option key={p.id} value={p.id}>
                            {p.productName}
                          </option>
                        ))}
                      </select>
                    </td>
                  )}
                  {quantityActive && (
                    <td>
                      <input
                        type="number"
                        step="0.001"
                        required={quantityRequired}
                        value={item.quantity}
                        onChange={(e) => updateItem(index, { quantity: Number(e.target.value) })}
                      />
                    </td>
                  )}
                  {unitPriceActive && (
                    <td>
                      <input
                        type="number"
                        step="0.01"
                        required={unitPriceRequired}
                        value={item.unitPrice}
                        onChange={(e) => updateItem(index, { unitPrice: Number(e.target.value) })}
                      />
                    </td>
                  )}
                  {vatRateActive && (
                    <td>
                      <input
                        type="number"
                        step="0.01"
                        value={item.vatRate}
                        onChange={(e) => updateItem(index, { vatRate: Number(e.target.value) })}
                      />
                    </td>
                  )}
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
    </div>
  )
}
