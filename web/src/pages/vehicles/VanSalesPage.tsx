import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { Customer, Product, Vehicle } from '../../api/types'
import { getFieldConstraints, isFieldActive, isFieldRequired, useFieldDefinitions } from '../../hooks/useFieldDefinitions'

const SCREEN_KEY = 'sales.van_sales.form'

interface SaleLine {
  productId: string
  quantity: string
  unitPrice: string
  vatRate: string
}

const emptyLine: SaleLine = { productId: '', quantity: '1', unitPrice: '0', vatRate: '20' }

/** bkz. serp-spec.md SS1.11 (Sicak Satis), docs/ui-patterns.md SS5, SS0.1/SS1/SS4/SS13. Web tarafi;
 * mobil (VanSalesScreen) ile ayni uc noktayi paylasir. */
export function VanSalesPage() {
  const { fields } = useFieldDefinitions(SCREEN_KEY)
  const [vehicles, setVehicles] = useState<Vehicle[]>([])
  const [customers, setCustomers] = useState<Customer[]>([])
  const [products, setProducts] = useState<Product[]>([])
  const [vehicleId, setVehicleId] = useState('')
  const [customerId, setCustomerId] = useState('')
  const [lines, setLines] = useState<SaleLine[]>([{ ...emptyLine }])
  const [error, setError] = useState<string | null>(null)
  const [success, setSuccess] = useState<string | null>(null)

  const vehicleIdActive = isFieldActive(fields, 'vehicle_id')
  const vehicleIdRequired = isFieldRequired(fields, 'vehicle_id')
  const customerIdActive = isFieldActive(fields, 'customer_id')
  const customerIdRequired = isFieldRequired(fields, 'customer_id')
  const productIdActive = isFieldActive(fields, 'product_id')
  const quantityActive = isFieldActive(fields, 'quantity')
  const unitPriceActive = isFieldActive(fields, 'unit_price')
  const vatRateActive = isFieldActive(fields, 'vat_rate')
  const vatRateConstraints = getFieldConstraints(fields, 'vat_rate')

  useEffect(() => {
    apiClient.get<Vehicle[]>('/api/sales/vehicles').then((res) => setVehicles(res.data))
    apiClient.get<Customer[]>('/api/sales/customers').then((res) => setCustomers(res.data))
    apiClient.get<Product[]>('/api/inventory/products').then((res) => setProducts(res.data))
  }, [])

  const updateLine = (index: number, patch: Partial<SaleLine>) => {
    setLines((prev) => prev.map((l, i) => (i === index ? { ...l, ...patch } : l)))
  }
  const addLine = () => setLines((prev) => [...prev, { ...emptyLine }])
  const removeLine = (index: number) => setLines((prev) => prev.filter((_, i) => i !== index))

  const total = lines.reduce(
    (sum, l) => sum + Number(l.quantity) * Number(l.unitPrice) * (1 + Number(l.vatRate) / 100),
    0,
  )

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    setSuccess(null)
    try {
      const res = await apiClient.post('/api/sales/van-sales', {
        vehicleId: vehicleIdActive ? Number(vehicleId) : undefined,
        customerId: customerIdActive ? Number(customerId) : undefined,
        lines: lines
          .filter((l) => l.productId)
          .map((l) => ({
            productId: productIdActive ? Number(l.productId) : undefined,
            quantity: quantityActive ? Number(l.quantity) : undefined,
            unitPrice: unitPriceActive ? Number(l.unitPrice) : undefined,
            vatRate: vatRateActive ? Number(l.vatRate) : undefined,
          })),
      })
      setSuccess(`Satis kaydedildi: ${res.data.invoiceNumber ?? res.data.deliveryNoteNumber ?? res.data.id}`)
      setLines([{ ...emptyLine }])
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Satis kaydedilemedi')
    }
  }

  return (
    <div>
      <h2>Sicak Satis</h2>
      <div className="card">
        {error && <p className="form-error">{error}</p>}
        {success && <p className="saved-hint">{success}</p>}
        <form onSubmit={onSubmit}>
        <div className="card-field-grid">
          {vehicleIdActive && (
            <label>
              Arac{vehicleIdRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
              <select value={vehicleId} onChange={(e) => setVehicleId(e.target.value)} required={vehicleIdRequired}>
                <option value="">Seciniz</option>
                {vehicles.map((v) => (
                  <option key={v.id} value={v.id}>
                    {v.plateNumber}
                  </option>
                ))}
              </select>
            </label>
          )}
          {customerIdActive && (
            <label>
              Musteri{customerIdRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
              <select value={customerId} onChange={(e) => setCustomerId(e.target.value)} required={customerIdRequired}>
                <option value="">Seciniz</option>
                {customers.map((c) => (
                  <option key={c.id} value={c.id}>
                    {c.companyName}
                  </option>
                ))}
              </select>
            </label>
          )}
        </div>
        <table className="items-table">
          <thead>
            <tr>
              {productIdActive && <th>Urun</th>}
              {quantityActive && <th>Miktar</th>}
              {unitPriceActive && <th>Fiyat</th>}
              {vatRateActive && <th>KDV %</th>}
              <th></th>
            </tr>
          </thead>
          <tbody>
            {lines.map((line, index) => (
              <tr key={index}>
                {productIdActive && (
                  <td>
                    <select
                      value={line.productId}
                      onChange={(e) => {
                        const product = products.find((p) => p.id === Number(e.target.value))
                        updateLine(index, {
                          productId: e.target.value,
                          unitPrice: String(product?.salesPrice ?? 0),
                          vatRate: String(product?.salesVatRate ?? 20),
                        })
                      }}
                    >
                      <option value="">Urun seciniz</option>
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
                    <input type="number" value={line.quantity} onChange={(e) => updateLine(index, { quantity: e.target.value })} />
                  </td>
                )}
                {unitPriceActive && (
                  <td>
                    <input type="number" value={line.unitPrice} onChange={(e) => updateLine(index, { unitPrice: e.target.value })} />
                  </td>
                )}
                {vatRateActive && (
                  <td>
                    {vatRateConstraints.dropdownOptions ? (
                      <select value={line.vatRate} onChange={(e) => updateLine(index, { vatRate: e.target.value })}>
                        {vatRateConstraints.dropdownOptions.map((o) => (
                          <option key={o} value={o}>
                            %{o}
                          </option>
                        ))}
                      </select>
                    ) : (
                      <input type="number" value={line.vatRate} onChange={(e) => updateLine(index, { vatRate: e.target.value })} />
                    )}
                  </td>
                )}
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
        <p>Toplam (KDV dahil): {total.toFixed(2)}</p>
        <div className="card-actions">
          <button type="submit" className="btn btn-primary">
            Satisi Kaydet
          </button>
        </div>
        </form>
      </div>
    </div>
  )
}
