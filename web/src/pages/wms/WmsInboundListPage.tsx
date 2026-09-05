import { Eye, Plus, Trash2 } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Product, Supplier, Warehouse, WmsInboundHeader } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { RelatedDocsCell, RelatedDocumentsDrawer } from '../../components/RelatedDocumentsDrawer'
import { SearchableSelect } from '../../components/SearchableSelect'
import { useNotification } from '../../layout/NotificationContext'

const STATUS_LABEL: Record<string, string> = { PENDING: 'BEKLEMEDE', PARTIAL: 'KISMİ TAMAMLANDI', COMPLETED: 'TAMAMLANDI', CANCELLED: 'İPTAL' }
const STATUS_BADGE: Record<string, string> = {
  PENDING: 'status-badge-amber',
  PARTIAL: 'status-badge-blue',
  COMPLETED: 'status-badge-green',
  CANCELLED: 'status-badge-gray',
}

type DraftLine = { productId: number | ''; expectedQty: string }

/**
 * bkz. PROGRESS madde 141 FAZ 2 - Mal Kabul Listesi (`/wms/inbound`). Kolonlar: WMS Kabul No,
 * Tedarikçi Cari, Hedef Depo, İçerik Özet (hover), Bağlı Belgeler (madde 118'deki AYNI
 * `RelatedDocsCell`/`RelatedDocumentsDrawer` bileşenleri, `type="WMS_INBOUND"`), Durum, İşlemler
 * (`[Mal Kabul Yap]` → AYRI TAM SAYFA `/wms/inbound/process/:id`, drawer/modal DEĞİL).
 */
