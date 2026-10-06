import { useEffect, useState } from 'react'
import { PackageCheck } from 'lucide-react'
import { apiClient } from '../../api/client'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { StorefrontPicker, type StorefrontOption } from './StorefrontPicker'
import { VisitButton } from './storefrontLinks'

/** bkz. Faz S / S2c - vitrin ürünleri (ürün x vitrin). */
interface Entry {
  id?: number
  storefrontId: number
  productId: number | null
  productCode?: string
  productName?: string
  categoryId?: number | null
  slug?: string
  displayName?: string
  shortDescription?: string
  description?: string
  seoTitle?: string
  seoDescription?: string
  sortOrder?: number
  isPublished?: boolean
  version?: number
}
interface Cat { id: number; name: string }
interface PendingReview { id: number; productName: string; rating: number; title?: string | null; body: string; status: string }
interface ErpProduct { id: number; stockCode?: string; productName: string }
interface ProductTypeOpt { code: string; name: string }

export function StorefrontProductsPage() {
  const { showNotification } = useNotification()
  const [storefrontId, setStorefrontId] = useState<number | null>(null)
  const [rows, setRows] = useState<Entry[]>([])
  const [cats, setCats] = useState<Cat[]>([])
  const [erp, setErp] = useState<ErpProduct[]>([])
  const [types, setTypes] = useState<ProductTypeOpt[]>([])
  const [form, setForm] = useState<Entry | null>(null)
  const [store, setStore] = useState<StorefrontOption | null>(null)
  const [bulkType, setBulkType] = useState('')

  const load = () => {
    if (storefrontId == null) { setRows([]); setCats([]); return }
    apiClient.get<Entry[]>('/api/storefront/products', { params: { storefrontId } }).then((r) => setRows(r.data))
    apiClient.get<Cat[]>('/api/storefront/categories', { params: { storefrontId } }).then((r) => setCats(r.data)).catch(() => {})
  }
  useEffect(load, [storefrontId])
  useEffect(() => {
    apiClient.get<ErpProduct[]>('/api/inventory/products').then((r) => setErp(r.data)).catch(() => {})
    apiClient.get<ProductTypeOpt[]>('/api/inventory/product-types').then((r) => setTypes(r.data)).catch(() => {})
  }, [])

  const fail = (err: unknown) => {
    const e = err as { response?: { data?: { message?: string } } }
    showNotification({ type: 'error', title: 'İşlem başarısız', message: e.response?.data?.message ?? 'Hata' })
  }

  const save = async () => {
    if (!form) return
    try {
      if (form.id) await apiClient.put(`/api/storefront/products/${form.id}`, form)
      else await apiClient.post('/api/storefront/products', form)
      setForm(null)
      load()
    } catch (err) { fail(err) }
  }

  const bulk = async () => {
    try {
      const r = await apiClient.post<{ created: number; published: number; unchanged: number }>('/api/storefront/products/bulk-publish', { storefrontId, productType: bulkType })
      showNotification({ type: 'success', title: 'Toplu yayın', message: `${r.data.created} eklendi, ${r.data.published} yayınlandı, ${r.data.unchanged} değişmedi.` })
      load()
    } catch (err) { fail(err) }
  }

  const set = <K extends keyof Entry>(k: K, v: Entry[K]) => setForm((f) => (f ? { ...f, [k]: v } : f))
  const columns: ColumnDef<Entry>[] = [
    { key: 'productCode', header: 'Stok Kodu', accessor: (r) => r.productCode ?? '', filterType: 'text' },
    { key: 'displayName', header: 'Vitrin Adı', accessor: (r) => r.displayName ?? '', filterType: 'text' },
    { key: 'slug', header: 'Adres', accessor: (r) => r.slug ?? '', filterType: 'text' },
    { key: 'isPublished', header: 'Yayın', accessor: (r) => (r.isPublished ? 'Yayında' : 'Taslak'), filterType: 'text' },
  ]

  const [reviews, setReviews] = useState<PendingReview[]>([])
  const loadReviews = () => apiClient.get<PendingReview[]>('/api/storefront/products/reviews', { params: { status: 'PENDING' } }).then((r) => setReviews(r.data))
  useEffect(() => { loadReviews() }, [])
  const moderate = (id: number, decision: string) => apiClient.post(`/api/storefront/products/reviews/${id}/moderate`, { decision }).then(loadReviews)

  return (
    <div>
      <PageHeader
        breadcrumb={['E-Ticaret', 'Vitrin Ürünleri']}
        title="Vitrin Ürünleri"
        badge={{ icon: PackageCheck, text: 'Ürün × Vitrin' }}
        actions={storefrontId != null && <button type="button" className="btn btn-primary" onClick={() => setForm({ storefrontId, productId: null, isPublished: false })}>+ Ürün Ekle</button>}
      />
      {reviews.length > 0 && (
        <div className="card">
          <strong>Onay bekleyen yorumlar ({reviews.length})</strong>
          <ul>
            {reviews.map((r) => (
              <li key={r.id}>
                {r.productName} — {'★'.repeat(r.rating)} {r.title} — {r.body}{' '}
                <button type="button" className="btn btn-primary btn-sm" onClick={() => moderate(r.id, 'APPROVE')}>Yayınla</button>{' '}
                <button type="button" className="btn btn-danger btn-sm" onClick={() => moderate(r.id, 'REJECT')}>Reddet</button>
              </li>
            ))}
          </ul>
        </div>
      )}
      <div className="page-filter-row">
        <StorefrontPicker value={storefrontId} onChange={setStorefrontId} onOption={setStore} />
        {storefrontId != null && (
          <label>Toplu yayın: ürün türü
            <span style={{ display: 'flex', gap: 8 }}>
              <select value={bulkType} onChange={(e) => setBulkType(e.target.value)}>
                <option value="">Tür seçin…</option>
                {types.map((t) => <option key={t.code} value={t.code}>{t.name}</option>)}
              </select>
              <button type="button" className="btn btn-secondary" disabled={!bulkType} onClick={bulk}>Yayınla</button>
            </span>
          </label>
        )}
      </div>
      {storefrontId != null && (
        <DataTable
          rows={rows}
          columns={columns}
          getRowId={(r) => r.id ?? 0}
          renderRowActions={(r) => <VisitButton base={store?.publicUrl} path={`/urun/${r.slug}`} title="Vitrinde gör" />}
          onEdit={(r) => setForm(r)}
          onDelete={(r) => deleteWithConfirm(async () => { await apiClient.delete(`/api/storefront/products/${r.id}`); load() })}
          searchPlaceholder="Vitrin ürünü ara..."
          storageKey="table_storefront_products_v1"
          emptyMessage="Bu vitrinde ürün yok."
        />
      )}
      {form && (
        <Modal title={form.id ? 'Vitrin Ürünü' : 'Vitrine Ürün Ekle'} onClose={() => setForm(null)}>
          <div className="form-grid-2">
            <label>ERP Ürünü *
              <select value={form.productId ?? ''} disabled={!!form.id} onChange={(e) => set('productId', e.target.value === '' ? null : Number(e.target.value))}>
                <option value="">Ürün seçin…</option>
                {erp.map((p) => <option key={p.id} value={p.id}>{p.stockCode ? `${p.stockCode} - ` : ''}{p.productName}</option>)}
              </select>
            </label>
            <label>Vitrin Adı <span className="form-hint">(boş = ERP adı)</span><input value={form.displayName ?? ''} maxLength={250} onChange={(e) => set('displayName', e.target.value)} /></label>
            <label>Adres (slug) <span className="form-hint">(boş = addan üretilir)</span><input value={form.slug ?? ''} maxLength={100} onChange={(e) => set('slug', e.target.value)} /></label>
            <label>Vitrin Kategorisi
              <select value={form.categoryId ?? ''} onChange={(e) => set('categoryId', e.target.value === '' ? null : Number(e.target.value))}>
                <option value="">—</option>
                {cats.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
              </select>
            </label>
            <label className="doc-col-2">Kısa Açıklama<input value={form.shortDescription ?? ''} maxLength={500} onChange={(e) => set('shortDescription', e.target.value)} /></label>
            <label className="doc-col-2">Açıklama (düz metin)<textarea rows={5} value={form.description ?? ''} onChange={(e) => set('description', e.target.value)} /></label>
            <label>SEO Başlığı <span className="form-hint">(en fazla 70)</span><input value={form.seoTitle ?? ''} maxLength={70} onChange={(e) => set('seoTitle', e.target.value)} /></label>
            <label>SEO Açıklaması <span className="form-hint">(en fazla 160)</span><input value={form.seoDescription ?? ''} maxLength={160} onChange={(e) => set('seoDescription', e.target.value)} /></label>
            <label>Sıra<input type="number" value={form.sortOrder ?? 0} onChange={(e) => set('sortOrder', Number(e.target.value))} /></label>
            <label className="field-checkbox"><input type="checkbox" checked={!!form.isPublished} onChange={(e) => set('isPublished', e.target.checked)} /> Yayında</label>
          </div>
          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={() => setForm(null)}>Vazgeç</button>
            <button type="button" className="btn btn-primary" onClick={save} disabled={form.productId == null}>Kaydet</button>
          </div>
        </Modal>
      )}
    </div>
  )
}
