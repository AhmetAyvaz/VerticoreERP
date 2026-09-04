import { useEffect, useMemo, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Warehouse, WarehouseLocation } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { FormSectionCard } from '../../components/FormSectionCard'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'

/**
 * bkz. PROGRESS madde 138 - "Depo Lokasyon Listesi" (STOK > TANIMLAMALAR). Cari Tanımlama tarzı
 * dikey bloklu tanım sayfası: (1) Tekil Lokasyon Tanımlama, (2) Toplu Lokasyon Sihirbazı,
 * (3) Tanımlı Lokasyon Ağacı. Lokasyonlar arası miktar hareketleri artık burada DEĞİL, Merkezi
 * Stok Fişi (Depo İçi Lokasyon Transferi) üzerinden yapılır (eski "Yerleştirme/Taşıma" bloğu kaldırıldı).
 */

const LOCATION_TYPES = ['ZONE', 'AISLE', 'RACK', 'CABINET', 'DRAWER', 'BIN']
const TYPE_LABEL: Record<string, string> = {
  ZONE: 'Zone (Bölge)',
  AISLE: 'Aisle (Koridor)',
  RACK: 'Rack (Raf)',
  CABINET: 'Cabinet (Dolap)',
  DRAWER: 'Drawer (Çekmece)',
  BIN: 'Bin (Göz)',
}

