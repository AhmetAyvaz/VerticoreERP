import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { Customer, InvoiceItem, PartyAddress, Product } from '../../api/types'
import { getFieldConstraints, isFieldActive, isFieldRequired, useFieldDefinitions } from '../../hooks/useFieldDefinitions'
import { todayLocalDate } from '../../utils/date'

const SCREEN_KEY = 'sales.invoices.form'
const emptyItem: InvoiceItem = { productId: 0, quantity: 1, unitPrice: 0, vatRate: 20 }

const INVOICE_PROFILE_LABELS: Record<string, string> = {
  TEMEL_FATURA: 'Temel Fatura',
  TICARI_FATURA: 'Ticari Fatura',
}
const INVOICE_TYPE_LABELS: Record<string, string> = {
  SATIS: 'Satis',
  IADE: 'Iade',
  TEVKIFAT: 'Tevkifat',
  ISTISNA: 'Istisna',
}

/** bkz. serp-spec.md SS1.3 (Satis Faturasi Olusturma), docs/ui-patterns.md SS5. Bu ekranin altindaki
 * "Satis Hareketleri" gomulu dokum kaldirildi (bkz. docs/ui-patterns.md) - tam ozellikli hali ayri
 * ekranda (SalesTransactionsPage) var. Onayla aksiyonu ayni mantikla o ekrana tasindi.
 * bkz. serp-spec.md SS0.1/SS1/SS4/SS13 - field_definitions kurallari (Tasiyici Firma/Surucu Adi/
 * Arac Plakasi, Fatura Senaryosu/Tipi, Irsaliye/Siparis/Sozlesme No header'da, Iskonto 1/Iskonto 2/
 * Tevkifat kalemde) useFieldDefinitions ile uygulanir. bkz. V11 - "Nihai Tuketici" isaretlenirse
 * musteri secimi atlanir, backend SALES_DEFAULT_RETAIL_TCKN/POS_DEFAULT_CUSTOMER_ID ile cozer. */
