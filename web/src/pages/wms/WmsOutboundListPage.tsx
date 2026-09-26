import { confirmDialog } from '../../components/ConfirmDialog'
import { Ban, ChevronDown, FileSpreadsheet, ListChecks, Printer, Trash2, Truck } from 'lucide-react'
import { useNavigate } from 'react-router-dom'
import { useEffect, useRef, useState } from 'react'
import { apiClient } from '../../api/client'
import type { Driver, Warehouse, WmsOutboundHeader } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { PortalMenu } from '../../components/PortalMenu'
import { RelatedDocsCell, RelatedDocumentsDrawer } from '../../components/RelatedDocumentsDrawer'
import { SearchableSelect } from '../../components/SearchableSelect'
import { useNotification } from '../../layout/NotificationContext'
import { exportRowsAsCsv } from '../../utils/reportExport'

const STATUS_LABEL: Record<string, string> = { PENDING: 'BEKLEMEDE', STAGED: 'HAZIRLANDI', PICKING: 'TOPLANIYOR', PICKED: 'TOPLANDI', PACKED: 'PAKETLENDİ', DISPATCHED: 'SEVK EDİLDİ', CANCELLED: 'İPTAL' }
const STATUS_BADGE: Record<string, string> = {
  PENDING: 'status-badge-amber',
  STAGED: 'status-badge-blue',
  PICKING: 'status-badge-blue',
  PICKED: 'status-badge-blue',
  PACKED: 'status-badge-blue',
  DISPATCHED: 'status-badge-green',
  CANCELLED: 'status-badge-gray',
}

/**
 * bkz. PROGRESS madde 141 FAZ 3 - Sevkiyat Listesi (`/wms/outbound`). Kolonlar: WMS Sevk No,
 * Müşteri Cari, Çıkış Deposu, Lojistik & Taşıyıcı (Şoför/Plaka), Bağlı Belgeler, Durum, İşlemler
 * (`[Sevk Et]` → Modal: Şoför/Plaka seçimi). Şoför/Araç için AYRI bir ekran/tablo YOK - mevcut
 * `/inventory/drivers` (Driver) kaydı FK ile kullanılır.
 *
 * <p>bkz. PROGRESS madde 142 - manuel "+ Yeni Sevkiyat Ekle" KALDIRILDI: Sevkiyat kayıtları
 * ARTIK YALNIZCA Sipariş/İrsaliye üzerinden otomatik oluşur (bkz. madde 141 FAZ 4,
 * `WmsAutoDraftListener`) - backend `POST /api/wms/outbound` ucu KALDIRILMADI, yalnızca bu
 * sayfadaki manuel oluşturma UI'ı kaldırıldı. Sağ üst aksiyon alanına Mal Kabul Listesi'ndeki
 * AYNI "İşlemler ▾" (Excel/PDF) dropdown'ı eklendi.
 */
