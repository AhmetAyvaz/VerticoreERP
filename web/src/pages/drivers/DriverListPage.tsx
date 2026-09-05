import { Truck } from 'lucide-react'
import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import { useNotification } from '../../layout/NotificationContext'
import type { Driver } from '../../api/types'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { ExcelDataOperationsDropdown } from '../../components/ExcelDataOperationsDropdown'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { PermissionGuard } from '../../components/PermissionGuard'
import { isValidTcknMod11, sanitizePlate } from '../../utils/tckn'

const CARRIER_TYPE_LABELS: Record<string, string> = { SIRKET: 'Şirket (Kurumsal)', SAHIS: 'Şahıs Nakliyecisi' }

/**
 * bkz. PROGRESS.md madde 73 - "SERP UI Refactoring, IBAN Bypass, Multi-Despatch Invoicing &
 * Driver Management Architecture" master prompt bölüm 6.A (Şoför Kartı Yönetimi,
 * `/inventory/drivers` - GÖREV'in adlandırdığı `/stock/operations/drivers` yerine, bkz.
 * MenuService.java'daki kapsam notu). UI standardı: `NumeratorListPage.tsx` (Stok/Sistem
 * modüllerinde ZATEN kurulu Modal + `DataTable` deseni) ile BİREBİR aynı bileşenler/CSS
 * sınıfları (`.form-grid-2`, `.card-actions`, `.btn-primary`) kullanılır - bu sınıflar
 * `ProductFormPage`/`WarehouseFormPage` ile de AYNI global stil sistemine ait olduğundan
 * "Stok Ekleme/Düzenleme UI formatı ile birebir aynı" gereksinimi doğal olarak karşılanır.
 */
