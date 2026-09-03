import { useEffect, useState } from 'react'
import { PackageCheck, ArrowDownToLine, ArrowUpFromLine } from 'lucide-react'
import { apiClient } from '../../api/client'
import type { Product } from '../../api/types'
import { PageHeader } from '../../components/PageHeader'
import { SearchableSelect } from '../../components/SearchableSelect'
import { useNotification } from '../../layout/NotificationContext'

interface Balance {
  id: number
  direction: 'OUT' | 'IN'
  partyType: string
  partyId: number
  productId: number
  qtyOnHand: number
}

/** bkz. PROGRESS madde 135 ([TC-SAT-010]) - konsinye stok takibi (OUT: bizim mal müşteride; IN: tedarikçi malı bizde). */
export function ConsignmentPage() {
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<Balance[]>([])
  const [products, setProducts] = useState<Product[]>([])
  const [form, setForm] = useState({ direction: 'OUT' as 'OUT' | 'IN', partyType: 'CUSTOMER', partyId: '', productId: '' as number | '', quantity: '' })

  const load = () => apiClient.get<Balance[]>('/api/inventory/consignment').then((r) => setRows(r.data))
  useEffect(() => {
    load()
    apiClient.get<Product[]>('/api/inventory/products').then((r) => setProducts(r.data))
  }, [])

  const move = async (path: 'receive' | 'consume') => {
    if (!form.partyId || !form.productId || !form.quantity) {
      showNotification({ type: 'error', title: 'Eksik', message: 'Cari, ürün ve miktar zorunludur.' })
      return
    }
    try {
      await apiClient.post(`/api/inventory/consignment/${path}`, {
        direction: form.direction, partyType: form.partyType, partyId: Number(form.partyId),
        productId: form.productId, quantity: Number(form.quantity),
      })
      showNotification({ type: 'success', title: 'Kaydedildi', message: path === 'receive' ? 'Konsinye giriş kaydedildi.' : 'Konsinye tüketim kaydedildi (faturaya baz).' })
      setForm({ ...form, quantity: '' }); load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Kaydedilemedi' })
    }
  }

  const prodName = (id: number) => products.find((p) => p.id === id)?.productName ?? `#${id}`

  return (
    <div>
      <PageHeader breadcrumb={['Stok Yönetimi', 'Konsinye']} title="Konsinye Stok Takibi" badge={{ icon: PackageCheck, text: 'OUT: müşteride · IN: bizde' }} />
      <div className="card">
        <div className="form-grid-3">
          <label>Yön
            <select value={form.direction} onChange={(e) => setForm({ ...form, direction: e.target.value as 'OUT' | 'IN', partyType: e.target.value === 'OUT' ? 'CUSTOMER' : 'SUPPLIER' })}>
              <option value="OUT">OUT — Bizim malımız müşteride</option>
              <option value="IN">IN — Tedarikçi malı bizde</option>
            </select>
          </label>
          <label>{form.direction === 'OUT' ? 'Müşteri' : 'Tedarikçi'} ID<input value={form.partyId} onChange={(e) => setForm({ ...form, partyId: e.target.value })} placeholder="cari id" /></label>
          <label style={{ minWidth: '16rem' }}>Ürün
            <SearchableSelect value={form.productId} onChange={(id) => setForm({ ...form, productId: id })} options={products} getId={(p) => p.id ?? 0} getLabel={(p) => `${p.stockCode ?? ''} — ${p.productName ?? ''}`} placeholder="Ürün…" />
          </label>
          <label>Miktar<input type="number" value={form.quantity} onChange={(e) => setForm({ ...form, quantity: e.target.value })} /></label>
          <div style={{ display: 'flex', alignItems: 'flex-end', gap: '0.5rem' }}>
            <button className="btn btn-primary" onClick={() => move('receive')}><ArrowDownToLine size={14} /> Giriş</button>
            <button className="btn btn-secondary" onClick={() => move('consume')}><ArrowUpFromLine size={14} /> Tüketim</button>
          </div>
        </div>
      </div>
      <div className="card">
        <div className="report-table-scroll">
          <table className="items-table">
            <thead><tr><th>Yön</th><th>Cari</th><th>Ürün</th><th style={{ textAlign: 'right' }}>Konsinye Kalan</th></tr></thead>
            <tbody>
              {rows.length === 0 && <tr><td colSpan={4} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Konsinye bakiye yok.</td></tr>}
              {rows.map((r) => (
                <tr key={r.id}>
                  <td>{r.direction === 'OUT' ? 'Müşteride' : 'Bizde (tedarikçi malı)'}</td>
                  <td>{r.partyType} #{r.partyId}</td>
                  <td>{prodName(r.productId)}</td>
                  <td style={{ textAlign: 'right' }}>{r.qtyOnHand}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  )
}
