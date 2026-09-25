import { confirmDialog } from '../../components/ConfirmDialog'
import { ChevronRight, Printer } from 'lucide-react'
import { useEffect, useMemo, useState, type FormEvent } from 'react'
import { useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Warehouse, WarehouseLocation } from '../../api/types'
import { LocationBarcodePrintView } from '../../components/LocationBarcodePrintView'
import { LookupField } from '../../components/LookupField'
import { warehouseLookupColumns, warehouseDisplayLabel, warehouseSearchText } from '../../components/lookupColumns'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { IfPageAction } from '../../components/PermissionGuard'

/**
 * bkz. PROGRESS madde 140 - "Depo Lokasyon Listesi" artık `/inventory/settings/categories`
 * (Kategori İlişki Listesi, bkz. CategoryTreePage.tsx) ile AYNI mimari: dev dikey form
 * blokları KALDIRILDI; katlanabilir ağaç (`.category-tree-*` sınıfları - yapısal, kategoriye
 * özgü değil, aynen yeniden kullanılır) + Tekil Ekleme Modalı + Toplu Sihirbaz Modalı. Backend
 * uçları madde 138'de kuruldu, DEĞİŞMEDİ (`GET/POST/DELETE /api/inventory/warehouse-locations`,
 * `POST /bulk`) - `POST` id içeren body ile çağrılırsa upsert (düzenleme) olarak çalışır
 * (`WarehouseLocationRepository.save` deseni, ayrı bir PUT ucu gerekmez).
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
// bkz. canlı bulgu (kullanıcı) - backend WarehouseLocationService#LOCATION_TYPE_LEVEL ile BİREBİR
// AYNI hiyerarşi (ZONE > AISLE > RACK > CABINET/DRAWER (aynı derinlik) > BIN). Yalnızca UX
// kolaylığı için burada da tutulur - gerçek doğrulama BACKEND'de (tek güvenilir kaynak).
const LOCATION_TYPE_LEVEL: Record<string, number> = { ZONE: 0, AISLE: 1, RACK: 2, CABINET: 3, DRAWER: 3, BIN: 4 }

type SingleModalState = { mode: 'create' | 'edit'; parentId: number | null; location?: WarehouseLocation }

export function WarehouseLocationsPage() {
  const { showNotification } = useNotification()
  const [searchParams] = useSearchParams()
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [whId, setWhId] = useState<number | ''>(searchParams.get('warehouseId') ? Number(searchParams.get('warehouseId')) : '')
  const [locs, setLocs] = useState<WarehouseLocation[]>([])
  const [expanded, setExpanded] = useState<Set<number>>(new Set())
  const [singleModal, setSingleModal] = useState<SingleModalState | null>(null)
  const [bulkModalOpen, setBulkModalOpen] = useState(false)
  const [highlightId, setHighlightId] = useState<number | null>(null)
  // bkz. UI/UX Yeniden Tasarım Paketi madde 13 - Barkod Yazdır (tekil satır veya tüm liste).
  const [printItems, setPrintItems] = useState<{ code: string; barcode: string; typeLabel?: string }[] | null>(null)

  useEffect(() => {
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((r) => {
      // bkz. canlı bulgu (kullanıcı) - "Lokasyon Takibi Gerekli mi?" işaretli olmayan bir depo
      // burada hiç seçilebilir olmamalı (eskiden TÜM depolar listeleniyordu, checkbox işe
      // yaramıyordu). URL'den gelen warehouseId de (örn. bayat/kopyalanmış bir link) uygun
      // değilse sıfırlanır.
      const eligible = r.data.filter((w) => w.isLocationRequired)
      setWarehouses(eligible)
      if (whId !== '' && !eligible.some((w) => w.id === whId)) {
        setWhId(eligible[0]?.id ?? '')
      } else if (whId === '' && eligible[0]?.id) {
        setWhId(eligible[0].id)
      }
    })
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  const load = () => {
    if (!whId) {
      setLocs([])
      return
    }
    apiClient.get<WarehouseLocation[]>('/api/inventory/warehouse-locations', { params: { warehouseId: whId } }).then((r) => setLocs(r.data))
  }
  useEffect(load, [whId])

  useEffect(() => {
    if (highlightId == null) return
    const t = setTimeout(() => setHighlightId(null), 1500)
    return () => clearTimeout(t)
  }, [highlightId])

  const childrenByParent = useMemo(() => {
    const map = new Map<number | 'root', WarehouseLocation[]>()
    for (const l of locs) {
      const key = l.parentId ?? 'root'
      if (!map.has(key)) map.set(key, [])
      map.get(key)!.push(l)
    }
    for (const list of map.values()) {
      list.sort((a, b) => a.code.localeCompare(b.code, 'tr'))
    }
    return map
  }, [locs])
  const roots = childrenByParent.get('root') ?? []

  const toggle = (id: number) => {
    setExpanded((prev) => {
      const next = new Set(prev)
      if (next.has(id)) next.delete(id)
      else next.add(id)
      return next
    })
  }

  const openCreate = (parentId: number | null) => setSingleModal({ mode: 'create', parentId })
  const openEdit = (loc: WarehouseLocation) => setSingleModal({ mode: 'edit', parentId: loc.parentId ?? null, location: loc })

  const onDelete = async (loc: WarehouseLocation) => {
    if (!await confirmDialog(`${loc.code} lokasyonu silinsin mi?`)) return
    try {
      await apiClient.delete(`/api/inventory/warehouse-locations/${loc.id}`)
      showNotification({ type: 'success', title: 'Silindi', message: `${loc.code} lokasyonu silindi.` })
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Silinemedi', message: e.response?.data?.message ?? 'Lokasyon silinemedi' })
    }
  }

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yönetimi', 'Tanımlamalar', 'Depo Lokasyon Listesi']}
        title="Depo Lokasyon Listesi"
        actions={
          <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <LookupField
              options={warehouses}
              getId={(w) => w.id!}
              columns={warehouseLookupColumns}
              getDisplayLabel={warehouseDisplayLabel}
              searchText={warehouseSearchText}
              value={whId}
              onChange={(id) => setWhId(id)}
              placeholder="Depo Seçiniz..."
            />
            <IfPageAction action="CREATE">
              <button type="button" className="btn btn-primary" onClick={() => openCreate(null)} disabled={!whId}>
                + Yeni Lokasyon Ekle
              </button>
            </IfPageAction>
            <button type="button" className="btn btn-secondary" onClick={() => setBulkModalOpen(true)} disabled={!whId}>
              ⚡ Toplu Lokasyon Sihirbazı
            </button>
            <button
              type="button"
              className="btn btn-secondary"
              disabled={locs.filter((l) => l.barcode).length === 0}
              onClick={() =>
                setPrintItems(
                  locs
                    .filter((l) => l.barcode)
                    .map((l) => ({ code: l.code, barcode: l.barcode!, typeLabel: TYPE_LABEL[l.locationType] ?? l.locationType })),
                )
              }
              title="Bu depodaki tüm lokasyonların barkodlarını yazdır"
            >
              <Printer size={14} /> Barkodları Yazdır
            </button>
          </div>
        }
      />

      <div className="card">
        {warehouses.length === 0 && (
          <p className="form-hint">
            "Lokasyon Takibi Gerekli mi?" işaretli hiçbir depo yok. Önce Depo Listesi'nden bir depoyu düzenleyip bu ayarı açın.
          </p>
        )}
        {warehouses.length > 0 && !whId && <p className="form-hint">Lokasyonları görmek için önce bir depo seçin.</p>}
        {whId !== '' && roots.length === 0 && <p className="form-hint">Bu depoda henüz lokasyon tanımlanmamış.</p>}
        {roots.map((l) => (
          <LocationTreeRow
            key={l.id}
            location={l}
            depth={0}
            childrenByParent={childrenByParent}
            expanded={expanded}
            onToggle={toggle}
            onAddChild={openCreate}
            onEdit={openEdit}
            onDelete={onDelete}
            onPrint={(loc) => setPrintItems([{ code: loc.code, barcode: loc.barcode!, typeLabel: TYPE_LABEL[loc.locationType] ?? loc.locationType }])}
            highlightId={highlightId}
          />
        ))}
      </div>

      {singleModal && whId !== '' && (
        <Modal title={singleModal.mode === 'create' ? 'Yeni Depo Lokasyonu' : 'Depo Lokasyonu Düzenle'} onClose={() => setSingleModal(null)}>
          <LocationForm
            mode={singleModal.mode}
            warehouseId={whId}
            parentId={singleModal.parentId}
            location={singleModal.location}
            allLocations={locs}
            onSaved={(id) => {
              setSingleModal(null)
              setHighlightId(id)
              load()
            }}
          />
        </Modal>
      )}

      {bulkModalOpen && whId !== '' && (
        <Modal title="Toplu Lokasyon Sihirbazı" onClose={() => setBulkModalOpen(false)} wide>
          <BulkWizardForm
            warehouseId={whId}
            onDone={() => {
              setBulkModalOpen(false)
              load()
            }}
            onCancel={() => setBulkModalOpen(false)}
          />
        </Modal>
      )}

      {printItems && <LocationBarcodePrintView items={printItems} onClose={() => setPrintItems(null)} />}
    </div>
  )
}

function LocationTreeRow({
  location,
  depth,
  childrenByParent,
  expanded,
  onToggle,
  onAddChild,
  onEdit,
  onDelete,
  onPrint,
  highlightId,
}: {
  location: WarehouseLocation
  depth: number
  childrenByParent: Map<number | 'root', WarehouseLocation[]>
  expanded: Set<number>
  onToggle: (id: number) => void
  onAddChild: (parentId: number) => void
  onEdit: (location: WarehouseLocation) => void
  onDelete: (location: WarehouseLocation) => void
  onPrint: (location: WarehouseLocation) => void
  highlightId: number | null
}) {
  const id = location.id!
  const children = childrenByParent.get(id) ?? []
  const hasChildren = children.length > 0
  const isOpen = expanded.has(id)

  return (
    <div>
      <div
        className="category-tree-row"
        style={{
          paddingLeft: `${depth * 24 + 8}px`,
          cursor: 'default',
          background: highlightId === id ? 'var(--color-primary-bg-soft)' : undefined,
          transition: 'background 0.4s',
        }}
      >
        <button type="button" className="category-tree-toggle" onClick={() => onToggle(id)} disabled={!hasChildren} aria-label={isOpen ? 'Daralt' : 'Genişlet'}>
          {hasChildren && <ChevronRight size={14} className={isOpen ? 'category-tree-chevron-open' : ''} />}
        </button>
        <span className="category-tree-name">{location.code}</span>
        <span className="status-badge status-default">{TYPE_LABEL[location.locationType] ?? location.locationType}</span>
        <span className={`status-badge ${location.isPickable === false ? 'status-default' : 'status-approved'}`}>
          {location.isPickable === false ? 'Toplanamaz' : 'Toplanabilir'}
        </span>
        {location.barcode && (
          <span className="status-badge status-badge-gray" style={{ fontFamily: 'monospace' }} title={location.isSystemBarcode === false ? 'Kullanıcı tanımlı barkod' : 'Sistem barkodu'}>
            {location.barcode}
          </span>
        )}
        <span className="category-tree-actions">
          <button type="button" className="btn btn-secondary btn-sm" title="Alt Lokasyon Ekle" onClick={() => onAddChild(id)}>
            + Alt Ekle
          </button>
          <button type="button" className="btn btn-secondary btn-sm" title="Düzenle" onClick={() => onEdit(location)}>
            Düzenle
          </button>
          <button
            type="button"
            className="btn btn-secondary btn-sm"
            title="Barkod Yazdır"
            disabled={!location.barcode}
            onClick={() => onPrint(location)}
          >
            <Printer size={13} />
          </button>
          <button type="button" className="btn btn-danger btn-sm" title="Sil" onClick={() => onDelete(location)}>
            Sil
          </button>
        </span>
      </div>
      {isOpen &&
        children.map((child) => (
          <LocationTreeRow
            key={child.id}
            location={child}
            depth={depth + 1}
            childrenByParent={childrenByParent}
            expanded={expanded}
            onToggle={onToggle}
            onAddChild={onAddChild}
            onEdit={onEdit}
            onDelete={onDelete}
            onPrint={onPrint}
            highlightId={highlightId}
          />
        ))}
    </div>
  )
}

function LocationForm({
  mode,
  warehouseId,
  parentId,
  location,
  allLocations,
  onSaved,
}: {
  mode: 'create' | 'edit'
  warehouseId: number
  parentId: number | null
  location?: WarehouseLocation
  allLocations: WarehouseLocation[]
  onSaved: (id: number) => void
}) {
  const { showNotification } = useNotification()
  const [selectedParentId, setSelectedParentId] = useState<string>(
    (location?.parentId ?? parentId) != null ? String(location?.parentId ?? parentId) : '',
  )
  const [code, setCode] = useState(location?.code ?? '')
  const [locationType, setLocationType] = useState(location?.locationType ?? 'BIN')
  const [isPickable, setIsPickable] = useState(location?.isPickable ?? true)
  const [maxCapacity, setMaxCapacity] = useState(location?.maxCapacityQty != null ? String(location.maxCapacityQty) : '')
  const [saving, setSaving] = useState(false)

  // bkz. canlı bulgu (kullanıcı) - yalnızca seçili Tip'ten daha "sığ" (üst seviye) lokasyonlar
  // Üst Lokasyon olarak seçilebilir (örn. bir BIN'in altına ZONE eklenemez); nihai doğrulama
  // backend'de tekrarlanır, bu yalnızca UX kolaylığı.
  const parentOptions = allLocations.filter(
    (l) => l.id !== location?.id && LOCATION_TYPE_LEVEL[l.locationType] < LOCATION_TYPE_LEVEL[locationType],
  )
  useEffect(() => {
    if (selectedParentId && !parentOptions.some((l) => String(l.id) === selectedParentId)) {
      setSelectedParentId('')
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [locationType])

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (!code.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Lokasyon Kodu zorunludur' })
      return
    }
    setSaving(true)
    try {
      const payload = {
        id: mode === 'edit' ? location?.id : undefined,
        warehouseId,
        parentId: selectedParentId ? Number(selectedParentId) : undefined,
        code: code.trim(),
        locationType,
        isPickable,
        maxCapacityQty: maxCapacity.trim() === '' ? null : Number(maxCapacity),
      }
      const res = await apiClient.post<WarehouseLocation>('/api/inventory/warehouse-locations', payload)
      showNotification({ type: 'success', title: 'Kaydedildi', message: `${code.trim()} lokasyonu kaydedildi.` })
      onSaved(res.data.id!)
    } catch (err) {
      const e2 = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: e2.response?.data?.message ?? 'Lokasyon kaydedilemedi' })
    } finally {
      setSaving(false)
    }
  }

  return (
    <form onSubmit={onSubmit}>
      <div className="form-grid-2">
        <label>
          Lokasyon Kodu <span style={{ color: 'var(--color-danger)' }}>*</span>
          <input value={code} onChange={(e) => setCode(e.target.value)} placeholder="A-01-03-2" required autoFocus />
        </label>
        <label>
          Tip
          <select value={locationType} onChange={(e) => setLocationType(e.target.value)}>
            {LOCATION_TYPES.map((t) => (
              <option key={t} value={t}>
                {TYPE_LABEL[t]}
              </option>
            ))}
          </select>
        </label>
        <label className="form-col-span-2">
          Üst Lokasyon (Parent)
          <select value={selectedParentId} onChange={(e) => setSelectedParentId(e.target.value)}>
            <option value="">— (kök)</option>
            {parentOptions.map((l) => (
              <option key={l.id} value={l.id}>
                {l.code} ({TYPE_LABEL[l.locationType] ?? l.locationType})
              </option>
            ))}
          </select>
          {parentOptions.length === 0 && (
            <span className="form-hint">
              {TYPE_LABEL[locationType]} tipi için bu depoda uygun bir üst lokasyon yok - kök olarak eklenecek.
            </span>
          )}
        </label>
        <label>
          Azami Kapasite (adet, boş = sınırsız)
          <input type="number" min={0} step="0.001" value={maxCapacity} onChange={(e) => setMaxCapacity(e.target.value)} />
        </label>
        <label className="field-checkbox form-col-span-2">
          <input type="checkbox" checked={isPickable} onChange={(e) => setIsPickable(e.target.checked)} />
          Toplanabilir (Pickable)
        </label>
      </div>
      <div className="card-actions">
        <button type="submit" className="btn btn-primary" disabled={saving}>
          Kaydet
        </button>
      </div>
      {mode === 'edit' && location?.id && <BarcodeSection location={location} onChanged={(id) => onSaved(id)} />}
    </form>
  )
}

/** bkz. UI/UX Yeniden Tasarım Paketi madde 13 - barkod yönetimi ana form-kaydından AYRI (kendi
 * uçları var: `PUT .../barcode`, `POST .../barcode/reset`). Yalnızca düzenleme modunda gösterilir
 * (yeni lokasyonun barkodu ilk kayıtta backend'de otomatik üretilir). */
