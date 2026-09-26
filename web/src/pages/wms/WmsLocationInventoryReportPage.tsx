import { MapPin } from 'lucide-react'
import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { Warehouse } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'
import { SearchableSelect } from '../../components/SearchableSelect'
import { UnitText } from '../../hooks/useUnitLabel'

interface LocationInventoryRow {
  warehouseId: number
  warehouseName: string
  locationId: number
  locationCode: string
  locationType: string
  productId: number
  productName?: string
  unit?: string
  quantity: number
}

/** bkz. PROGRESS madde 141 FAZ 5 - Lokasyon Stok Raporu (`/wms/reports/location-inventory`):
 * lokasyon × ürün bakiye dökümü (mevcut `StockByLocationRepository`, madde 138). */
export function WmsLocationInventoryReportPage() {
  const [rows, setRows] = useState<LocationInventoryRow[]>([])
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [warehouseId, setWarehouseId] = useState<number | ''>('')

  useEffect(() => {
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((r) => setWarehouses(r.data))
  }, [])

  useEffect(() => {
    apiClient
      .get<LocationInventoryRow[]>('/api/wms/reports/location-inventory', { params: warehouseId ? { warehouseId } : {} })
      .then((r) => setRows(r.data))
  }, [warehouseId])

  const columns: ColumnDef<LocationInventoryRow>[] = [
    { key: 'warehouseName', header: 'Depo', accessor: (r) => r.warehouseName, filterType: 'text' },
    { key: 'locationCode', header: 'Lokasyon', accessor: (r) => r.locationCode, filterType: 'text', width: '160px' },
    { key: 'locationType', header: 'Tip', accessor: (r) => r.locationType, width: '100px' },
    { key: 'productName', header: 'Ürün', accessor: (r) => r.productName ?? `#${r.productId}`, filterType: 'text' },
    {
      key: 'quantity',
      header: 'Miktar',
      accessor: (r) => r.quantity,
      width: '140px',
      render: (r) => (
        <span style={{ textAlign: 'right', display: 'block' }}>
          {r.quantity} <UnitText code={r.unit} />
        </span>
      ),
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Depo Lojistik', 'Raporlar', 'Lokasyon Stok Raporu']}
        title="Lokasyon Stok Raporu"
        badge={{ icon: MapPin, text: `${rows.length} Kayıt` }}
      />
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => `${r.locationId}-${r.productId}`}
        searchPlaceholder="Lokasyon/ürün ara..."
        storageKey="table_wms_location_inventory_v1"
        emptyMessage="Bakiyeli lokasyon bulunamadı."
        /* bkz. PROGRESS madde 144/8 - depo seçici sağ üst aksiyon alanından tablo filtre
         * çubuğuna (arama + Diğer Filtreler yanına) taşındı. */
        toolbarLeading={
          <SearchableSelect
            options={warehouses}
            getId={(w) => w.id!}
            getLabel={(w) => w.warehouseName}
            value={warehouseId}
            onChange={setWarehouseId}
            placeholder="Tüm depolar"
          />
        }
      />
    </div>
  )
}
