import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { Product } from '../../api/types'

/** bkz. serp-spec.md SS3.1/SS3.2 (Urun Karti Tanimlama ve Stok/Urun Listesi). */
export function ProductListPage() {
  const [products, setProducts] = useState<Product[]>([])
  const [productName, setProductName] = useState('')
  const [unit, setUnit] = useState('ADET')
  const [salesPrice, setSalesPrice] = useState('')
  const [error, setError] = useState<string | null>(null)

  const load = () => {
    apiClient.get<Product[]>('/api/inventory/products').then((res) => setProducts(res.data))
  }

  useEffect(load, [])

  const onCreate = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    try {
      await apiClient.post('/api/inventory/products', {
        productName,
        unit,
        salesPrice: salesPrice ? Number(salesPrice) : undefined,
      })
      setProductName('')
      setSalesPrice('')
      load()
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Urun olusturulamadi')
    }
  }

  return (
    <div>
      <h2>Urunler</h2>
      <form className="inline-form" onSubmit={onCreate}>
        <input placeholder="Urun Adi" value={productName} onChange={(e) => setProductName(e.target.value)} required />
        <input placeholder="Birim" value={unit} onChange={(e) => setUnit(e.target.value)} />
        <input placeholder="Satis Fiyati" type="number" step="0.01" value={salesPrice} onChange={(e) => setSalesPrice(e.target.value)} />
        <button type="submit">Ekle</button>
      </form>
      {error && <p className="form-error">{error}</p>}
      <table>
        <thead>
          <tr>
            <th>Stok Kodu</th>
            <th>Urun Adi</th>
            <th>Birim</th>
            <th>Satis Fiyati</th>
            <th>Mevcut Stok</th>
          </tr>
        </thead>
        <tbody>
          {products.map((p) => (
            <tr key={p.id}>
              <td>{p.stockCode}</td>
              <td>{p.productName}</td>
              <td>{p.unit ?? '-'}</td>
              <td>{p.salesPrice ?? 0}</td>
              <td>{p.currentStock ?? 0}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
