import { useEffect, useState } from 'react'
import { FileText } from 'lucide-react'
import { apiClient } from '../../api/client'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { confirmDialog } from '../../components/ConfirmDialog'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { StorefrontPicker, type StorefrontOption } from './StorefrontPicker'
import { VisitButton } from './storefrontLinks'

/** bkz. Faz S / S2c - vitrin kategorileri (menü ağacı) ve içerik sayfaları. */
interface Category {
  id?: number
  storefrontId: number
  parentId?: number | null
  name: string
  slug?: string
  sortOrder?: number
  isActive?: boolean
}
interface Page {
  id?: number
  storefrontId: number
  pageType?: string
  slug?: string
  title: string
  body?: string
  isPublished?: boolean
  showInFooter?: boolean
  sortOrder?: number
  isRequired?: boolean
}

const PAGE_TYPE_LABELS: Record<string, string> = {
  LEGAL_PRIVACY: 'Gizlilik / KVKK', LEGAL_DISTANCE_SALES: 'Mesafeli Satış Sözleşmesi', LEGAL_RETURNS: 'İade ve Cayma',
  LEGAL_COOKIES: 'Çerez Politikası', LEGAL_TERMS: 'Kullanım Koşulları', ABOUT: 'Hakkımızda', CONTACT: 'İletişim', FAQ: 'SSS', CUSTOM: 'Serbest Sayfa',
}