export function DriverListPage() {
  const [drivers, setDrivers] = useState<Driver[]>([])
  const [editing, setEditing] = useState<Driver | undefined>(undefined)
  const [modalOpen, setModalOpen] = useState(false)

  const load = () => {
    apiClient.get<Driver[]>('/api/inventory/drivers').then((res) => setDrivers(res.data))
  }

  useEffect(load, [])

  const openNew = () => {
    setEditing(undefined)
    setModalOpen(true)
  }

  const openEdit = (d: Driver) => {
    setEditing(d)
    setModalOpen(true)
  }

  const onSaved = () => {
    setModalOpen(false)
    load()
  }

  const onDelete = async (d: Driver) => {
    const ok = await deleteWithConfirm(() => apiClient.delete(`/api/inventory/drivers/${d.id}`))
    if (ok) load()
  }

  const columns: ColumnDef<Driver>[] = [
    { key: 'driverFullName', header: 'Şoför Adı Soyadı', accessor: (d) => d.driverFullName, filterType: 'text' },
    { key: 'driverNationalId', header: 'TCKN / Pasaport No', accessor: (d) => d.driverNationalId, filterType: 'text' },
    { key: 'defaultPlate', header: 'Varsayılan Plaka', accessor: (d) => d.defaultPlate, filterType: 'text' },
    {
      key: 'carrierType',
      header: 'Taşıyıcı Tipi',
      accessor: (d) => CARRIER_TYPE_LABELS[d.carrierType] ?? d.carrierType,
      filterType: 'enum',
      enumOptions: Object.values(CARRIER_TYPE_LABELS),
      render: (d) => (
        <span className={`status-badge ${d.carrierType === 'SIRKET' ? 'status-approved' : 'status-default'}`}>
          {CARRIER_TYPE_LABELS[d.carrierType] ?? d.carrierType}
        </span>
      ),
    },
    { key: 'carrierTitle', header: 'Taşıyıcı Ünvanı', accessor: (d) => d.carrierTitle, filterType: 'text' },
    { key: 'carrierTaxOrNationalId', header: 'Taşıyıcı VKN/TCKN', accessor: (d) => d.carrierTaxOrNationalId, filterType: 'text' },
    {
      key: 'isActive',
      header: 'Durum',
      accessor: (d) => (d.isActive === false ? 'Pasif' : 'Aktif'),
      filterType: 'enum',
      enumOptions: ['Aktif', 'Pasif'],
      render: (d) => (
        <span className={`status-badge ${d.isActive === false ? 'status-default' : 'status-approved'}`}>
          {d.isActive === false ? 'Pasif' : 'Aktif'}
        </span>
      ),
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yönetimi', 'İşlemler', 'Şoför Listesi']}
        title="Şoför Listesi"
        badge={{ icon: Truck, text: `Toplam: ${drivers.length} Şoför` }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <ExcelDataOperationsDropdown entityKey="DRIVERS" entityLabel="Şoför" onImported={load} />
            <PermissionGuard permission="HR.DRIVERS.CREATE">
              <button type="button" className="btn btn-primary" onClick={openNew}>
                + Yeni Şoför Ekle
              </button>
            </PermissionGuard>
          </div>
        }
      />
      <DataTable
        rows={drivers}
        columns={columns}
        getRowId={(d) => d.id!}
        onEdit={openEdit}
        editPermission="HR.DRIVERS.UPDATE"
        onDelete={onDelete}
        deletePermission="HR.DRIVERS.DELETE"
        searchPlaceholder="Şoför ara..."
        storageKey="table_drivers_v1"
      />
      {modalOpen && (
        <Modal title={editing ? `${editing.driverFullName} - Düzenle` : 'Yeni Şoför Ekle'} onClose={() => setModalOpen(false)}>
          <DriverForm driver={editing} onSaved={onSaved} />
        </Modal>
      )}
    </div>
  )
}

function DriverForm({ driver, onSaved }: { driver?: Driver; onSaved: () => void }) {
  const [driverFullName, setDriverFullName] = useState(driver?.driverFullName ?? '')
  const [driverNationalId, setDriverNationalId] = useState(driver?.driverNationalId ?? '')
  const [defaultPlate, setDefaultPlate] = useState(driver?.defaultPlate ?? '')
  const [carrierType, setCarrierType] = useState<'SIRKET' | 'SAHIS'>(driver?.carrierType ?? 'SIRKET')
  const [carrierTitle, setCarrierTitle] = useState(driver?.carrierTitle ?? '')
  const [carrierTaxOrNationalId, setCarrierTaxOrNationalId] = useState(driver?.carrierTaxOrNationalId ?? '')
  const [isActive, setIsActive] = useState(driver?.isActive ?? true)
  const { showNotification } = useNotification()
  const [saving, setSaving] = useState(false)

  // bkz. GÖREV bölüm 6.C "Senaryo B (Taşıyıcı Tipi = Şahıs Nakliyecisi)" - Taşıyıcı Firma
  // İsmi/VKN otomatik olarak Şoför Adı Soyadı/TCKN'den KOPYALANIR (canlı senkron - kullanıcı
  // sonradan manuel değiştirebilir, bkz. GÖREV bölüm 6.D).
  useEffect(() => {
    if (carrierType === 'SAHIS') {
      setCarrierTitle(driverFullName)
      setCarrierTaxOrNationalId(driverNationalId)
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [carrierType, driverFullName, driverNationalId])

  const nameError = driverFullName.trim() && !/^[\p{L} ]+$/u.test(driverFullName) ? 'Yalnızca harf ve boşluk içerebilir' : null

  const nationalIdError =
    driverNationalId.trim() && /^\d{11}$/.test(driverNationalId.trim()) && !isValidTcknMod11(driverNationalId.trim())
      ? 'Geçersiz TCKN (MOD11 doğrulaması başarısız)'
      : null

  // bkz. GÖREV bölüm 6.D - "VKN Validation Guard".
  const vknGuardError =
    carrierType === 'SIRKET' && carrierTaxOrNationalId.trim().length === 11
      ? '⚠️ Şirketler için 10 haneli VKN girmelisiniz!'
      : carrierType === 'SIRKET' && carrierTaxOrNationalId.trim() && !/^\d{10}$/.test(carrierTaxOrNationalId.trim())
        ? 'Şirketler için 10 haneli VKN girilmelidir'
        : carrierType === 'SAHIS' && carrierTaxOrNationalId.trim() && !/^\d{11}$/.test(carrierTaxOrNationalId.trim())
          ? 'Şahıs nakliyeciler için 11 haneli TCKN girilmelidir'
          : null

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (!driverFullName.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Şoför Adı Soyadı zorunludur' })
      return
    }
    if (nameError) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: nameError })
      return
    }
    if (!driverNationalId.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Şoför TCKN/Pasaport No zorunludur' })
      return
    }
    if (nationalIdError) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: nationalIdError })
      return
    }
    if (!defaultPlate.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Varsayılan Plaka zorunludur' })
      return
    }
    if (!carrierTitle.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Taşıyıcı Ünvanı zorunludur' })
      return
    }
    if (vknGuardError) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: vknGuardError })
      return
    }
    setSaving(true)
    try {
      const payload = {
        driverFullName: driverFullName.trim(),
        driverNationalId: driverNationalId.trim(),
        defaultPlate: sanitizePlate(defaultPlate),
        carrierType,
        carrierTitle: carrierTitle.trim(),
        carrierTaxOrNationalId: carrierTaxOrNationalId.trim(),
        isActive,
      }
      if (driver?.id) {
        await apiClient.put(`/api/inventory/drivers/${driver.id}`, payload)
      } else {
        await apiClient.post('/api/inventory/drivers', payload)
      }
      showNotification({ type: 'success', title: 'Şoför Kaydedildi', message: `${driverFullName} başarıyla kaydedildi.` })
      onSaved()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Şoför Kaydedilemedi', message: err.response?.data?.message ?? 'Şoför kaydedilemedi' })
    } finally {
      setSaving(false)
    }
  }

  return (
    <form onSubmit={onSubmit}>
      <div className="form-grid-2">
        <label className="form-col-span-2">
          Şoför Adı Soyadı <span style={{ color: 'var(--color-danger)' }}>*</span>
          <input value={driverFullName} onChange={(e) => setDriverFullName(e.target.value)} required maxLength={100} />
          {nameError && <span className="form-hint" style={{ color: 'var(--color-danger)' }}>{nameError}</span>}
        </label>
        <label>
          Şoför TCKN / Pasaport No <span style={{ color: 'var(--color-danger)' }}>*</span>
          <input value={driverNationalId} onChange={(e) => setDriverNationalId(e.target.value)} required maxLength={20} />
          {nationalIdError && <span className="form-hint" style={{ color: 'var(--color-danger)' }}>{nationalIdError}</span>}
        </label>
        <label>
          Varsayılan Plaka <span style={{ color: 'var(--color-danger)' }}>*</span>
          <input
            value={defaultPlate}
            onChange={(e) => setDefaultPlate(sanitizePlate(e.target.value))}
            placeholder="34ABC123"
            required
            maxLength={15}
          />
        </label>
        <label>
          Taşıyıcı Tipi <span style={{ color: 'var(--color-danger)' }}>*</span>
          <select value={carrierType} onChange={(e) => setCarrierType(e.target.value as 'SIRKET' | 'SAHIS')}>
            <option value="SIRKET">Şirket (Kurumsal)</option>
            <option value="SAHIS">Şahıs Nakliyecisi</option>
          </select>
        </label>
        <label>
          Taşıyıcı Ünvanı <span style={{ color: 'var(--color-danger)' }}>*</span>
          <input value={carrierTitle} onChange={(e) => setCarrierTitle(e.target.value)} required maxLength={150} />
        </label>
        <label>
          Taşıyıcı VKN/TCKN <span style={{ color: 'var(--color-danger)' }}>*</span>
          <input
            value={carrierTaxOrNationalId}
            onChange={(e) => setCarrierTaxOrNationalId(e.target.value.replace(/\D/g, ''))}
            required
            maxLength={11}
            placeholder={carrierType === 'SIRKET' ? '10 haneli VKN' : '11 haneli TCKN'}
          />
          {vknGuardError && <span className="form-hint" style={{ color: 'var(--color-danger)' }}>{vknGuardError}</span>}
        </label>
        {driver?.id && (
          <label className="field-checkbox">
            <input type="checkbox" checked={isActive} onChange={(e) => setIsActive(e.target.checked)} />
            Aktif
          </label>
        )}
      </div>
      <div className="card-actions">
        <button type="submit" className="btn btn-primary" disabled={saving}>
          {saving ? 'Kaydediliyor…' : 'Kaydet'}
        </button>
      </div>
    </form>
  )
}