export function WmsInboundListPage() {
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<WmsInboundHeader[]>([])
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [suppliers, setSuppliers] = useState<Supplier[]>([])
  const [products, setProducts] = useState<Product[]>([])
  const [chainDrawer, setChainDrawer] = useState<{ id: number } | null>(null)
  const [showNew, setShowNew] = useState(false)
  const [saving, setSaving] = useState(false)
  const [busyId, setBusyId] = useState<number | null>(null)

  const [warehouseId, setWarehouseId] = useState<number | ''>('')
  const [supplierId, setSupplierId] = useState<number | ''>('')
  const [lines, setLines] = useState<DraftLine[]>([{ productId: '', expectedQty: '' }])

  const load = () => apiClient.get<WmsInboundHeader[]>('/api/wms/inbound').then((r) => setRows(r.data))
  useEffect(() => {
    load()
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((r) => setWarehouses(r.data))
    apiClient.get<Supplier[]>('/api/purchases/suppliers').then((r) => setSuppliers(r.data)).catch(() => {})
    apiClient.get<Product[]>('/api/inventory/products').then((r) => setProducts(r.data))
  }, [])

  const resetForm = () => {
    setWarehouseId('')
    setSupplierId('')
    setLines([{ productId: '', expectedQty: '' }])
  }

  const createHeader = async () => {
    if (!warehouseId) {
      showNotification({ type: 'error', title: 'Doğrulama', message: 'Hedef Depo seçilmelidir.' })
      return
    }
    const items = lines.filter((l) => l.productId !== '' && Number(l.expectedQty) > 0)
      .map((l) => ({ productId: l.productId, expectedQty: Number(l.expectedQty) }))
    if (items.length === 0) {
      showNotification({ type: 'error', title: 'Doğrulama', message: 'En az bir kalem (ürün + beklenen miktar) girilmelidir.' })
      return
    }
    setSaving(true)
    try {
      const res = await apiClient.post<WmsInboundHeader>('/api/wms/inbound', {
        warehouseId,
        partyType: supplierId ? 'SUPPLIER' : undefined,
        partyId: supplierId || undefined,
        items,
      })
      showNotification({ type: 'success', title: 'Mal Kabul Fişi Oluşturuldu', message: `${res.data.inboundNo} beklemede.` })
      setShowNew(false)
      resetForm()
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Fiş oluşturulamadı' })
    } finally {
      setSaving(false)
    }
  }

  const deleteHeader = async (h: WmsInboundHeader) => {
    if (!h.id || !window.confirm(`${h.inboundNo} silinsin mi?`)) return
    setBusyId(h.id)
    try {
      await apiClient.delete(`/api/wms/inbound/${h.id}`)
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Silinemedi' })
    } finally {
      setBusyId(null)
    }
  }

  const warehouseName = (id?: number) => warehouses.find((w) => w.id === id)?.warehouseName ?? (id ? `#${id}` : '-')
  const contentSummary = (h: WmsInboundHeader) =>
    h.items.map((it) => `${it.productName ?? '#' + it.productId}: ${it.acceptedQty ?? 0}/${it.expectedQty}`).join(', ')

  const columns: ColumnDef<WmsInboundHeader>[] = [
    { key: 'inboundNo', header: 'WMS Kabul No', accessor: (h) => h.inboundNo ?? '', filterType: 'text', width: '170px' },
    { key: 'partyName', header: 'Tedarikçi Cari', accessor: (h) => h.partyName ?? '-', filterType: 'text' },
    { key: 'warehouseName', header: 'Hedef Depo', accessor: (h) => h.warehouseName ?? warehouseName(h.warehouseId), filterType: 'text' },
    {
      key: 'contentSummary',
      header: 'İçerik Özet',
      accessor: contentSummary,
      render: (h) => (
        <span title={contentSummary(h)} style={{ display: 'inline-flex', alignItems: 'center', gap: '0.3rem', cursor: 'help' }}>
          <Eye size={13} /> {h.items.length} kalem
        </span>
      ),
      width: '130px',
    },
    {
      key: 'relatedDocuments',
      header: 'Bağlı Belgeler',
      accessor: (h) => h.relatedDocuments?.length ?? 0,
      render: (h) => <RelatedDocsCell docs={h.relatedDocuments} onOpen={() => setChainDrawer({ id: h.id! })} />,
      width: '160px',
    },
    {
      key: 'status',
      header: 'Durum',
      accessor: (h) => STATUS_LABEL[h.status ?? 'PENDING'],
      filterType: 'enum',
      enumOptions: Object.values(STATUS_LABEL),
      width: '140px',
      render: (h) => <span className={`status-badge ${STATUS_BADGE[h.status ?? 'PENDING']}`}>{STATUS_LABEL[h.status ?? 'PENDING']}</span>,
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Depo ve Lojistik Yönetimi', 'İşlemler', 'Mal Kabul Listesi']}
        title="Mal Kabul Listesi"
        subtitle={`${rows.filter((r) => r.status === 'PENDING').length} beklemede`}
        actions={
          <button type="button" className="btn btn-primary" onClick={() => setShowNew(true)}>
            <Plus size={16} /> Yeni Mal Kabul Ekle
          </button>
        }
      />

      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(h) => h.id!}
        searchPlaceholder="Mal Kabul fişi ara..."
        storageKey="table_wms_inbound_v1"
        emptyMessage="Henüz Mal Kabul fişi yok."
        renderRowActions={(h) => (
          <div style={{ display: 'flex', gap: '0.3rem', flexWrap: 'wrap' }}>
            {h.status === 'PENDING' && (
              <>
                <button type="button" className="btn btn-primary btn-sm" onClick={() => navigate(`/wms/inbound/process/${h.id}`)}>
                  Mal Kabul Yap
                </button>
                <button type="button" className="btn btn-secondary btn-sm" disabled={busyId === h.id} onClick={() => deleteHeader(h)}>
                  <Trash2 size={13} />
                </button>
              </>
            )}
            {(h.status === 'COMPLETED' || h.status === 'PARTIAL') && (
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                onClick={async () => {
                  if (!window.confirm(`${h.inboundNo} iptal edilsin mi? Ters stok hareketi oluşturulur.`)) return
                  await apiClient.post(`/api/wms/inbound/${h.id}/cancel`)
                  load()
                }}
              >
                İptal
              </button>
            )}
          </div>
        )}
        actionsWidth="220px"
      />

      {showNew && (
        <Modal title="Yeni Mal Kabul Fişi" onClose={() => setShowNew(false)} wide>
          <div className="form-grid-2">
            <label>
              Hedef Depo <span style={{ color: 'var(--color-danger)' }}>*</span>
              <SearchableSelect
                options={warehouses}
                getId={(w) => w.id!}
                getLabel={(w) => w.warehouseName}
                value={warehouseId}
                onChange={setWarehouseId}
                placeholder="Depo seçin..."
              />
            </label>
            <label>
              Tedarikçi Cari
              <SearchableSelect
                options={suppliers}
                getId={(s) => s.id!}
                getLabel={(s) => s.companyName}
                value={supplierId}
                onChange={setSupplierId}
                placeholder="Tedarikçi seçin (opsiyonel)..."
              />
            </label>
          </div>

          <h4 style={{ marginTop: 'var(--space-4)' }}>Kalemler</h4>
          <table className="items-table">
            <thead>
              <tr>
                <th>Ürün</th>
                <th style={{ width: '140px' }}>Beklenen Miktar</th>
                <th style={{ width: '60px' }} />
              </tr>
            </thead>
            <tbody>
              {lines.map((line, idx) => (
                <tr key={idx}>
                  <td>
                    <SearchableSelect
                      options={products}
                      getId={(p) => p.id!}
                      getLabel={(p) => `${p.stockCode ?? ''} — ${p.productName}`}
                      value={line.productId}
                      onChange={(id) => setLines((prev) => prev.map((l, i) => (i === idx ? { ...l, productId: id } : l)))}
                      placeholder="Ürün seçin..."
                      tableCell
                    />
                  </td>
                  <td>
                    <input
                      type="number"
                      min={0}
                      value={line.expectedQty}
                      onChange={(e) => setLines((prev) => prev.map((l, i) => (i === idx ? { ...l, expectedQty: e.target.value } : l)))}
                    />
                  </td>
                  <td>
                    <button type="button" className="btn btn-secondary btn-sm" onClick={() => setLines((prev) => prev.filter((_, i) => i !== idx))}>
                      <Trash2 size={13} />
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <button
            type="button"
            className="btn btn-secondary btn-sm"
            style={{ marginTop: 'var(--space-2)' }}
            onClick={() => setLines((prev) => [...prev, { productId: '', expectedQty: '' }])}
          >
            <Plus size={13} /> Kalem Ekle
          </button>

          <div className="card-actions" style={{ marginTop: 'var(--space-4)' }}>
            <button type="button" className="btn btn-secondary" onClick={() => setShowNew(false)}>
              Vazgeç
            </button>
            <button type="button" className="btn btn-primary" disabled={saving} onClick={createHeader}>
              Oluştur
            </button>
          </div>
        </Modal>
      )}

      {chainDrawer && <RelatedDocumentsDrawer type="WMS_INBOUND" id={chainDrawer.id} onClose={() => setChainDrawer(null)} />}
    </div>
  )
}
