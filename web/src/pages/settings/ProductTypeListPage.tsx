import { Boxes } from 'lucide-react'
import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { ProductType } from '../../api/types'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'

/**
 * bkz. PROGRESS madde 123 bölüm 3 - "Ürün Tip Listesi" (Stok > Tanımlamalar). Düz (hiyerarşisiz)
 * tanım ekranı; layout Kategori İlişki Listesi / Müşteri Grup Listesi ile aynı (KOD, ÜRÜN TİP ADI,
 * AÇIKLAMA, DURUM, İŞLEMLER). Ürün Ekle/Düzenle formundaki "Ürün Tipi" dropdown'ı bu tablodan beslenir.
 */
export function ProductTypeListPage() {
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<ProductType[]>([])
  const [editing, setEditing] = useState<ProductType | undefined>(undefined)
  const [modalOpen, setModalOpen] = useState(false)

  const load = () => {
    apiClient.get<ProductType[]>('/api/inventory/product-types').then((res) => setRows(res.data))
  }

  useEffect(load, [])

  const openNew = () => {
    setEditing(undefined)
    setModalOpen(true)
  }
  const openEdit = (t: ProductType) => {
    setEditing(t)
    setModalOpen(true)
  }
  const onSaved = () => {
    setModalOpen(false)
    load()
  }

  const onDelete = async (t: ProductType) => {
    if (t.isSystem) {
      showNotification({ type: 'warning', title: 'Silinemez', message: 'Çekirdek ürün tipi silinemez, Pasife Al kullanın.' })
      return
    }
    const ok = await deleteWithConfirm(() => apiClient.delete(`/api/inventory/product-types/${t.id}`))
    if (ok) load()
  }

  const toggleStatus = async (t: ProductType) => {
    await apiClient.put(`/api/inventory/product-types/${t.id}/status`, { status: !t.status })
    load()
  }

  const columns: ColumnDef<ProductType>[] = [
    { key: 'code', header: 'Kod', accessor: (t) => t.code, filterType: 'text', width: '160px' },
    {
      key: 'name',
      header: 'Ürün Tip Adı',
      accessor: (t) => t.name,
      filterType: 'text',
      render: (t) => (
        <span>
          {t.name}
          {t.isSystem && (
            <span className="status-badge status-default" style={{ marginLeft: '0.4rem', fontSize: '0.7rem' }}>
              ÇEKİRDEK
            </span>
          )}
          {t.isService && (
            <span className="status-badge status-badge-gray" style={{ marginLeft: '0.4rem', fontSize: '0.7rem' }}>
              STOKSUZ
            </span>
          )}
        </span>
      ),
    },
    { key: 'description', header: 'Açıklama', accessor: (t) => t.description ?? '-', filterType: 'text' },
    {
      key: 'status',
      header: 'Durum',
      accessor: (t) => (t.status ? 'Aktif' : 'Pasif'),
      filterType: 'enum',
      enumOptions: ['Aktif', 'Pasif'],
      width: '120px',
      render: (t) => (
        <button
          type="button"
          className={`status-badge ${t.status ? 'status-approved' : 'status-cancelled'}`}
          onClick={() => toggleStatus(t)}
          title="Durumu değiştir"
        >
          {t.status ? 'Aktif' : 'Pasif'}
        </button>
      ),
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yönetimi', 'Tanımlamalar', 'Ürün Tip Listesi']}
        title="Ürün Tip Listesi"
        badge={{ icon: Boxes, text: `Toplam: ${rows.length} Tip` }}
        actions={
          <button type="button" className="btn btn-primary" onClick={openNew}>
            + Yeni Ürün Tipi Ekle
          </button>
        }
      />
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(t) => t.id!}
        onEdit={openEdit}
        onDelete={onDelete}
        searchPlaceholder="Ürün tipi ara..."
        storageKey="table_product_types_v1"
      />
      {modalOpen && (
        <Modal title={editing ? 'Ürün Tipi Düzenle' : 'Yeni Ürün Tipi'} onClose={() => setModalOpen(false)}>
          <ProductTypeForm productType={editing} onSaved={onSaved} />
        </Modal>
      )}
    </div>
  )
}

function ProductTypeForm({ productType, onSaved }: { productType?: ProductType; onSaved: () => void }) {
  const { showNotification } = useNotification()
  const [code, setCode] = useState(productType?.code ?? '')
  const [name, setName] = useState(productType?.name ?? '')
  const [description, setDescription] = useState(productType?.description ?? '')
  const [sortOrder, setSortOrder] = useState(String(productType?.sortOrder ?? 0))
  const [status, setStatus] = useState(productType?.status ?? true)
  const [isService, setIsService] = useState(productType?.isService ?? false)
  const [saving, setSaving] = useState(false)

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (!name.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Ürün Tip Adı zorunludur' })
      return
    }
    setSaving(true)
    try {
      const payload = {
        code: code.trim() || undefined,
        name: name.trim(),
        description: description.trim() || undefined,
        sortOrder: Number(sortOrder) || 0,
        status,
        isService,
      }
      if (productType?.id) {
        await apiClient.put(`/api/inventory/product-types/${productType.id}`, payload)
      } else {
        await apiClient.post('/api/inventory/product-types', payload)
      }
      showNotification({ type: 'success', title: 'Kaydedildi', message: `${name} başarıyla kaydedildi.` })
      onSaved()
    } catch (err: any) {
      showNotification({
        type: 'error',
        title: 'Kaydedilemedi',
        message: err.response?.data?.message ?? err.response?.data?.error ?? 'Ürün tipi kaydedilemedi',
      })
    } finally {
      setSaving(false)
    }
  }

  return (
    <form onSubmit={onSubmit}>
      <div className="form-grid-2">
        <label>
          Kod
          <input
            value={code}
            onChange={(e) => setCode(e.target.value)}
            placeholder="Boş bırakılırsa addan türetilir"
            disabled={productType?.isSystem}
          />
        </label>
        <label>
          Sıra No
          <input type="number" value={sortOrder} onChange={(e) => setSortOrder(e.target.value)} />
        </label>
        <label className="form-col-span-2">
          Ürün Tip Adı <span style={{ color: 'var(--color-danger)' }}>*</span>
          <input value={name} onChange={(e) => setName(e.target.value)} required />
        </label>
        <label className="form-col-span-2">
          Açıklama
          <textarea value={description} onChange={(e) => setDescription(e.target.value)} rows={2} />
        </label>
        <div className="form-col-span-2">
          <label className="field-checkbox" style={{ margin: 0 }}>
            <input type="checkbox" checked={isService} onChange={(e) => setIsService(e.target.checked)} />
            Hizmet Ürünü (Stok Takibi Yapılmaz)
          </label>
          <span className="form-hint" style={{ display: 'block', marginTop: '0.2rem' }}>
            İşaretlenirse bu tipteki ürünler fatura/irsaliye/siparişte stok hareketi üretmez ve kritik
            stok / sayım / depo raporlarında alarm vermez.
          </span>
        </div>
        <label className="field-checkbox form-col-span-2">
          <input type="checkbox" checked={status} onChange={(e) => setStatus(e.target.checked)} />
          Aktif
        </label>
      </div>
      <div className="card-actions">
        <button type="submit" className="btn btn-primary" disabled={saving}>
          Kaydet
        </button>
      </div>
    </form>
  )
}
