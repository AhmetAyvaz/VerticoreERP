import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { Customer, PartyAddress, Product, Supplier, Warehouse } from '../../api/types'
import { isFieldActive, isFieldRequired, useFieldDefinitions } from '../../hooks/useFieldDefinitions'
import { todayLocalDate } from '../../utils/date'

interface Line {
  productId: string
  quantity: string
  unitPrice: string
}

/** bkz. serp-spec.md SS1.7 (Satis) / SS2.6 (Satin Alma) - Irsaliye Olusturma, docs/ui-patterns.md SS5.
 * bkz. serp-spec.md SS0.1/SS1/SS4/SS13 - yalnizca SALES yonu (sales.delivery_notes.form) icin
 * field_definitions kurallari uygulanir; PURCHASE yonunde (purchases.delivery_notes.form) henuz
 * hic tanimli alan olmadigindan hook guvenli varsayilana (hepsi aktif) doner, davranis degismez. */
export function DeliveryNoteFormPage({ direction }: { direction: 'SALES' | 'PURCHASE' }) {
  const screenKey = direction === 'SALES' ? 'sales.delivery_notes.form' : 'purchases.delivery_notes.form'
  const { fields } = useFieldDefinitions(screenKey)
  const [parties, setParties] = useState<(Customer | Supplier)[]>([])
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [products, setProducts] = useState<Product[]>([])
  const [partyId, setPartyId] = useState('')
  const [shippingAddresses, setShippingAddresses] = useState<PartyAddress[]>([])
  const [shippingAddressId, setShippingAddressId] = useState('')
  const [warehouseId, setWarehouseId] = useState('')
  const [deliveryDate, setDeliveryDate] = useState(() => todayLocalDate())
  const [lines, setLines] = useState<Line[]>([{ productId: '', quantity: '1', unitPrice: '0' }])
  const [error, setError] = useState<string | null>(null)
  const [success, setSuccess] = useState(false)

  const partyEndpoint = direction === 'SALES' ? '/api/sales/customers' : '/api/purchases/suppliers'
  const partyType = direction === 'SALES' ? 'CUSTOMER' : 'SUPPLIER'
  const title = direction === 'SALES' ? 'Irsaliye Olustur (Satis)' : 'Gelen Irsaliye Kaydi (Satin Alma)'
  const partyLabel = direction === 'SALES' ? 'Musteri' : 'Tedarikci'

  const partyIdActive = isFieldActive(fields, 'party_id')
  const partyIdRequired = isFieldRequired(fields, 'party_id')
  const warehouseIdActive = isFieldActive(fields, 'warehouse_id')
  const warehouseIdRequired = isFieldRequired(fields, 'warehouse_id')
  const deliveryDateActive = isFieldActive(fields, 'delivery_date')
  const deliveryDateRequired = isFieldRequired(fields, 'delivery_date')
  const productIdActive = isFieldActive(fields, 'product_id')
  const productIdRequired = isFieldRequired(fields, 'product_id')
  const quantityActive = isFieldActive(fields, 'quantity')
  const quantityRequired = isFieldRequired(fields, 'quantity')
  const unitPriceActive = isFieldActive(fields, 'unit_price')
  const unitPriceRequired = isFieldRequired(fields, 'unit_price')
  const shippingAddressIdActive = direction === 'SALES' && isFieldActive(fields, 'shipping_address_id')

  useEffect(() => {
    apiClient.get<(Customer | Supplier)[]>(partyEndpoint).then((res) => setParties(res.data))
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((res) => setWarehouses(res.data))
    apiClient.get<Product[]>('/api/inventory/products').then((res) => setProducts(res.data))
  }, [direction])

  // bkz. PROGRESS.md madde 34 - musteri secildiginde sevkiyat adresi serbest metin degil,
  // o carinin tanimli SHIPPING/BOTH adreslerinden dropdown ile secilir (yalnizca SALES yonu).
  useEffect(() => {
    setShippingAddressId('')
    if (!shippingAddressIdActive || !partyId) {
      setShippingAddresses([])
      return
    }
    apiClient
      .get<PartyAddress[]>('/api/party-addresses', { params: { partyType: 'CUSTOMER', partyId, addressType: 'SHIPPING' } })
      .then((res) => setShippingAddresses(res.data))
  }, [partyId, shippingAddressIdActive])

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
        partyId: partyIdActive ? Number(partyId) : undefined,
        shippingAddressId: shippingAddressIdActive && shippingAddressId ? Number(shippingAddressId) : undefined,
        warehouseId: warehouseIdActive && warehouseId ? Number(warehouseId) : undefined,
        deliveryDate: deliveryDateActive ? deliveryDate : undefined,
        items: lines
          .filter((l) => l.productId)
          .map((l) => ({
            productId: productIdActive ? Number(l.productId) : undefined,
            quantity: quantityActive ? Number(l.quantity) : undefined,
            unitPrice: unitPriceActive ? Number(l.unitPrice) : undefined,
          })),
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
            {partyIdActive && (
              <label>
                {partyLabel}
                {partyIdRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                <select value={partyId} onChange={(e) => setPartyId(e.target.value)} required={partyIdRequired}>
                  <option value="">Seciniz</option>
                  {parties.map((p) => (
                    <option key={p.id} value={p.id}>
                      {p.companyName}
                    </option>
                  ))}
                </select>
              </label>
            )}
            {shippingAddressIdActive && partyId && (
              <label>
                Sevkiyat Adresi
                <select value={shippingAddressId} onChange={(e) => setShippingAddressId(e.target.value)}>
                  <option value="">Seciniz</option>
                  {shippingAddresses.map((a) => (
                    <option key={a.id} value={a.id}>
                      {a.title || a.fullAddress} ({a.city ?? '-'})
                    </option>
                  ))}
                </select>
              </label>
            )}
            {warehouseIdActive && (
              <label>
                Depo{warehouseIdRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                <select value={warehouseId} onChange={(e) => setWarehouseId(e.target.value)} required={warehouseIdRequired}>
                  <option value="">Seciniz</option>
                  {warehouses.map((w) => (
                    <option key={w.id} value={w.id}>
                      {w.warehouseName}
                    </option>
                  ))}
                </select>
              </label>
            )}
            {deliveryDateActive && (
              <label>
                Tarih{deliveryDateRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                <input
                  type="date"
                  value={deliveryDate}
                  onChange={(e) => setDeliveryDate(e.target.value)}
                  required={deliveryDateRequired}
                />
              </label>
            )}
          </div>
          <table className="items-table">
            <thead>
              <tr>
                {productIdActive && <th>Urun{productIdRequired && ' *'}</th>}
                {quantityActive && <th>Miktar{quantityRequired && ' *'}</th>}
                {unitPriceActive && <th>Birim Fiyat{unitPriceRequired && ' *'}</th>}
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
                        onChange={(e) => updateLine(index, { productId: e.target.value })}
                        required={productIdRequired}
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
                      <input
                        type="number"
                        required={quantityRequired}
                        value={line.quantity}
                        onChange={(e) => updateLine(index, { quantity: e.target.value })}
                      />
                    </td>
                  )}
                  {unitPriceActive && (
                    <td>
                      <input
                        type="number"
                        required={unitPriceRequired}
                        value={line.unitPrice}
                        onChange={(e) => updateLine(index, { unitPrice: e.target.value })}
                      />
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
