import { useEffect, useState } from 'react'
import { Grid3x3, Plus, ArrowRightLeft } from 'lucide-react'
import { apiClient } from '../../api/client'
import type { Warehouse, Product } from '../../api/types'
import { PageHeader } from '../../components/PageHeader'
import { SearchableSelect } from '../../components/SearchableSelect'
import { useNotification } from '../../layout/NotificationContext'

interface Loc { id: number; code: string; locationType: string; isPickable: boolean; parentId?: number }

/** bkz. PROGRESS madde 135 ([TC-DEPO-005]) - adresli depo (bölge-koridor-raf-göz) + yerleştirme. */
export function WarehouseLocationsPage() {
  const { showNotification } = useNotification()
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [products, setProducts] = useState<Product[]>([])
  const [whId, setWhId] = useState<number | ''>('')
  const [locs, setLocs] = useState<Loc[]>([])
  const [form, setForm] = useState({ code: '', locationType: 'BIN' })
  const [mv, setMv] = useState({ productId: '' as number | '', quantity: '', fromLocationId: '', toLocationId: '' })

  useEffect(() => {
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((r) => { setWarehouses(r.data); if (r.data[0]?.id) setWhId(r.data[0].id) })
    apiClient.get<Product[]>('/api/inventory/products').then((r) => setProducts(r.data))
  }, [])
  useEffect(() => {
    if (whId) apiClient.get<Loc[]>('/api/inventory/warehouse-locations', { params: { warehouseId: whId } }).then((r) => setLocs(r.data))
  }, [whId])

  const addLoc = async () => {
    if (!whId || !form.code.trim()) return
    await apiClient.post('/api/inventory/warehouse-locations', { warehouseId: whId, code: form.code.trim(), locationType: form.locationType })
    setForm({ code: '', locationType: 'BIN' })
    apiClient.get<Loc[]>('/api/inventory/warehouse-locations', { params: { warehouseId: whId } }).then((r) => setLocs(r.data))
  }
  const move = async () => {
    if (!mv.productId || !mv.quantity) return
    try {
      await apiClient.post('/api/inventory/warehouse-locations/move', {
        productId: mv.productId, quantity: Number(mv.quantity),
        fromLocationId: mv.fromLocationId || undefined, toLocationId: mv.toLocationId || undefined,
      })
      showNotification({ type: 'success', title: 'Taşındı', message: 'Lokasyon stoğu güncellendi.' })
      setMv({ ...mv, quantity: '' })
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Taşınamadı' })
    }
  }

  return (
    <div>
      <PageHeader breadcrumb={['Stok Yönetimi', 'Adresli Depo']} title="Adresli Depo (Koridor-Raf-Göz)" badge={{ icon: Grid3x3, text: 'Lokasyon + Yerleştirme' }} />
      <div className="card">
        <div className="report-toolbar">
          <label>Depo<select value={whId} onChange={(e) => setWhId(e.target.value ? Number(e.target.value) : '')}>{warehouses.map((w) => <option key={w.id} value={w.id}>{w.warehouseName}</option>)}</select></label>
          <label>Lokasyon Kodu<input value={form.code} onChange={(e) => setForm({ ...form, code: e.target.value })} placeholder="A-01-03-2" /></label>
          <label>Tip<select value={form.locationType} onChange={(e) => setForm({ ...form, locationType: e.target.value })}><option>ZONE</option><option>AISLE</option><option>RACK</option><option>BIN</option></select></label>
          <button className="btn btn-secondary" onClick={addLoc}><Plus size={14} /> Lokasyon Ekle</button>
        </div>
        <div className="report-table-scroll">
          <table className="items-table">
            <thead><tr><th>Kod</th><th>Tip</th><th>Toplanabilir</th></tr></thead>
            <tbody>
              {locs.length === 0 && <tr><td colSpan={3} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Lokasyon yok.</td></tr>}
              {locs.map((l) => <tr key={l.id}><td>{l.code}</td><td>{l.locationType}</td><td>{l.isPickable ? 'Evet' : 'Hayır'}</td></tr>)}
            </tbody>
          </table>
        </div>
      </div>
      <div className="card">
        <h4>Yerleştirme / Taşıma</h4>
        <div className="form-grid-4">
          <label style={{ minWidth: '14rem' }}>Ürün<SearchableSelect value={mv.productId} onChange={(id) => setMv({ ...mv, productId: id })} options={products} getId={(p) => p.id ?? 0} getLabel={(p) => `${p.stockCode ?? ''} — ${p.productName ?? ''}`} placeholder="Ürün…" /></label>
          <label>Miktar<input type="number" value={mv.quantity} onChange={(e) => setMv({ ...mv, quantity: e.target.value })} /></label>
          <label>Kaynak Lokasyon<select value={mv.fromLocationId} onChange={(e) => setMv({ ...mv, fromLocationId: e.target.value })}><option value="">— (yeni giriş)</option>{locs.map((l) => <option key={l.id} value={l.id}>{l.code}</option>)}</select></label>
          <label>Hedef Lokasyon<select value={mv.toLocationId} onChange={(e) => setMv({ ...mv, toLocationId: e.target.value })}><option value="">— (çıkış)</option>{locs.map((l) => <option key={l.id} value={l.id}>{l.code}</option>)}</select></label>
          <div style={{ display: 'flex', alignItems: 'flex-end' }}><button className="btn btn-primary" onClick={move}><ArrowRightLeft size={14} /> Taşı</button></div>
        </div>
      </div>
    </div>
  )
}