export function StorefrontContentPage() {
  const { showNotification } = useNotification()
  const [storefrontId, setStorefrontId] = useState<number | null>(null)
  const [store, setStore] = useState<StorefrontOption | null>(null)
  const [cats, setCats] = useState<Category[]>([])
  const [pages, setPages] = useState<Page[]>([])
  const [cat, setCat] = useState<Category | null>(null)
  const [page, setPage] = useState<Page | null>(null)

  const load = () => {
    if (storefrontId == null) { setCats([]); setPages([]); return }
    apiClient.get<Category[]>('/api/storefront/categories', { params: { storefrontId } }).then((r) => setCats(r.data))
    apiClient.get<Page[]>('/api/storefront/pages', { params: { storefrontId } }).then((r) => setPages(r.data))
  }
  useEffect(load, [storefrontId])

  const fail = (err: unknown) => {
    const e = err as { response?: { data?: { message?: string } } }
    showNotification({ type: 'error', title: 'İşlem başarısız', message: e.response?.data?.message ?? 'Hata' })
  }
  const saveCat = async () => {
    if (!cat) return
    try {
      // aktif kategori pasife alınıyorsa: yayındaki ürünler vitrinde gizlenecek, önce haber ver
      if (cat.id && cat.isActive === false && cats.find((c) => c.id === cat.id)?.isActive !== false) {
        const n = (await apiClient.get<{ publishedProducts: number }>(`/api/storefront/categories/${cat.id}/impact`)).data.publishedProducts
        if (n > 0 && !(await confirmDialog(`Bu kategoride (ve alt kategorilerinde) ${n} yayınlı ürün var; kategori pasifken vitrinde gizlenecekler. Devam edilsin mi?`))) return
      }
      if (cat.id) await apiClient.put(`/api/storefront/categories/${cat.id}`, cat)
      else await apiClient.post('/api/storefront/categories', cat)
      setCat(null); load()
    } catch (err) { fail(err) }
  }
  const savePage = async () => {
    if (!page) return
    try {
      if (page.id) await apiClient.put(`/api/storefront/pages/${page.id}`, page)
      else await apiClient.post('/api/storefront/pages', page)
      setPage(null); load()
    } catch (err) { fail(err) }
  }

  const catColumns: ColumnDef<Category>[] = [
    { key: 'name', header: 'Kategori', accessor: (r) => r.name, filterType: 'text' },
    { key: 'parent', header: 'Üst Kategori', accessor: (r) => cats.find((c) => c.id === r.parentId)?.name ?? '', filterType: 'text' },
    { key: 'slug', header: 'Adres', accessor: (r) => r.slug ?? '', filterType: 'text' },
    { key: 'isActive', header: 'Durum', accessor: (r) => (r.isActive ? 'Aktif' : 'Pasif'), filterType: 'text' },
  ]
  const pageColumns: ColumnDef<Page>[] = [
    { key: 'title', header: 'Başlık', accessor: (r) => r.title, filterType: 'text' },
    { key: 'pageType', header: 'Tür', accessor: (r) => PAGE_TYPE_LABELS[r.pageType ?? 'CUSTOM'], filterType: 'text' },
    { key: 'slug', header: 'Adres', accessor: (r) => r.slug ?? '', filterType: 'text' },
    { key: 'status', header: 'Durum', accessor: (r) => (r.isPublished ? 'Yayında' : r.body ? 'Taslak' : 'Doldurulmadı'), filterType: 'text' },
  ]

  return (
    <div>
      <PageHeader breadcrumb={['E-Ticaret', 'Kategoriler ve İçerik']} title="Vitrin Kategorileri ve İçerik" badge={{ icon: FileText, text: 'Menü / Sayfalar' }} />
      <div className="page-filter-row"><StorefrontPicker value={storefrontId} onChange={setStorefrontId} onOption={setStore} /></div>
      {storefrontId != null && (
        <>
          <h3>Kategoriler</h3>
          <button type="button" className="btn btn-primary btn-sm" onClick={() => setCat({ storefrontId, name: '', isActive: true })}>+ Kategori</button>
          <DataTable
            rows={cats}
            columns={catColumns}
            getRowId={(r) => r.id ?? 0}
            renderRowActions={(r) => <VisitButton base={store?.publicUrl} path={`/kategori/${r.slug}`} title="Vitrinde gör" />}
            onEdit={(r) => setCat(r)}
            onDelete={(r) => deleteWithConfirm(async () => { await apiClient.delete(`/api/storefront/categories/${r.id}`); load() })}
            storageKey="table_storefront_categories_v1"
            emptyMessage="Kategori yok."
          />
          <h3>İçerik Sayfaları</h3>
          <p className="form-hint">Hukuki sayfalar vitrinle birlikte oluşturulur; metni kurumunuza ait hukuki içerikle doldurmanız ve yayınlamanız gerekir.</p>
          <button type="button" className="btn btn-primary btn-sm" onClick={() => setPage({ storefrontId, pageType: 'CUSTOM', title: '', showInFooter: true })}>+ Sayfa</button>
          <DataTable
            rows={pages}
            columns={pageColumns}
            getRowId={(r) => r.id ?? 0}
            renderRowActions={(r) => <VisitButton base={store?.publicUrl} path={`/sayfa/${r.slug}`} title="Vitrinde gör" />}
            onEdit={(r) => setPage(r)}
            onDelete={(r) => deleteWithConfirm(async () => { await apiClient.delete(`/api/storefront/pages/${r.id}`); load() })}
            storageKey="table_storefront_pages_v1"
            emptyMessage="Sayfa yok."
          />
        </>
      )}
      {cat && (
        <Modal title={cat.id ? 'Kategori' : 'Yeni Kategori'} onClose={() => setCat(null)}>
          <div className="form-grid-2">
            <label>Ad *<input value={cat.name} maxLength={150} onChange={(e) => setCat({ ...cat, name: e.target.value })} /></label>
            <label>Adres (slug) <span className="form-hint">(boş = addan üretilir)</span><input value={cat.slug ?? ''} maxLength={100} onChange={(e) => setCat({ ...cat, slug: e.target.value })} /></label>
            <label>Üst Kategori
              <select value={cat.parentId ?? ''} onChange={(e) => setCat({ ...cat, parentId: e.target.value === '' ? null : Number(e.target.value) })}>
                <option value="">— (ana kategori)</option>
                {cats.filter((c) => c.id !== cat.id).map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
              </select>
            </label>
            <label>Sıra<input type="number" value={cat.sortOrder ?? 0} onChange={(e) => setCat({ ...cat, sortOrder: Number(e.target.value) })} /></label>
            <label className="field-checkbox"><input type="checkbox" checked={cat.isActive ?? true} onChange={(e) => setCat({ ...cat, isActive: e.target.checked })} /> Aktif</label>
          </div>
          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={() => setCat(null)}>Vazgeç</button>
            <button type="button" className="btn btn-primary" onClick={saveCat}>Kaydet</button>
          </div>
        </Modal>
      )}
      {page && (
        <Modal title={page.id ? 'Sayfa' : 'Yeni Sayfa'} onClose={() => setPage(null)}>
          <div className="form-grid-2">
            <label>Başlık *<input value={page.title} maxLength={200} onChange={(e) => setPage({ ...page, title: e.target.value })} /></label>
            <label>Adres (slug)<input value={page.slug ?? ''} maxLength={100} disabled={page.isRequired} onChange={(e) => setPage({ ...page, slug: e.target.value })} /></label>
            {!page.id && (
              <label>Tür
                <select value={page.pageType} onChange={(e) => setPage({ ...page, pageType: e.target.value })}>
                  {['ABOUT', 'CONTACT', 'FAQ', 'CUSTOM'].map((t) => <option key={t} value={t}>{PAGE_TYPE_LABELS[t]}</option>)}
                </select>
              </label>
            )}
            <label>Sıra<input type="number" value={page.sortOrder ?? 0} onChange={(e) => setPage({ ...page, sortOrder: Number(e.target.value) })} /></label>
            <label className="doc-col-2">İçerik (düz metin)<textarea rows={10} value={page.body ?? ''} onChange={(e) => setPage({ ...page, body: e.target.value })} /></label>
            <label className="field-checkbox"><input type="checkbox" checked={!!page.isPublished} onChange={(e) => setPage({ ...page, isPublished: e.target.checked })} /> Yayında</label>
            <label className="field-checkbox"><input type="checkbox" checked={page.showInFooter ?? true} onChange={(e) => setPage({ ...page, showInFooter: e.target.checked })} /> Alt bilgide göster</label>
          </div>
          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={() => setPage(null)}>Vazgeç</button>
            <button type="button" className="btn btn-primary" onClick={savePage}>Kaydet</button>
          </div>
        </Modal>
      )}
    </div>
  )
}