export function WmsOutboundListPage() {
  const { showNotification } = useNotification()
  const navigate = useNavigate()
  const [rows, setRows] = useState<WmsOutboundHeader[]>([])
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [drivers, setDrivers] = useState<Driver[]>([])
  const [chainDrawer, setChainDrawer] = useState<{ id: number } | null>(null)
  const [dispatchTarget, setDispatchTarget] = useState<WmsOutboundHeader | null>(null)
  const [saving, setSaving] = useState(false)
  const [busyId, setBusyId] = useState<number | null>(null)
  const [actionsOpen, setActionsOpen] = useState(false)
  const actionsRef = useRef<HTMLButtonElement>(null)

  const [dispatchDriverId, setDispatchDriverId] = useState<number | ''>('')
  const [dispatchPlate, setDispatchPlate] = useState('')

  const load = () => apiClient.get<WmsOutboundHeader[]>('/api/wms/outbound').then((r) => setRows(r.data))
  useEffect(() => {
    load()
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((r) => setWarehouses(r.data))
    apiClient.get<Driver[]>('/api/inventory/drivers').then((r) => setDrivers(r.data)).catch(() => {})
  }, [])

  // Aynı depodaki tüm BEKLEMEDEki sevkiyatları (ilk bekleyenin deposu) tek toplama dalgasında birleştirir.
  const createWave = async () => {
    const pending = rows.filter((r) => r.status === 'PENDING')
    if (pending.length === 0) {
      showNotification({ type: 'info', title: 'Dalga', message: 'Beklemede sevkiyat yok.' })
      return
    }
    const same = pending.filter((r) => r.warehouseId === pending[0].warehouseId)
    if (!(await confirmDialog(`${same.length} bekleyen sevkiyat (${pending[0].warehouseName ?? 'depo'}) tek dalgada toplanacak. Devam edilsin mi?`))) return
    try {
      const r = await apiClient.post<{ id: number }>('/api/wms/outbound/waves', { outboundIds: same.map((x) => x.id) })
      navigate(`/wms/picking/wave/${r.data.id}`)
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Dalga Oluşturulamadı', message: e.response?.data?.message ?? 'İşlem tamamlanamadı.' })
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
    if (!h.id || !await confirmDialog(`${h.outboundNo} silinsin mi?`)) return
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
  const carrierOf = (h: WmsOutboundHeader) => (h.driverName || h.vehiclePlate ? `${h.driverName ?? '-'} · ${h.vehiclePlate ?? '-'}` : '-')

  const exportCsv = () =>
    exportRowsAsCsv(
      `sevkiyat_listesi_${new Date().toISOString().slice(0, 10)}.csv`,
      ['WMS Sevk No', 'Müşteri Cari', 'Çıkış Deposu', 'Lojistik & Taşıyıcı', 'Durum'],
      rows.map((h) => [
        h.outboundNo ?? '',
        h.partyName ?? '',
        h.warehouseName ?? warehouseName(h.warehouseId),
        carrierOf(h),
        STATUS_LABEL[h.status ?? 'PENDING'],
      ]),
    )

  const columns: ColumnDef<WmsOutboundHeader>[] = [
    { key: 'outboundNo', header: 'WMS Sevk No', accessor: (h) => h.outboundNo ?? '', filterType: 'text', width: '170px' },
    { key: 'partyName', header: 'Müşteri Cari', accessor: (h) => h.partyName ?? '-', filterType: 'text' },
    { key: 'warehouseName', header: 'Çıkış Deposu', accessor: (h) => h.warehouseName ?? warehouseName(h.warehouseId), filterType: 'text' },
    {
      key: 'carrier',
      header: 'Lojistik & Taşıyıcı',
      accessor: carrierOf,
      render: (h) => carrierOf(h),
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
        breadcrumb={['Depo Lojistik', 'İşlemler', 'Sevkiyat Listesi']}
        title="Sevkiyat Listesi"
        badge={{ icon: Truck, text: `${rows.filter((r) => r.status === 'PENDING').length} Beklemede` }}
        actions={
          <div className="no-print" style={{ display: 'flex', gap: '0.5rem' }}>
            <button type="button" className="btn btn-secondary" onClick={createWave}>Bekleyenleri Dalgaya Al</button>
            <button ref={actionsRef} type="button" className="btn btn-secondary" onClick={() => setActionsOpen((v) => !v)}>
              İşlemler <ChevronDown size={14} />
            </button>
            <PortalMenu open={actionsOpen} anchorRef={actionsRef} onClose={() => setActionsOpen(false)} align="right" minWidth={200}>
              <button type="button" className="dropdown-item" onClick={() => { setActionsOpen(false); exportCsv() }}>
                <FileSpreadsheet size={14} /> Excel Export
              </button>
              <button type="button" className="dropdown-item" onClick={() => { setActionsOpen(false); window.print() }}>
                <Printer size={14} /> PDF Çıktısı Al
              </button>
            </PortalMenu>
          </div>
        }
      />

      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(h) => h.id!}
        searchPlaceholder="Sevkiyat fişi ara..."
        storageKey="table_wms_outbound_v1"
        emptyMessage="Henüz Sevkiyat fişi yok. Kayıtlar Sipariş/İrsaliye üzerinden otomatik oluşur."
        renderRowActions={(h) => (
          <div style={{ display: 'flex', gap: '0.25rem', justifyContent: 'center' }}>
            {['PENDING', 'PICKING', 'PICKED', 'PACKED'].includes(h.status ?? '') && (
              <button type="button" className="icon-btn" title="Toplama / Paketleme" onClick={() => navigate(`/wms/picking/${h.id}`)}>
                <ListChecks size={16} />
              </button>
            )}
            {['PICKED', 'PACKED'].includes(h.status ?? '') && (
              <button type="button" className="icon-btn" title="Sevk Et" onClick={() => openDispatch(h)}>
                <Truck size={16} />
              </button>
            )}
            {['PICKING', 'PICKED', 'PACKED'].includes(h.status ?? '') && (
              <button
                type="button"
                className="icon-btn"
                title="İptal Et (toplanan mal raflara döner)"
                onClick={async () => {
                  if (!await confirmDialog(`${h.outboundNo} iptal edilsin mi? Toplanan mal raflara geri döner.`)) return
                  await apiClient.post(`/api/wms/outbound/${h.id}/cancel`)
                  load()
                }}
              >
                <Ban size={16} />
              </button>
            )}
            {h.status === 'PENDING' && (
              <>
                {/* bkz. yönerge madde 1.4 / E - "Sevk Et" metin butonu → ikon-only + tooltip. */}
                <button type="button" className="icon-btn" title="Sevk Et" onClick={() => openDispatch(h)}>
                  <Truck size={16} />
                </button>
                <button type="button" className="icon-btn" title="Sil" disabled={busyId === h.id} onClick={() => deleteHeader(h)}>
                  <Trash2 size={16} />
                </button>
              </>
            )}
            {h.status === 'DISPATCHED' && (
              <button
                type="button"
                className="icon-btn"
                title="İptal Et (Ters Stok Hareketi)"
                onClick={async () => {
                  if (!await confirmDialog(`${h.outboundNo} iptal edilsin mi? Ters stok hareketi oluşturulur.`)) return
                  await apiClient.post(`/api/wms/outbound/${h.id}/cancel`)
                  load()
                }}
              >
                <Ban size={16} />
              </button>
            )}
          </div>
        )}
        actionsWidth="110px"
      />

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
