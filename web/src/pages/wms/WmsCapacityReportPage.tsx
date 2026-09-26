import { Warehouse } from 'lucide-react'
import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'

interface CapacityRow {
  warehouseId: number
  warehouseName: string
  totalLocations: number
  occupiedLocations: number
  occupancyPct: number
}

/** bkz. PROGRESS madde 141 FAZ 5 - Depo Doluluk Raporu (`/wms/reports/capacity`): depo bazında
 * toplam lokasyon sayısı, dolu/boş lokasyon oranı (mevcut `stock_by_location`/
 * `warehouse_locations` tablolarından, madde 138). */
export function WmsCapacityReportPage() {
  const [rows, setRows] = useState<CapacityRow[]>([])

  useEffect(() => {
    apiClient.get<CapacityRow[]>('/api/wms/reports/capacity').then((r) => setRows(r.data))
  }, [])

  const columns: ColumnDef<CapacityRow>[] = [
    { key: 'warehouseName', header: 'Depo', accessor: (r) => r.warehouseName, filterType: 'text' },
    { key: 'totalLocations', header: 'Toplam Lokasyon', accessor: (r) => r.totalLocations, width: '160px' },
    { key: 'occupiedLocations', header: 'Dolu Lokasyon', accessor: (r) => r.occupiedLocations, width: '160px' },
    {
      key: 'occupancyPct',
      header: 'Doluluk Oranı',
      accessor: (r) => r.occupancyPct,
      width: '220px',
      render: (r) => (
        <div style={{ display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
          <div style={{ flex: 1, height: '8px', background: 'var(--color-border)', borderRadius: '4px', overflow: 'hidden' }}>
            <div style={{ width: `${Math.min(r.occupancyPct, 100)}%`, height: '100%', background: 'var(--color-primary, #2563eb)' }} />
          </div>
          <span>%{r.occupancyPct}</span>
        </div>
      ),
    },
  ]

  return (
    <div>
      <PageHeader breadcrumb={['Depo Lojistik', 'Raporlar', 'Depo Doluluk Raporu']} title="Depo Doluluk Raporu" badge={{ icon: Warehouse, text: `${rows.length} Depo` }} />
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => r.warehouseId}
        searchPlaceholder="Depo ara..."
        storageKey="table_wms_capacity_v1"
        emptyMessage="Lokasyon tanımlı depo bulunamadı."
      />
    </div>
  )
}
