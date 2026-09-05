import { Plus, Send, Trash2 } from 'lucide-react'
import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { Customer, Driver, Product, Warehouse, WmsOutboundHeader } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { RelatedDocsCell, RelatedDocumentsDrawer } from '../../components/RelatedDocumentsDrawer'
import { SearchableSelect } from '../../components/SearchableSelect'
import { useNotification } from '../../layout/NotificationContext'

const STATUS_LABEL: Record<string, string> = { PENDING: 'BEKLEMEDE', STAGED: 'HAZIRLANDI', DISPATCHED: 'SEVK EDİLDİ', CANCELLED: 'İPTAL' }
const STATUS_BADGE: Record<string, string> = {
  PENDING: 'status-badge-amber',
  STAGED: 'status-badge-blue',
  DISPATCHED: 'status-badge-green',
  CANCELLED: 'status-badge-gray',
}

type DraftLine = { productId: number | ''; expectedQty: string }

/**
 * bkz. PROGRESS madde 141 FAZ 3 - Sevkiyat Listesi (`/wms/outbound`). Kolonlar: WMS Sevk No,
 * Müşteri Cari, Çıkış Deposu, Lojistik & Taşıyıcı (Şoför/Plaka), Bağlı Belgeler, Durum, İşlemler
 * (`[Sevk Et]` → Modal: Şoför/Plaka seçimi). Şoför/Araç için AYRI bir ekran/tablo YOK - mevcut
 * `/inventory/drivers` (Driver) kaydı FK ile kullanılır.
 */
