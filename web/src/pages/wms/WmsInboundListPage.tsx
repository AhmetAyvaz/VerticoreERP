import { confirmDialog, alertDialog } from '../../components/ConfirmDialog'
import { ChevronDown, FileSpreadsheet, PackageCheck, Printer, Trash2, XCircle } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Warehouse, WmsInboundHeader } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'
import { PortalMenu } from '../../components/PortalMenu'
import { RelatedDocsCell, RelatedDocumentsDrawer } from '../../components/RelatedDocumentsDrawer'
import { WmsInboundItemsCell } from '../../components/WmsInboundItemsCell'
import { exportRowsAsCsv } from '../../utils/reportExport'

// bkz. PROGRESS madde 180 - canlı bulgu: PARTIAL'ın (eksik teslimat) simetriği OVER_RECEIVED
// (fazla teslimat, yalnızca depo görevlisinin açık "Fazla Kabul" onayıyla oluşur).
const STATUS_LABEL: Record<string, string> = {
  PENDING: 'BEKLEMEDE',
  PARTIAL: 'KISMİ TAMAMLANDI',
  COMPLETED: 'TAMAMLANDI',
  OVER_RECEIVED: 'FAZLA KABUL',
  CANCELLED: 'İPTAL',
}
const STATUS_BADGE: Record<string, string> = {
  PENDING: 'status-badge-amber',
  PARTIAL: 'status-badge-blue',
  COMPLETED: 'status-badge-green',
  OVER_RECEIVED: 'status-badge-red',
  CANCELLED: 'status-badge-gray',
}

/**
 * bkz. PROGRESS madde 141 FAZ 2 - Mal Kabul Listesi (`/wms/inbound`). Kolonlar: WMS Kabul No,
 * Tedarikçi Cari, Hedef Depo, Kalemler (hover + tıkla-aç modal), Bağlı Belgeler (madde 118'deki AYNI
 * `RelatedDocsCell`/`RelatedDocumentsDrawer` bileşenleri, `type="WMS_INBOUND"`), Durum, İşlemler
 * (`[Mal Kabul Yap]` → AYRI TAM SAYFA `/wms/inbound/process/:id`, drawer/modal DEĞİL).
 *
 * <p>bkz. PROGRESS madde 142 - manuel "+ Yeni Mal Kabul Ekle" KALDIRILDI: Mal Kabul kayıtları
 * ARTIK YALNIZCA Sipariş/İrsaliye üzerinden otomatik oluşur (bkz. madde 141 FAZ 4,
 * `WmsAutoDraftListener`) - backend `POST /api/wms/inbound` ucu KALDIRILMADI (destek/otomasyon
 * için geçerliliğini korur), yalnızca bu sayfadaki manuel oluşturma UI'ı kaldırıldı. Sağ üst
 * aksiyon alanına, `ReorderAlertsPage.tsx`'teki (madde 125) KANITLANMIŞ "İşlemler ▾" deseniyle
 * (kütüphanesiz Excel/PDF: CSV indirme + `window.print()`) bir dropdown eklendi.
 */
