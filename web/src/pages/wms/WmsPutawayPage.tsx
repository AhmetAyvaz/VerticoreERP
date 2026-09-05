import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { WarehouseLocation, WmsInboundItem } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'
import { SearchableSelect } from '../../components/SearchableSelect'
import { useNotification } from '../../layout/NotificationContext'

/** bkz. PROGRESS madde 141 FAZ 2 - Lokasyon Yerleştirme (`/wms/putaway`): tamamlanmış Mal Kabul
 * fişlerinin, henüz gerçek rafa (hedef lokasyona) taşınmamış (staging'de bekleyen) kalemlerini
 * listeler; hedef lokasyon seçimi mevcut `WarehouseLocationService.adjustBalance` (madde 138)
 * ile staging'den gerçek lokasyona taşır - yeni bir bakiye mekanizması İCAT EDİLMEDİ. */
export function WmsPutawayPage() {
  const { showNotification } = useNotification()
  const [items, setItems] = useState<WmsInboundItem[]>([])
  // bkz. sınıf yorumu - `/api/inventory/warehouse-locations` `warehouseId` zorunlu kılar (her depo
  // kendi lokasyon setine sahiptir); depo başına ayrı sorgulanıp burada birleştirilir.
  const [locationsByWarehouse, setLocationsByWarehouse] = useState<Record<number, WarehouseLocation[]>>({})
  const [busyId, setBusyId] = useState<number | null>(null)
  const [targetByItem, setTargetByItem] = useState<Record<number, number | ''>>({})

  const load = () => apiClient.get<WmsInboundItem[]>('/api/wms/inbound/putaway/pending').then((r) => setItems(r.data))
  useEffect(() => {
    load()
  }, [])

  useEffect(() => {
    const warehouseIds = Array.from(new Set(items.map((it) => it.warehouseId).filter((id): id is number => !!id)))
    const missing = warehouseIds.filter((id) => !(id in locationsByWarehouse))
    if (missing.length === 0) return
    Promise.all(missing.map((id) => apiClient.get<WarehouseLocation[]>('/api/inventory/warehouse-locations', { params: { warehouseId: id } })))
      .then((results) => {
        setLocationsByWarehouse((prev) => {
          const next = { ...prev }
          missing.forEach((id, idx) => (next[id] = results[idx].data))
          return next
        })
      })
      .catch(() => {})
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [items])

  const confirmPutaway = async (item: WmsInboundItem) => {
    const targetLocationId = targetByItem[item.id!]
    if (!targetLocationId) {
      showNotification({ type: 'error', title: 'Doğrulama', message: 'Hedef lokasyon seçilmelidir.' })
      return
    }
    setBusyId(item.id!)
    try {
      await apiClient.post('/api/wms/inbound/putaway', { itemId: item.id, targetLocationId })
      showNotification({ type: 'success', title: 'Yerleştirildi', message: 'Ürün hedef lokasyona taşındı.' })
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Yerleştirilemedi' })
    } finally {
      setBusyId(null)
    }
  }

  const columns: ColumnDef<WmsInboundItem>[] = [
    { key: 'warehouseName', header: 'Depo', accessor: (it) => it.warehouseName ?? '-', filterType: 'text', width: '160px' },
    { key: 'productName', header: 'Ürün', accessor: (it) => it.productName ?? `#${it.productId}`, filterType: 'text' },
    { key: 'acceptedQty', header: 'Miktar', accessor: (it) => it.acceptedQty ?? 0, width: '120px' },
    { key: 'unit', header: 'Birim', accessor: (it) => it.unit ?? 'ADET', width: '100px' },
  ]

  return (
    <div>
      <PageHeader breadcrumb={['Depo ve Lojistik Yönetimi', 'İşlemler', 'Lokasyon Yerleştirme']} title="Lokasyon Yerleştirme" />
      <DataTable
        rows={items}
        columns={columns}
        getRowId={(it) => it.id!}
        searchPlaceholder="Ürün ara..."
        storageKey="table_wms_putaway_v1"
        emptyMessage="Yerleştirme bekleyen kalem yok."
        renderRowActions={(it) => (
          <div style={{ display: 'flex', gap: '0.4rem', alignItems: 'center' }}>
            <SearchableSelect
              options={it.warehouseId ? (locationsByWarehouse[it.warehouseId] ?? []) : []}
              getId={(l) => l.id!}
              getLabel={(l) => l.code}
              value={targetByItem[it.id!] ?? ''}
              onChange={(id) => setTargetByItem((prev) => ({ ...prev, [it.id!]: id }))}
              placeholder="Hedef lokasyon..."
              tableCell
            />
            <button type="button" className="btn btn-primary btn-sm" disabled={busyId === it.id} onClick={() => confirmPutaway(it)}>
              Yerleştir
            </button>
          </div>
        )}
        actionsWidth="320px"
      />
    </div>
  )
}