function BarcodeSection({ location, onChanged }: { location: WarehouseLocation; onChanged: (id: number) => void }) {
  const { showNotification } = useNotification()
  const [customMode, setCustomMode] = useState(location.isSystemBarcode === false)
  const [customValue, setCustomValue] = useState(location.isSystemBarcode === false ? location.barcode ?? '' : '')
  const [busy, setBusy] = useState(false)

  const saveCustom = async () => {
    if (!customValue.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Barkod değeri boş olamaz.' })
      return
    }
    setBusy(true)
    try {
      await apiClient.put(`/api/inventory/warehouse-locations/${location.id}/barcode`, { barcode: customValue.trim() })
      showNotification({ type: 'success', title: 'Kaydedildi', message: 'Barkod güncellendi.' })
      onChanged(location.id!)
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: e.response?.data?.message ?? 'Barkod kaydedilemedi' })
    } finally {
      setBusy(false)
    }
  }

  const resetToSystem = async () => {
    setBusy(true)
    try {
      await apiClient.post(`/api/inventory/warehouse-locations/${location.id}/barcode/reset`)
      showNotification({ type: 'success', title: 'Sıfırlandı', message: 'Sistem barkoduna dönüldü.' })
      setCustomMode(false)
      setCustomValue('')
      onChanged(location.id!)
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Başarısız', message: e.response?.data?.message ?? 'Sıfırlanamadı' })
    } finally {
      setBusy(false)
    }
  }

  return (
    <div style={{ marginTop: '1rem', paddingTop: '1rem', borderTop: '1px solid var(--color-border)' }}>
      <label className="field-checkbox" style={{ marginBottom: '0.5rem' }}>
        <input
          type="checkbox"
          checked={customMode}
          onChange={(e) => {
            const checked = e.target.checked
            setCustomMode(checked)
            if (!checked) resetToSystem()
          }}
          disabled={busy}
        />
        Kendi barkodumu gireceğim
      </label>
      {customMode ? (
        <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
          <input value={customValue} onChange={(e) => setCustomValue(e.target.value)} placeholder="Serbest barkod değeri" disabled={busy} />
          <button type="button" className="btn btn-secondary btn-sm" onClick={saveCustom} disabled={busy}>
            Barkodu Kaydet
          </button>
        </div>
      ) : (
        <span className="form-hint" style={{ fontFamily: 'monospace' }}>
          Sistem barkodu: {location.barcode ?? '(kayıt sonrası üretilir)'}
        </span>
      )}
    </div>
  )
}

