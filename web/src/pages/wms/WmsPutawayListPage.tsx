import { ListOrdered } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { WmsPutawayHeader } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'

/**
 * bkz. UI/UX Yeniden Tasarım Paketi madde 10 - Lokasyon Yerleştirme'nin İKİ SEVİYELİ akışının ÜST
 * (liste) seviyesi - `WmsInboundListPage.tsx` (Mal Kabul) ile AYNI liste→detay deseni: tamamlanmış,
 * henüz tam yerleştirilmemiş Mal Kabul başlıklarını (Sipariş No/Cari/Depo/Tarih/bekleyen kalem)
 * satır bazında gösterir; bir satıra tıklanınca o başlığın kalem listesi (`WmsPutawayPage.tsx`,
 * artık DETAY sayfası) açılır.
 */
export function WmsPutawayListPage() {
  const navigate = useNavigate()
  const [headers, setHeaders] = useState<WmsPutawayHeader[]>([])

  useEffect(() => {
    apiClient.get<WmsPutawayHeader[]>('/api/wms/inbound/putaway/headers').then((r) => setHeaders(r.data))
  }, [])

  const columns: ColumnDef<WmsPutawayHeader>[] = [
    {
      key: 'inboundNo',
      header: 'Sipariş No',
      accessor: (h) => h.inboundNo ?? `#${h.headerId}`,
      filterType: 'text',
      width: '160px',
      render: (h) => (
        <button type="button" className="doc-number-badge" onClick={() => navigate(`/wms/putaway/${h.headerId}`)}>
          {h.inboundNo ?? `#${h.headerId}`}
        </button>
      ),
    },
    { key: 'partyName', header: 'Cari', accessor: (h) => h.partyName ?? '-', filterType: 'text' },
    { key: 'warehouseName', header: 'Depo', accessor: (h) => h.warehouseName ?? '-', filterType: 'text', width: '160px' },
    { key: 'completedAt', header: 'Tarih', accessor: (h) => (h.completedAt ?? '').slice(0, 10), width: '130px' },
    {
      key: 'pendingItemCount',
      header: 'Bekleyen Kalem',
      accessor: (h) => h.pendingItemCount,
      filterType: 'numberRange',
      width: '150px',
    },
    {
      key: 'pendingQtyTotal',
      header: 'Bekleyen Miktar',
      accessor: (h) => h.pendingQtyTotal,
      filterType: 'numberRange',
      width: '150px',
    },
  ]

  return (
    <div>
      <PageHeader breadcrumb={['Depo Lojistik', 'İşlemler', 'Lokasyon Yerleştirme']} title="Lokasyon Yerleştirme" badge={{ icon: ListOrdered, text: `${headers.length} Kayıt` }} />
      <DataTable
        rows={headers}
        columns={columns}
        getRowId={(h) => h.headerId}
        searchPlaceholder="Sipariş no / cari ara..."
        storageKey="table_wms_putaway_headers_v1"
        emptyMessage="Yerleştirme bekleyen Mal Kabul fişi yok."
      />
    </div>
  )
}