export function WmsInboundListPage() {
  const navigate = useNavigate()
  const [rows, setRows] = useState<WmsInboundHeader[]>([])
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [chainDrawer, setChainDrawer] = useState<{ id: number } | null>(null)
  const [busyId, setBusyId] = useState<number | null>(null)
  const [actionsOpen, setActionsOpen] = useState(false)
  const actionsRef = useRef<HTMLButtonElement>(null)

  const load = () => apiClient.get<WmsInboundHeader[]>('/api/wms/inbound').then((r) => setRows(r.data))
  useEffect(() => {
    load()
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((r) => setWarehouses(r.data))
  }, [])

  const deleteHeader = async (h: WmsInboundHeader) => {
    if (!h.id || !await confirmDialog(`${h.inboundNo} silinsin mi?`)) return
    setBusyId(h.id)
    try {
      await apiClient.delete(`/api/wms/inbound/${h.id}`)
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      void alertDialog(e.response?.data?.message ?? 'Silinemedi')
    } finally {
      setBusyId(null)
    }
  }

  const warehouseName = (id?: number) => warehouses.find((w) => w.id === id)?.warehouseName ?? (id ? `#${id}` : '-')
  const contentSummary = (h: WmsInboundHeader) =>
    h.items.map((it) => `${it.productName ?? '#' + it.productId}: ${it.acceptedQty ?? 0}/${it.expectedQty}`).join(', ')

  const exportCsv = () =>
    exportRowsAsCsv(
      `mal_kabul_listesi_${new Date().toISOString().slice(0, 10)}.csv`,
      ['WMS Kabul No', 'Tedarikçi Cari', 'Hedef Depo', 'Kalemler', 'Durum'],
      rows.map((h) => [
        h.inboundNo ?? '',
        h.partyName ?? '',
        h.warehouseName ?? warehouseName(h.warehouseId),
        contentSummary(h),
        STATUS_LABEL[h.status ?? 'PENDING'],
      ]),
    )

  const columns: ColumnDef<WmsInboundHeader>[] = [
    { key: 'inboundNo', header: 'WMS Kabul No', accessor: (h) => h.inboundNo ?? '', filterType: 'text', width: '170px' },
    { key: 'partyName', header: 'Tedarikçi Cari', accessor: (h) => h.partyName ?? '-', filterType: 'text' },
    { key: 'warehouseName', header: 'Hedef Depo', accessor: (h) => h.warehouseName ?? warehouseName(h.warehouseId), filterType: 'text' },
    {
      // bkz. kullanıcı talebi - "İçerik Özet" -> "Kalemler"; hover'da küçük bir özet
      // popover'ı, tıklayınca tam modal (Yevmiye Listesi "Satır (Hesaplar)" ile AYNI desen).
      key: 'contentSummary',
      header: 'Kalemler',
      accessor: contentSummary,
      render: (h) => <WmsInboundItemsCell items={h.items} title={h.inboundNo} />,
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
        breadcrumb={['Depo Lojistik', 'İşlemler', 'Mal Kabul Listesi']}
        title="Mal Kabul Listesi"
        badge={{ icon: PackageCheck, text: `${rows.filter((r) => r.status === 'PENDING').length} Beklemede` }}
        actions={
          <div className="no-print" style={{ display: 'flex', gap: '0.5rem' }}>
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
        searchPlaceholder="Mal Kabul fişi ara..."
        storageKey="table_wms_inbound_v1"
        emptyMessage="Henüz Mal Kabul fişi yok. Kayıtlar Sipariş/İrsaliye üzerinden otomatik oluşur."
        renderRowActions={(h) => (
          // bkz. kullanıcı talebi - metin butonları yerine, Fatura Listesi ile TUTARLI
          // ikon-only aksiyon butonları (title tooltip'i ile).
          <div style={{ display: 'flex', gap: '0.3rem', flexWrap: 'wrap' }}>
            {h.status === 'PENDING' && (
              <>
                <button type="button" title="Mal Kabul Yap" onClick={() => navigate(`/wms/inbound/process/${h.id}`)}>
                  <PackageCheck size={16} />
                </button>
                <button type="button" title="Sil" disabled={busyId === h.id} onClick={() => deleteHeader(h)}>
                  <Trash2 size={16} />
                </button>
              </>
            )}
            {(h.status === 'COMPLETED' || h.status === 'PARTIAL' || h.status === 'OVER_RECEIVED') && (
              <button
                type="button"
                title="İptal Et"
                onClick={async () => {
                  if (!await confirmDialog(`${h.inboundNo} iptal edilsin mi? Ters stok hareketi oluşturulur.`)) return
                  await apiClient.post(`/api/wms/inbound/${h.id}/cancel`)
                  load()
                }}
              >
                <XCircle size={16} />
              </button>
            )}
          </div>
        )}
        actionsWidth="120px"
      />

      {chainDrawer && <RelatedDocumentsDrawer type="WMS_INBOUND" id={chainDrawer.id} onClose={() => setChainDrawer(null)} />}
    </div>
  )
}
