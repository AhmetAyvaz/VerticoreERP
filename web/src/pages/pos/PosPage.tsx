import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { Customer, Product } from '../../api/types'
import { todayLocalDate } from '../../utils/date'

interface CartLine {
  productId: number
  productName: string
  quantity: number
  unitPrice: number
  vatRate: number
}

/**
 * bkz. serp-spec.md SS1.4 (Hizli Satis / POS). Dokunmatik/barkodlu hizli
 * satis - urune tiklayinca sepete eklenir, "Satisi Tamamla" ile tek
 * adimda fatura olusturulup onaylanir (peşin POS satisinda taslak-onay
 * ayrimi kullaniciya gosterilmez).
 */
export function PosPage() {
  const [products, setProducts] = useState<Product[]>([])
  const [customers, setCustomers] = useState<Customer[]>([])
  const [customerId, setCustomerId] = useState('')
  const [cart, setCart] = useState<CartLine[]>([])
  const [error, setError] = useState<string | null>(null)
  const [success, setSuccess] = useState<string | null>(null)

  useEffect(() => {
    apiClient.get<Product[]>('/api/inventory/products').then((res) => setProducts(res.data))
    apiClient.get<Customer[]>('/api/sales/customers').then((res) => setCustomers(res.data))
  }, [])

  const addToCart = (product: Product) => {
    if (!product.id) return
    setCart((prev) => {
      const existing = prev.find((l) => l.productId === product.id)
      if (existing) {
        return prev.map((l) => (l.productId === product.id ? { ...l, quantity: l.quantity + 1 } : l))
      }
      return [
        ...prev,
        {
          productId: product.id!,
          productName: product.productName,
          quantity: 1,
          unitPrice: product.salesPrice ?? 0,
          vatRate: product.salesVatRate ?? 20,
        },
      ]
    })
  }

  const removeFromCart = (productId: number) => setCart((prev) => prev.filter((l) => l.productId !== productId))

  const total = cart.reduce((sum, l) => sum + l.quantity * l.unitPrice * (1 + l.vatRate / 100), 0)

  const completeSale = async () => {
    setError(null)
    setSuccess(null)
    if (cart.length === 0) {
      setError('Sepet bos')
      return
    }
    try {
      const res = await apiClient.post('/api/sales/invoices', {
        customerId: customerId ? Number(customerId) : undefined,
        invoiceDate: todayLocalDate(),
        paymentType: 'CASH',
        source: 'POS',
        items: cart.map((l) => ({ productId: l.productId, quantity: l.quantity, unitPrice: l.unitPrice, vatRate: l.vatRate })),
      })
      await apiClient.post(`/api/sales/invoices/${res.data.id}/approve`)
      setSuccess(`Satis tamamlandi: ${res.data.invoiceNumber ?? res.data.id}`)
      setCart([])
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Satis tamamlanamadi')
    }
  }

  return (
    <div>
      <h2>Hizli Satis (POS)</h2>
      {error && <p className="form-error">{error}</p>}
      {success && <p className="saved-hint">{success}</p>}

      <label>
        Musteri (opsiyonel)
        <select value={customerId} onChange={(e) => setCustomerId(e.target.value)} style={{ marginLeft: 8 }}>
          <option value="">Genel Musteri</option>
          {customers.map((c) => (
            <option key={c.id} value={c.id}>
              {c.companyName}
            </option>
          ))}
        </select>
      </label>

      <div style={{ display: 'flex', gap: '1.5rem', marginTop: '1rem' }}>
        <div style={{ flex: 1 }}>
          <h3>Urunler</h3>
          <div style={{ display: 'flex', flexWrap: 'wrap', gap: '0.5rem' }}>
            {products.map((p) => (
              <button
                key={p.id}
                type="button"
                onClick={() => addToCart(p)}
                style={{ padding: '0.75rem', border: '1px solid #ccc', borderRadius: 6, background: 'white', cursor: 'pointer' }}
              >
                {p.productName}
                <br />
                {p.salesPrice}
              </button>
            ))}
          </div>
        </div>
        <div style={{ flex: 1 }}>
          <h3>Sepet</h3>
          <table>
            <thead>
              <tr>
                <th>Urun</th>
                <th>Miktar</th>
                <th>Fiyat</th>
                <th></th>
              </tr>
            </thead>
            <tbody>
              {cart.map((l) => (
                <tr key={l.productId}>
                  <td>{l.productName}</td>
                  <td>{l.quantity}</td>
                  <td>{l.unitPrice}</td>
                  <td>
                    <button type="button" onClick={() => removeFromCart(l.productId)}>
                      Sil
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <p style={{ fontSize: '1.2rem', fontWeight: 'bold' }}>Toplam (KDV dahil): {total.toFixed(2)}</p>
          <button type="button" onClick={completeSale}>
            Satisi Tamamla
          </button>
        </div>
      </div>
    </div>
  )
}