export function WarehouseLocationsPage() {
  const { showNotification } = useNotification()
  const [searchParams] = useSearchParams()
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [whId, setWhId] = useState<number | ''>(searchParams.get('warehouseId') ? Number(searchParams.get('warehouseId')) : '')
  const [locs, setLocs] = useState<WarehouseLocation[]>([])

  const [single, setSingle] = useState({ parentId: '' as number | '', code: '', locationType: 'BIN', isPickable: true })
  const [wizard, setWizard] = useState({
    zones: 'A,B',
    aisleFrom: '1',
    aisleTo: '5',
    rackFrom: '1',
    rackTo: '4',
    binFrom: '1',
    binTo: '3',
    separator: '-',
    pad: '2',
    locationType: 'BIN',
    isPickable: true,
  })

  useEffect(() => {
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((r) => {
      setWarehouses(r.data)
      if (whId === '' && r.data[0]?.id) setWhId(r.data[0].id)
    })
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  const loadLocs = () => {
    if (!whId) {
      setLocs([])
      return
    }
    apiClient.get<WarehouseLocation[]>('/api/inventory/warehouse-locations', { params: { warehouseId: whId } }).then((r) => setLocs(r.data))
  }
  useEffect(loadLocs, [whId])

  const codeByLoc = useMemo(() => new Map(locs.map((l) => [l.id, l.code])), [locs])

  const addSingle = async () => {
    if (!whId || !single.code.trim()) {
      showNotification({ type: 'error', title: 'Eksik', message: 'Depo ve Lokasyon Kodu zorunludur.' })
      return
    }
    try {
      await apiClient.post('/api/inventory/warehouse-locations', {
        warehouseId: whId,
        parentId: single.parentId || undefined,
        code: single.code.trim(),
        locationType: single.locationType,
        isPickable: single.isPickable,
      })
      showNotification({ type: 'success', title: 'Eklendi', message: `${single.code.trim()} lokasyonu tanımlandı.` })
      setSingle({ parentId: '', code: '', locationType: 'BIN', isPickable: true })
      loadLocs()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Lokasyon eklenemedi' })
    }
  }

  const zoneList = wizard.zones.split(',').map((z) => z.trim()).filter(Boolean)
  const rng = (a: string, b: string) => {
    const lo = Math.min(Number(a) || 0, Number(b) || 0)
    const hi = Math.max(Number(a) || 0, Number(b) || 0)
    return Math.max(0, hi - lo + 1)
  }
  const previewCount = zoneList.length * rng(wizard.aisleFrom, wizard.aisleTo) * rng(wizard.rackFrom, wizard.rackTo) * rng(wizard.binFrom, wizard.binTo)

  const runWizard = async () => {
    if (!whId || zoneList.length === 0) {
      showNotification({ type: 'error', title: 'Eksik', message: 'Depo ve en az bir bölge zorunludur.' })
      return
    }
    try {
      const res = await apiClient.post<{ created: number; skipped: number }>('/api/inventory/warehouse-locations/bulk', {
        warehouseId: whId,
        zones: zoneList,
        aisleFrom: Number(wizard.aisleFrom),
        aisleTo: Number(wizard.aisleTo),
        rackFrom: Number(wizard.rackFrom),
        rackTo: Number(wizard.rackTo),
        binFrom: Number(wizard.binFrom),
        binTo: Number(wizard.binTo),
        separator: wizard.separator || '-',
        pad: Number(wizard.pad) || 2,
        locationType: wizard.locationType,
        isPickable: wizard.isPickable,
      })
      showNotification({
        type: 'success',
        title: 'Toplu Üretim Tamamlandı',
        message: `${res.data.created} lokasyon eklendi, ${res.data.skipped} mevcut olduğu için atlandı.`,
      })
      loadLocs()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Toplu üretim başarısız' })
    }
  }

  const onDelete = async (l: WarehouseLocation) => {
    if (!window.confirm(`${l.code} lokasyonu silinsin mi?`)) return
    try {
      await apiClient.delete(`/api/inventory/warehouse-locations/${l.id}`)
      showNotification({ type: 'success', title: 'Silindi', message: `${l.code} lokasyonu silindi.` })
      loadLocs()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Silinemedi', message: e.response?.data?.message ?? 'Lokasyon silinemedi' })
    }
  }

  const columns: ColumnDef<WarehouseLocation>[] = [
    { key: 'code', header: 'Kod', accessor: (l) => l.code, filterType: 'text' },
    {
      key: 'locationType',
      header: 'Tip',
      accessor: (l) => TYPE_LABEL[l.locationType] ?? l.locationType,
      filterType: 'enum',
      enumOptions: LOCATION_TYPES.map((t) => TYPE_LABEL[t]),
      width: '160px',
    },
    { key: 'parent', header: 'Üst Lokasyon', accessor: (l) => (l.parentId ? codeByLoc.get(l.parentId) ?? `#${l.parentId}` : '—'), width: '150px' },
    { key: 'isPickable', header: 'Toplanabilir', accessor: (l) => (l.isPickable ? 'Evet' : 'Hayır'), width: '120px' },
    { key: 'isActive', header: 'Aktif', accessor: (l) => (l.isActive === false ? 'Hayır' : 'Evet'), width: '90px' },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yönetimi', 'Tanımlamalar', 'Depo Lokasyon Listesi']}
        title="Depo Lokasyon Listesi"
        subtitle="Adresli depo hiyerarşisi: Bölge → Koridor → Raf → Dolap → Çekmece → Göz"
      />

      <div className="form-page-body">
        <FormSectionCard title="Depo Seçimi">
          <label style={{ maxWidth: '24rem' }}>
            Depo
            <select value={whId} onChange={(e) => setWhId(e.target.value ? Number(e.target.value) : '')}>
              <option value="">Seçiniz...</option>
              {warehouses.map((w) => (
                <option key={w.id} value={w.id}>
                  {w.warehouseName}
                  {w.warehouseCode ? ` (${w.warehouseCode})` : ''}
                </option>
              ))}
            </select>
          </label>
        </FormSectionCard>

        <FormSectionCard title="Tekil Lokasyon Tanımlama">
          <div className="form-grid-3">
            <label>
              Üst Lokasyon (Parent)
              <select value={single.parentId} onChange={(e) => setSingle({ ...single, parentId: e.target.value ? Number(e.target.value) : '' })}>
                <option value="">— (kök)</option>
                {locs.map((l) => (
                  <option key={l.id} value={l.id}>
                    {l.code}
                  </option>
                ))}
              </select>
            </label>
            <label>
              Lokasyon Kodu
              <input value={single.code} onChange={(e) => setSingle({ ...single, code: e.target.value })} placeholder="A-01-03-2" />
            </label>
            <label>
              Tip
              <select value={single.locationType} onChange={(e) => setSingle({ ...single, locationType: e.target.value })}>
                {LOCATION_TYPES.map((t) => (
                  <option key={t} value={t}>
                    {TYPE_LABEL[t]}
                  </option>
                ))}
              </select>
            </label>
            <label className="field-checkbox">
              <input type="checkbox" checked={single.isPickable} onChange={(e) => setSingle({ ...single, isPickable: e.target.checked })} />
              Toplanabilir (Pickable)
            </label>
          </div>
          <div className="card-actions">
            <button type="button" className="btn btn-primary" onClick={addSingle} disabled={!whId}>
              Lokasyon Ekle
            </button>
          </div>
        </FormSectionCard>

        <FormSectionCard title="Toplu Lokasyon Sihirbazı">
          <p className="form-hint">
            Bölge listesi ve koridor / raf / göz aralıklarından tüm kombinasyonlar{' '}
            <code>{`{bölge}${wizard.separator}{koridor}${wizard.separator}{raf}${wizard.separator}{göz}`}</code> formatında üretilir. Mevcut kodlar atlanır.
          </p>
          <div className="form-grid-4">
            <label>
              Bölge Listesi (virgülle)
              <input value={wizard.zones} onChange={(e) => setWizard({ ...wizard, zones: e.target.value })} placeholder="A,B,C" />
            </label>
            <label>
              Koridor No (min–max)
              <div style={{ display: 'flex', gap: '0.35rem' }}>
                <input type="number" value={wizard.aisleFrom} onChange={(e) => setWizard({ ...wizard, aisleFrom: e.target.value })} />
                <input type="number" value={wizard.aisleTo} onChange={(e) => setWizard({ ...wizard, aisleTo: e.target.value })} />
              </div>
            </label>
            <label>
              Raf No (min–max)
              <div style={{ display: 'flex', gap: '0.35rem' }}>
                <input type="number" value={wizard.rackFrom} onChange={(e) => setWizard({ ...wizard, rackFrom: e.target.value })} />
                <input type="number" value={wizard.rackTo} onChange={(e) => setWizard({ ...wizard, rackTo: e.target.value })} />
              </div>
            </label>
            <label>
              Göz No (min–max)
              <div style={{ display: 'flex', gap: '0.35rem' }}>
                <input type="number" value={wizard.binFrom} onChange={(e) => setWizard({ ...wizard, binFrom: e.target.value })} />
                <input type="number" value={wizard.binTo} onChange={(e) => setWizard({ ...wizard, binTo: e.target.value })} />
              </div>
            </label>
            <label>
              Ayraç
              <input value={wizard.separator} onChange={(e) => setWizard({ ...wizard, separator: e.target.value })} maxLength={2} style={{ width: '4rem' }} />
            </label>
            <label>
              Sıfır Doldurma
              <input type="number" min="1" max="4" value={wizard.pad} onChange={(e) => setWizard({ ...wizard, pad: e.target.value })} style={{ width: '5rem' }} />
            </label>
            <label>
              Tip
              <select value={wizard.locationType} onChange={(e) => setWizard({ ...wizard, locationType: e.target.value })}>
                {LOCATION_TYPES.map((t) => (
                  <option key={t} value={t}>
                    {TYPE_LABEL[t]}
                  </option>
                ))}
              </select>
            </label>
            <label className="field-checkbox">
              <input type="checkbox" checked={wizard.isPickable} onChange={(e) => setWizard({ ...wizard, isPickable: e.target.checked })} />
              Toplanabilir
            </label>
          </div>
          <div className="card-actions" style={{ alignItems: 'center', gap: '0.75rem' }}>
            <span className="form-hint">≈ {previewCount} lokasyon üretilecek</span>
            <button type="button" className="btn btn-primary" onClick={runWizard} disabled={!whId || previewCount === 0}>
              Toplu Üret
            </button>
          </div>
        </FormSectionCard>

        <FormSectionCard title={`Tanımlı Lokasyonlar (${locs.length})`}>
          <DataTable
            rows={locs}
            columns={columns}
            getRowId={(l) => l.id!}
            onDelete={onDelete}
            deletePermission="INVENTORY.PRODUCTS.DELETE"
            searchPlaceholder="Lokasyon ara..."
            storageKey="table_warehouse_locations_v1"
            emptyMessage={whId ? 'Bu depoda tanımlı lokasyon yok.' : 'Önce bir depo seçin.'}
          />
        </FormSectionCard>
      </div>
    </div>
  )
}