export function WmsOutboundListPage() {
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<WmsOutboundHeader[]>([])
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [customers, setCustomers] = useState<Customer[]>([])
  const [drivers, setDrivers] = useState<Driver[]>([])
  const [products, setProducts] = useState<Product[]>([])
  const [chainDrawer, setChainDrawer] = useState<{ id: number } | null>(null)
  const [showNew, setShowNew] = useState(false)
  const [dispatchTarget, setDispatchTarget] = useState<WmsOutboundHeader | null>(null)
  const [saving, setSaving] = useState(false)
  const [busyId, setBusyId] = useState<number | null>(null)

  const [warehouseId, setWarehouseId] = useState<number | ''>('')
  const [customerId, setCustomerId] = useState<number | ''>('')
  const [lines, setLines] = useState<DraftLine[]>([{ productId: '', expectedQty: '' }])
  const [dispatchDriverId, setDispatchDriverId] = useState<number | ''>('')
  const [dispatchPlate, setDispatchPlate] = useState('')

  const load = () => apiClient.get<WmsOutboundHeader[]>('/api/wms/outbound').then((r) => setRows(r.data))
  useEffect(() => {
    load()
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((r) => setWarehouses(r.data))
    apiClient.get<Customer[]>('/api/sales/customers').then((r) => setCustomers(r.data)).catch(() => {})
    apiClient.get<Driver[]>('/api/inventory/drivers').then((r) => setDrivers(r.data)).catch(() => {})
    apiClient.get<Product[]>('/api/inventory/products').then((r) => setProducts(r.data))
  }, [])

  const resetForm = () => {
    setWarehouseId('')
    setCustomerId('')
    setLines([{ productId: '', expectedQty: '' }])
  }

  const createHeader = async () => {
    if (!warehouseId) {
      showNotification({ type: 'error', title: 'Doğrulama', message: 'Çıkış Deposu seçilmelidir.' })
      return
    }
    const items = lines.filter((l) => l.productId !== '' && Number(l.expectedQty) > 0)
      .map((l) => ({ productId: l.productId, expectedQty: Number(l.expectedQty) }))
    if (items.length === 0) {
      showNotification({ type: 'error', title: 'Doğrulama', message: 'En az bir kalem (ürün + miktar) girilmelidir.' })
      return
    }
    setSaving(true)
    try {
      const res = await apiClient.post<WmsOutboundHeader>('/api/wms/outbound', {
        warehouseId,
        partyType: customerId ? 'CUSTOMER' : undefined,
        partyId: customerId || undefined,
        items,
      })
      showNotification({ type: 'success', title: 'Sevkiyat Fişi Oluşturuldu', message: `${res.data.outboundNo} beklemede.` })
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

  const openDispatch = (h: WmsOutboundHeader) => {
    setDispatchTarget(h)
    setDispatchDriverId('')
    setDispatchPlate('')
  }

  const confirmDispatch = async () => {
    if (!dispatchTarget) return
    setSaving(true)
    try {
      await apiClient.post(`/api/wms/outbound/${dispatchTarget.id}/dispatch`, {
        driverId: dispatchDriverId || undefined,
        vehiclePlate: dispatchPlate || undefined,
      })
      showNotification({ type: 'success', title: 'Sevk Edildi', message: 'Depo stoğu güncellendi.' })
      setDispatchTarget(null)
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Sevk edilemedi' })
    } finally {
      setSaving(false)
    }
  }

  const deleteHeader = async (h: WmsOutboundHeader) => {
    if (!h.id || !window.confirm(`${h.outboundNo} silinsin mi?`)) return
    setBusyId(h.id)
    try {
      await apiClient.delete(`/api/wms/outbound/${h.id}`)
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Silinemedi' })
    } finally {
      setBusyId(null)
    }
  }

  const warehouseName = (id?: number) => warehouses.find((w) => w.id === id)?.warehouseName ?? (id ? `#${id}` : '-')

  const columns: ColumnDef<WmsOutboundHeader>[] = [
    { key: 'outboundNo', header: 'WMS Sevk No', accessor: (h) => h.outboundNo ?? '', filterType: 'text', width: '170px' },
    { key: 'partyName', header: 'Müşteri Cari', accessor: (h) => h.partyName ?? '-', filterType: 'text' },
    { key: 'warehouseName', header: 'Çıkış Deposu', accessor: (h) => h.warehouseName ?? warehouseName(h.warehouseId), filterType: 'text' },
    {
      key: 'carrier',
      header: 'Lojistik & Taşıyıcı',
      accessor: (h) => `${h.driverName ?? ''} ${h.vehiclePlate ?? ''}`.trim(),
      render: (h) => (h.driverName || h.vehiclePlate ? `${h.driverName ?? '-'} · ${h.vehiclePlate ?? '-'}` : '-'),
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
        breadcrumb={['Depo ve Lojistik Yönetimi', 'İşlemler', 'Sevkiyat Listesi']}
        title="Sevkiyat Listesi"
        subtitle={`${rows.filter((r) => r.status === 'PENDING').length} beklemede`}
        actions={
          <button type="button" className="btn btn-primary" onClick={() => setShowNew(true)}>
            <Plus size={16} /> Yeni Sevkiyat Ekle
          </button>
        }
      />

      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(h) => h.id!}
        searchPlaceholder="Sevkiyat fişi ara..."
        storageKey="table_wms_outbound_v1"
        emptyMessage="Henüz Sevkiyat fişi yok."
        renderRowActions={(h) => (
          <div style={{ display: 'flex', gap: '0.3rem', flexWrap: 'wrap' }}>
            {h.status === 'PENDING' && (
              <>
                <button type="button" className="btn btn-primary btn-sm" onClick={() => openDispatch(h)}>
                  <Send size={13} /> Sevk Et
                </button>
                <button type="button" className="btn btn-secondary btn-sm" disabled={busyId === h.id} onClick={() => deleteHeader(h)}>
                  <Trash2 size={13} />
                </button>
              </>
            )}
            {h.status === 'DISPATCHED' && (
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                onClick={async () => {
                  if (!window.confirm(`${h.outboundNo} iptal edilsin mi? Ters stok hareketi oluşturulur.`)) return
                  await apiClient.post(`/api/wms/outbound/${h.id}/cancel`)
                  load()
                }}
              >
                İptal
              </button>
            )}
          </div>
        )}
        actionsWidth="200px"
      />

      {showNew && (
        <Modal title="Yeni Sevkiyat Fişi" onClose={() => setShowNew(false)} wide>
          <div className="form-grid-2">
            <label>
              Çıkış Deposu <span style={{ color: 'var(--color-danger)' }}>*</span>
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
              Müşteri Cari
              <SearchableSelect
                options={customers}
                getId={(c) => c.id!}
                getLabel={(c) => c.companyName}
                value={customerId}
                onChange={setCustomerId}
                placeholder="Müşteri seçin (opsiyonel)..."
              />
            </label>
          </div>

          <h4 style={{ marginTop: 'var(--space-4)' }}>Kalemler</h4>
          <table className="items-table">
            <thead>
              <tr>
                <th>Ürün</th>
                <th style={{ width: '140px' }}>Miktar</th>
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

      {dispatchTarget && (
        <Modal title={`Sevk Et - ${dispatchTarget.outboundNo}`} onClose={() => setDispatchTarget(null)}>
          <div className="form-grid-2">
            <label>
              Şoför
              <SearchableSelect
                options={drivers}
                getId={(d) => d.id!}
                getLabel={(d) => `${d.driverFullName} (${d.defaultPlate})`}
                value={dispatchDriverId}
                onChange={(id) => {
                  setDispatchDriverId(id)
                  const d = drivers.find((x) => x.id === id)
                  if (d) setDispatchPlate(d.defaultPlate)
                }}
                placeholder="Şoför seçin (opsiyonel)..."
              />
            </label>
            <label>
              Plaka
              <input value={dispatchPlate} onChange={(e) => setDispatchPlate(e.target.value)} placeholder="34 ABC 123" />
            </label>
          </div>
          <div className="card-actions" style={{ marginTop: 'var(--space-4)' }}>
            <button type="button" className="btn btn-secondary" onClick={() => setDispatchTarget(null)}>
              Vazgeç
            </button>
            <button type="button" className="btn btn-primary" disabled={saving} onClick={confirmDispatch}>
              Sevk Et
            </button>
          </div>
        </Modal>
      )}

      {chainDrawer && <RelatedDocumentsDrawer type="WMS_OUTBOUND" id={chainDrawer.id} onClose={() => setChainDrawer(null)} />}
    </div>
  )
}