export function SalesInvoiceFormPage() {
  const { fields } = useFieldDefinitions(SCREEN_KEY)
  const [customers, setCustomers] = useState<Customer[]>([])
  const [products, setProducts] = useState<Product[]>([])

  const [customerId, setCustomerId] = useState<number | ''>('')
  const [retailCustomer, setRetailCustomer] = useState(false)
  const [billingAddresses, setBillingAddresses] = useState<PartyAddress[]>([])
  const [billingAddressId, setBillingAddressId] = useState<number | ''>('')
  const [paymentType, setPaymentType] = useState<'CASH' | 'CREDIT'>('CREDIT')
  const [carrierCompany, setCarrierCompany] = useState('')
  const [driverName, setDriverName] = useState('')
  const [vehiclePlate, setVehiclePlate] = useState('')
  const [invoiceProfile, setInvoiceProfile] = useState('')
  const [invoiceType, setInvoiceType] = useState('')
  const [waybillNumber, setWaybillNumber] = useState('')
  const [orderNumber, setOrderNumber] = useState('')
  const [contractNumber, setContractNumber] = useState('')
  const [items, setItems] = useState<InvoiceItem[]>([{ ...emptyItem }])
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    apiClient.get<Customer[]>('/api/sales/customers').then((res) => setCustomers(res.data))
    apiClient.get<Product[]>('/api/inventory/products').then((res) => setProducts(res.data))
  }, [])

  // bkz. PROGRESS.md madde 34 - musteri secildiginde adres serbest metin degil, o
  // carinin tanimli BILLING/BOTH adreslerinden dropdown ile secilir.
  useEffect(() => {
    setBillingAddressId('')
    if (!customerId) {
      setBillingAddresses([])
      return
    }
    apiClient
      .get<PartyAddress[]>('/api/party-addresses', { params: { partyType: 'CUSTOMER', partyId: customerId, addressType: 'BILLING' } })
      .then((res) => setBillingAddresses(res.data))
  }, [customerId])

  const customerIdActive = isFieldActive(fields, 'customer_id')
  const customerIdRequired = isFieldRequired(fields, 'customer_id')
  const paymentTypeActive = isFieldActive(fields, 'payment_type')
  const carrierActive = isFieldActive(fields, 'tasiyici_firma')
  const driverActive = isFieldActive(fields, 'surucu_adi')
  const plateActive = isFieldActive(fields, 'arac_plakasi')
  const productIdActive = isFieldActive(fields, 'product_id')
  const productIdRequired = isFieldRequired(fields, 'product_id')
  const quantityActive = isFieldActive(fields, 'quantity')
  const quantityRequired = isFieldRequired(fields, 'quantity')
  const unitPriceActive = isFieldActive(fields, 'unit_price')
  const unitPriceRequired = isFieldRequired(fields, 'unit_price')
  const vatRateActive = isFieldActive(fields, 'vat_rate')
  const vatRateConstraints = getFieldConstraints(fields, 'vat_rate')
  const billingAddressIdActive = isFieldActive(fields, 'billing_address_id')
  const discount1Active = isFieldActive(fields, 'iskonto_1')
  const discount1Required = isFieldRequired(fields, 'iskonto_1')
  const discount1Constraints = getFieldConstraints(fields, 'iskonto_1')
  const discount2Active = isFieldActive(fields, 'iskonto_2')
  const withholdingActive = isFieldActive(fields, 'tevkifat')
  const invoiceProfileActive = isFieldActive(fields, 'invoice_profile')
  const invoiceProfileRequired = isFieldRequired(fields, 'invoice_profile')
  const invoiceProfileConstraints = getFieldConstraints(fields, 'invoice_profile')
  const invoiceTypeActive = isFieldActive(fields, 'invoice_type')
  const invoiceTypeRequired = isFieldRequired(fields, 'invoice_type')
  const invoiceTypeConstraints = getFieldConstraints(fields, 'invoice_type')
  const waybillActive = isFieldActive(fields, 'waybill_number')
  const orderNumberActive = isFieldActive(fields, 'order_number')
  const contractNumberActive = isFieldActive(fields, 'contract_number')

  const updateItem = (index: number, patch: Partial<InvoiceItem>) => {
    setItems((prev) => prev.map((it, i) => (i === index ? { ...it, ...patch } : it)))
  }

  const addItemRow = () => setItems((prev) => [...prev, { ...emptyItem }])
  const removeItemRow = (index: number) => setItems((prev) => prev.filter((_, i) => i !== index))

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    if (invoiceProfileActive && invoiceProfileRequired && !invoiceProfile) {
      setError('Fatura Senaryosu alani zorunludur')
      return
    }
    if (invoiceTypeActive && invoiceTypeRequired && !invoiceType) {
      setError('Fatura Tipi alani zorunludur')
      return
    }
    try {
      await apiClient.post('/api/sales/invoices', {
        customerId: customerIdActive && !retailCustomer ? customerId || undefined : undefined,
        retailCustomer: retailCustomer || undefined,
        billingAddressId: billingAddressIdActive ? billingAddressId || undefined : undefined,
        invoiceDate: todayLocalDate(),
        paymentType: paymentTypeActive ? paymentType : undefined,
        source: 'STANDARD',
        carrierCompany: carrierActive ? carrierCompany || undefined : undefined,
        driverName: driverActive ? driverName || undefined : undefined,
        vehiclePlate: plateActive ? vehiclePlate || undefined : undefined,
        invoiceProfile: invoiceProfileActive ? invoiceProfile || undefined : undefined,
        invoiceType: invoiceTypeActive ? invoiceType || undefined : undefined,
        waybillNumber: waybillActive ? waybillNumber || undefined : undefined,
        orderNumber: orderNumberActive ? orderNumber || undefined : undefined,
        contractNumber: contractNumberActive ? contractNumber || undefined : undefined,
        items: items.filter((it) => it.productId),
      })
      setItems([{ ...emptyItem }])
      setCarrierCompany('')
      setDriverName('')
      setVehiclePlate('')
      setWaybillNumber('')
      setOrderNumber('')
      setContractNumber('')
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Fatura olusturulamadi')
    }
  }

  return (
    <div>
      <h2>Satis Faturasi</h2>
      <div className="card">
        <form onSubmit={onSubmit}>
          <div className="card-field-grid">
            {customerIdActive && (
              <label>
                Musteri{customerIdRequired && !retailCustomer && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                <select
                  value={customerId}
                  onChange={(e) => setCustomerId(e.target.value ? Number(e.target.value) : '')}
                  required={customerIdRequired && !retailCustomer}
                  disabled={retailCustomer}
                >
                  <option value="">Seciniz</option>
                  {customers.map((c) => (
                    <option key={c.id} value={c.id}>
                      {c.companyName}
                    </option>
                  ))}
                </select>
              </label>
            )}
            {customerIdActive && (
              <label style={{ flexDirection: 'row', alignItems: 'center', gap: '0.5rem' }}>
                <input
                  type="checkbox"
                  checked={retailCustomer}
                  onChange={(e) => {
                    setRetailCustomer(e.target.checked)
                    if (e.target.checked) setCustomerId('')
                  }}
                />
                Nihai Tuketici (perakende)
              </label>
            )}
            {billingAddressIdActive && customerIdActive && !retailCustomer && customerId && (
              <label>
                Fatura Adresi
                <select value={billingAddressId} onChange={(e) => setBillingAddressId(e.target.value ? Number(e.target.value) : '')}>
                  <option value="">Seciniz</option>
                  {billingAddresses.map((a) => (
                    <option key={a.id} value={a.id}>
                      {a.title || a.fullAddress} ({a.city ?? '-'})
                    </option>
                  ))}
                </select>
              </label>
            )}
            {invoiceProfileActive && (
              <label>
                Fatura Senaryosu{invoiceProfileRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                <select value={invoiceProfile} onChange={(e) => setInvoiceProfile(e.target.value)} required={invoiceProfileRequired}>
                  <option value="">Seciniz</option>
                  {(invoiceProfileConstraints.dropdownOptions ?? Object.keys(INVOICE_PROFILE_LABELS)).map((opt) => (
                    <option key={opt} value={opt}>
                      {INVOICE_PROFILE_LABELS[opt] ?? opt}
                    </option>
                  ))}
                </select>
              </label>
            )}
            {invoiceTypeActive && (
              <label>
                Fatura Tipi{invoiceTypeRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                <select value={invoiceType} onChange={(e) => setInvoiceType(e.target.value)} required={invoiceTypeRequired}>
                  <option value="">Seciniz</option>
                  {(invoiceTypeConstraints.dropdownOptions ?? Object.keys(INVOICE_TYPE_LABELS)).map((opt) => (
                    <option key={opt} value={opt}>
                      {INVOICE_TYPE_LABELS[opt] ?? opt}
                    </option>
                  ))}
                </select>
              </label>
            )}
            {waybillActive && (
              <label>
                Irsaliye No
                <input value={waybillNumber} onChange={(e) => setWaybillNumber(e.target.value)} />
              </label>
            )}
            {orderNumberActive && (
              <label>
                Siparis No
                <input value={orderNumber} onChange={(e) => setOrderNumber(e.target.value)} />
              </label>
            )}
            {contractNumberActive && (
              <label>
                Sozlesme No
                <input value={contractNumber} onChange={(e) => setContractNumber(e.target.value)} />
              </label>
            )}
            {paymentTypeActive && (
              <label>
                Odeme Tipi
                <select value={paymentType} onChange={(e) => setPaymentType(e.target.value as 'CASH' | 'CREDIT')}>
                  <option value="CREDIT">Vadeli</option>
                  <option value="CASH">Pesin</option>
                </select>
              </label>
            )}
            {carrierActive && (
              <label>
                Tasiyici Firma
                <input value={carrierCompany} onChange={(e) => setCarrierCompany(e.target.value)} />
              </label>
            )}
            {driverActive && (
              <label>
                Surucu Adi
                <input value={driverName} onChange={(e) => setDriverName(e.target.value)} />
              </label>
            )}
            {plateActive && (
              <label>
                Arac Plakasi
                <input value={vehiclePlate} onChange={(e) => setVehiclePlate(e.target.value)} />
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
                {discount1Active && <th>Iskonto 1 %{discount1Required && ' *'}</th>}
                {discount2Active && <th>Iskonto 2 %</th>}
                {withholdingActive && <th>Tevkifat %</th>}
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
                      {vatRateConstraints.dropdownOptions ? (
                        <select value={item.vatRate} onChange={(e) => updateItem(index, { vatRate: Number(e.target.value) })}>
                          {vatRateConstraints.dropdownOptions.map((o) => (
                            <option key={o} value={o}>
                              %{o}
                            </option>
                          ))}
                        </select>
                      ) : (
                        <input
                          type="number"
                          step="0.01"
                          value={item.vatRate}
                          onChange={(e) => updateItem(index, { vatRate: Number(e.target.value) })}
                        />
                      )}
                    </td>
                  )}
                  {discount1Active && (
                    <td>
                      <input
                        type="number"
                        step="0.01"
                        min={discount1Constraints.min}
                        max={discount1Constraints.max}
                        required={discount1Required}
                        value={item.discount1 ?? 0}
                        onChange={(e) => updateItem(index, { discount1: Number(e.target.value) })}
                      />
                    </td>
                  )}
                  {discount2Active && (
                    <td>
                      <input
                        type="number"
                        step="0.01"
                        value={item.discount2 ?? 0}
                        onChange={(e) => updateItem(index, { discount2: Number(e.target.value) })}
                      />
                    </td>
                  )}
                  {withholdingActive && (
                    <td>
                      <input
                        type="number"
                        step="0.01"
                        value={item.withholdingRate ?? 0}
                        onChange={(e) => updateItem(index, { withholdingRate: Number(e.target.value) })}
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