function BulkWizardForm({ warehouseId, onDone, onCancel }: { warehouseId: number; onDone: () => void; onCancel: () => void }) {
  const { showNotification } = useNotification()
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
  const [saving, setSaving] = useState(false)

  const zoneList = wizard.zones.split(',').map((z) => z.trim()).filter(Boolean)
  const rng = (a: string, b: string) => {
    const lo = Math.min(Number(a) || 0, Number(b) || 0)
    const hi = Math.max(Number(a) || 0, Number(b) || 0)
    return Math.max(0, hi - lo + 1)
  }
  const previewCount = zoneList.length * rng(wizard.aisleFrom, wizard.aisleTo) * rng(wizard.rackFrom, wizard.rackTo) * rng(wizard.binFrom, wizard.binTo)

  const run = async () => {
    if (zoneList.length === 0) {
      showNotification({ type: 'error', title: 'Eksik', message: 'En az bir bölge zorunludur.' })
      return
    }
    setSaving(true)
    try {
      const res = await apiClient.post<{ created: number; skipped: number }>('/api/inventory/warehouse-locations/bulk', {
        warehouseId,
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
      onDone()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Toplu üretim başarısız' })
    } finally {
      setSaving(false)
    }
  }

  return (
    <div>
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
          Tip (yaprak)
          {/* bkz. canlı bulgu (kullanıcı) - ara düğümler her zaman ZONE→AISLE→RACK üretildiğinden
           * yaprak yalnızca RACK'ten daha derin bir tip olabilir (backend de bunu reddeder). */}
          <select value={wizard.locationType} onChange={(e) => setWizard({ ...wizard, locationType: e.target.value })}>
            {LOCATION_TYPES.filter((t) => LOCATION_TYPE_LEVEL[t] > LOCATION_TYPE_LEVEL.RACK).map((t) => (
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
      <div className="card-actions" style={{ justifyContent: 'space-between' }}>
        <span className="form-hint">≈ {previewCount} lokasyon üretilecek</span>
        <div style={{ display: 'flex', gap: '0.5rem' }}>
          <button type="button" className="btn btn-secondary" onClick={onCancel} disabled={saving}>
            İptal
          </button>
          <button type="button" className="btn btn-primary" onClick={run} disabled={saving || previewCount === 0}>
            {saving ? 'Üretiliyor...' : 'Toplu Üret'}
          </button>
        </div>
      </div>
    </div>
  )
}
