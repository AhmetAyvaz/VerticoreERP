import { Building2 } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { WmsInboundItem } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'
import { WmsPutawayScanModal } from '../../components/WmsPutawayScanModal'
import { useUnitLabel } from '../../hooks/useUnitLabel'

/**
 * bkz. UI/UX Yeniden Tasarım Paketi madde 10 - Lokasyon Yerleştirme'nin İKİ SEVİYELİ akışının ALT
 * (detay) seviyesi (`/wms/putaway/:headerId`) - `WmsPutawayListPage.tsx`'teki bir başlığa
 * tıklanınca açılır. O başlığın TÜM bekleyen kalemlerini listeler; her kalemin "Yerleştir"i barkod
 * okutmalı atama modalını açar (bkz. WmsPutawayScanModal.tsx). Eski (madde 10 öncesi) tek-seviyeli,
 * dropdown-seçimli akış TAMAMEN kaldırıldı - artık yalnızca barkod okutmalı atama var.
 */
export function WmsPutawayPage() {
  const unitLabel = useUnitLabel()
  const { headerId: headerIdParam } = useParams()
  const headerId = Number(headerIdParam)
  const navigate = useNavigate()
  const [items, setItems] = useState<WmsInboundItem[]>([])
  const [loaded, setLoaded] = useState(false)
  const [scanItem, setScanItem] = useState<WmsInboundItem | null>(null)

  const load = () =>
    apiClient.get<WmsInboundItem[]>('/api/wms/inbound/putaway/pending', { params: { headerId } }).then((r) => {
      setItems(r.data)
      setLoaded(true)
    })
  useEffect(() => {
    load()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [headerId])

  useEffect(() => {
    // bkz. sınıf yorumu - bu başlığın son kalemi de yerleştirilince liste sayfasına dön.
    if (loaded && items.length === 0) navigate('/wms/putaway')
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [loaded, items.length])

  const columns: ColumnDef<WmsInboundItem>[] = [
    { key: 'productName', header: 'Ürün', accessor: (it) => it.productName ?? `#${it.productId}`, filterType: 'text' },
    { key: 'acceptedQty', header: 'Bekleyen Miktar', accessor: (it) => it.acceptedQty ?? 0, width: '150px' },
    { key: 'unit', header: 'Birim', accessor: (it) => unitLabel(it.unit, 'ADET'), width: '100px' },
  ]

  const inboundNo = items[0]?.inboundNo ?? `#${headerId}`
  const partyName = items[0]?.partyName

  return (
    <div>
      <PageHeader
        breadcrumb={['Depo Lojistik', 'İşlemler', 'Lokasyon Yerleştirme', inboundNo]}
        title={`Lokasyon Yerleştirme: ${inboundNo}`}
        badge={partyName ? { icon: Building2, text: partyName } : undefined}
      />
      <DataTable
        rows={items}
        columns={columns}
        getRowId={(it) => it.id!}
        searchPlaceholder="Ürün ara..."
        storageKey="table_wms_putaway_detail_v1"
        emptyMessage="Bu fişte yerleştirme bekleyen kalem kalmadı."
        renderRowActions={(it) => (
          <button type="button" className="btn btn-primary btn-sm" onClick={() => setScanItem(it)}>
            Yerleştir
          </button>
        )}
        actionsWidth="140px"
      />

      {scanItem && (
        <WmsPutawayScanModal
          item={scanItem}
          onClose={() => setScanItem(null)}
          onDone={() => {
            setScanItem(null)
            load()
          }}
        />
      )}
    </div>
  )
}
