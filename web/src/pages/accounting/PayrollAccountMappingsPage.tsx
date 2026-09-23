import { Link2 } from 'lucide-react'
import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { ChartOfAccount, Employee, PayrollAccountMapping, PayrollAccountRole } from '../../api/types'
import { AccountOrTokenPicker } from '../../components/AccountOrTokenPicker'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { SearchableSelect } from '../../components/SearchableSelect'
import { useMasterData } from '../../hooks/useMasterData'
import { useNotification } from '../../layout/NotificationContext'
import { IfPageAction } from '../../components/PermissionGuard'

const DIMENSION_TYPE_LABEL: Record<string, string> = { PERSONEL: 'Personel', DEPARTMAN: 'Departman', SIRKET: 'Şirket Geneli' }

/**
 * bkz. PROGRESS madde 238 (Muhasebe &gt; Kurulum - Cari/Vergi/Banka-Kasa/Stok Hesap Bağlantısı
 * İLE AYNI aile, kullanıcının 2026-09-18 isteğiyle İK &gt; Kurulum'dan buraya taşındı).
 * Kullanıcının "kişi bazlısına kadar, en ince ayrıntısına kadar eşleştirme yapmamız lazım...
 * biz altyapı sağlayacağız" isteği: bordronun 15 farklı "hesap rolünün" (Personel Gideri/
 * Personele Borçlar/SGK payları/vergi kesintileri/Avans Mahsubu/SGK Teşvik Geliri vb.) her biri,
 * bir PERSONEL, bir DEPARTMAN ya da ŞİRKET GENELİ için sistemdeki sabit hesabın yerine geçecek
 * özel bir hesap koduna eşlenebilir. "ŞİRKET GENELİ" boyutu - kullanıcının AYNI gün ikinci isteği
 * ("sistem bu sayfalara göre çalışır, hiçbir şey kodda kalmıyor") - bir rolün VARSAYILAN hesabını
 * artık kod değişikliği/deploy GEREKMEDEN bu sayfadan değiştirebilir (bkz.
 * PayrollAccountMappingResolverService sınıf yorumu, 3 katmanlı öncelik: Personel → Departman →
 * Şirket Geneli → yalnızca HİÇBİRİ yoksa kod içi son çare). Hiçbir eşleştirme tanımlanmazsa
 * davranış bugünküyle (bu proje ÖNCESİ) birebir aynı kalır.
 * Desen {@link AccountMappingRuleListPage} (Cari Hesap Bağlantısı) İLE AYNI (DataTable + Modal,
 * fiziksel silme VAR - bir eşleştirmeyi silmek o personeli/departmanı/şirketi güvenle bir alt
 * katmandaki (ya da kod içi) varsayılana geri döndürür).
 */
export function PayrollAccountMappingsPage() {
  const [rows, setRows] = useState<PayrollAccountMapping[]>([])
  const [roles, setRoles] = useState<PayrollAccountRole[]>([])
  const [accounts, setAccounts] = useState<ChartOfAccount[]>([])
  const [employees, setEmployees] = useState<Employee[]>([])
  const { items: departments } = useMasterData('HR_DEPARTMENT')
  const [editing, setEditing] = useState<PayrollAccountMapping | undefined>(undefined)
  const [modalOpen, setModalOpen] = useState(false)

  const load = () => {
    apiClient.get<PayrollAccountMapping[]>('/api/accounting/payroll-account-mappings').then((res) => setRows(res.data))
  }
  useEffect(load, [])
  useEffect(() => {
    apiClient.get<PayrollAccountRole[]>('/api/accounting/payroll-account-mappings/roles').then((res) => setRoles(res.data))
    apiClient.get<ChartOfAccount[]>('/api/accounting/chart-of-accounts').then((res) => setAccounts(res.data))
    apiClient.get<Employee[]>('/api/hr/employees').then((res) => setEmployees(res.data))
  }, [])

  const openNew = () => {
    setEditing(undefined)
    setModalOpen(true)
  }
  const openEdit = (r: PayrollAccountMapping) => {
    setEditing(r)
    setModalOpen(true)
  }
  const onSaved = () => {
    setModalOpen(false)
    load()
  }

  const toggleStatus = async (r: PayrollAccountMapping) => {
    await apiClient.put(`/api/accounting/payroll-account-mappings/${r.id}/status`, { isActive: !r.isActive })
    load()
  }

  const onDelete = async (r: PayrollAccountMapping) => {
    const ok = await deleteWithConfirm(() => apiClient.delete(`/api/accounting/payroll-account-mappings/${r.id}`))
    if (ok) load()
  }

  const columns: ColumnDef<PayrollAccountMapping>[] = [
    {
      key: 'dimensionType',
      header: 'Boyut Tipi',
      accessor: (r) => DIMENSION_TYPE_LABEL[r.dimensionType] ?? r.dimensionType,
      filterType: 'enum',
      enumOptions: Object.values(DIMENSION_TYPE_LABEL),
      width: '140px',
    },
    { key: 'dimensionValueLabel', header: 'Personel / Departman / Şirket', accessor: (r) => r.dimensionValueLabel ?? `#${r.dimensionValueId}`, filterType: 'text' },
    { key: 'baseCodeLabel', header: 'Hesap Rolü', accessor: (r) => r.baseCodeLabel ?? r.baseCode, filterType: 'text', width: '260px' },
    {
      key: 'targetAccountCode',
      header: 'Hedef Hesap',
      accessor: (r) => `${r.targetAccountCode}${r.targetAccountName ? ' — ' + r.targetAccountName : ''}`,
      filterType: 'text',
      width: '260px',
    },
    {
      key: 'isActive',
      header: 'Durum',
      accessor: (r) => (r.isActive ? 'Aktif' : 'Pasif'),
      filterType: 'enum',
      enumOptions: ['Aktif', 'Pasif'],
      width: '110px',
      render: (r) => (
        <button type="button" className={`status-badge ${r.isActive ? 'status-approved' : 'status-cancelled'}`} onClick={() => toggleStatus(r)} title="Durumu değiştir">
          {r.isActive ? 'Aktif' : 'Pasif'}
        </button>
      ),
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe', 'Kurulum', 'Personel Hesap Bağlantısı']}
        title="Personel Hesap Bağlantısı"
        badge={{ icon: Link2, text: `Toplam: ${rows.length} Eşleştirme` }}
        actions={
          <IfPageAction action="CREATE">
            <button type="button" className="btn btn-primary" onClick={openNew}>
              + Yeni Eşleştirme
            </button>
          </IfPageAction>
        }
      />
      <p className="form-hint" style={{ marginTop: 0 }}>
        Bir personel, bir departman ya da şirket geneli için, bordronun belirli bir hesap rolünün
        (Personel Gideri, Personele Borçlar, SGK payları, vergi kesintileri, Avans Mahsubu, SGK
        Teşvik Geliri vb.) sistemdeki hesabını tanımlar. Öncelik: Personel-özel → Departman-özel →
        Şirket Geneli → hiçbiri tanımlı değilse sistemin kod içi varsayılanı. Hiçbir şey
        tanımlamazsanız Finansa Tahakkuk Ettir bugünkü gibi çalışmaya devam eder.
      </p>
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => r.id!}
        onEdit={openEdit}
        onDelete={onDelete}
        searchPlaceholder="Personel / departman / hesap ara..."
        storageKey="table_payroll_account_mappings_v1"
      />
      {modalOpen && (
        <Modal title={editing ? 'Hesap Eşleştirmesi Düzenle' : 'Yeni Hesap Eşleştirmesi'} onClose={() => setModalOpen(false)} wide>
          <PayrollAccountMappingForm
            mapping={editing}
            roles={roles}
            accounts={accounts}
            employees={employees}
            departments={departments}
            onSaved={onSaved}
          />
        </Modal>
      )}
    </div>
  )
}

function PayrollAccountMappingForm({
  mapping,
  roles,
  accounts,
  employees,
  departments,
  onSaved,
}: {
  mapping?: PayrollAccountMapping
  roles: PayrollAccountRole[]
  accounts: ChartOfAccount[]
  employees: Employee[]
  departments: { id?: number; name: string }[]
  onSaved: () => void
}) {
  const { showNotification } = useNotification()
  const [dimensionType, setDimensionType] = useState<'PERSONEL' | 'DEPARTMAN' | 'SIRKET'>(mapping?.dimensionType ?? 'PERSONEL')
  const [dimensionValueId, setDimensionValueId] = useState<number | ''>(mapping?.dimensionValueId ?? '')
  const [baseCode, setBaseCode] = useState(mapping?.baseCode ?? '')
  const [targetAccountCode, setTargetAccountCode] = useState(mapping?.targetAccountCode ?? '')
  const [isActive, setIsActive] = useState(mapping?.isActive ?? true)
  const [saving, setSaving] = useState(false)

  const resetSelection = (nextDimensionType: 'PERSONEL' | 'DEPARTMAN' | 'SIRKET') => {
    setDimensionType(nextDimensionType)
    setDimensionValueId(nextDimensionType === 'SIRKET' ? 0 : '')
  }

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    const needsDimensionValue = dimensionType !== 'SIRKET'
    if ((needsDimensionValue && !dimensionValueId) || !baseCode || !targetAccountCode.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Personel/Departman, Hesap Rolü ve Hedef Hesap zorunludur' })
      return
    }
    setSaving(true)
    try {
      const payload = { dimensionType, dimensionValueId: dimensionType === 'SIRKET' ? 0 : dimensionValueId, baseCode, targetAccountCode: targetAccountCode.trim(), isActive }
      if (mapping?.id) {
        await apiClient.put(`/api/accounting/payroll-account-mappings/${mapping.id}`, payload)
      } else {
        await apiClient.post('/api/accounting/payroll-account-mappings', payload)
      }
      showNotification({ type: 'success', title: 'Kaydedildi', message: 'Personel hesap eşleştirmesi başarıyla kaydedildi.' })
      onSaved()
    } catch (err) {
      const e2 = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: e2.response?.data?.message ?? 'Hesap eşleştirmesi kaydedilemedi' })
    } finally {
      setSaving(false)
    }
  }

  const selectedRole = roles.find((r) => r.code === baseCode)

  return (
    <form onSubmit={onSubmit}>
      <div className="form-grid-2">
        <label>
          Boyut Tipi <span style={{ color: 'var(--color-danger)' }}>*</span>
          <div style={{ display: 'flex', gap: '0.4rem', marginTop: '0.3rem', flexWrap: 'wrap' }}>
            <button type="button" className={`btn btn-sm ${dimensionType === 'PERSONEL' ? 'btn-primary' : 'btn-secondary'}`}
              disabled={!!mapping} onClick={() => resetSelection('PERSONEL')}>
              Personel
            </button>
            <button type="button" className={`btn btn-sm ${dimensionType === 'DEPARTMAN' ? 'btn-primary' : 'btn-secondary'}`}
              disabled={!!mapping} onClick={() => resetSelection('DEPARTMAN')}>
              Departman
            </button>
            <button type="button" className={`btn btn-sm ${dimensionType === 'SIRKET' ? 'btn-primary' : 'btn-secondary'}`}
              disabled={!!mapping} onClick={() => resetSelection('SIRKET')}>
              Şirket Geneli
            </button>
          </div>
        </label>
        <label>
          Hesap Rolü <span style={{ color: 'var(--color-danger)' }}>*</span>
          <select value={baseCode} onChange={(e) => setBaseCode(e.target.value)} disabled={!!mapping}>
            <option value="">Seçin...</option>
            {roles.map((r) => (
              <option key={r.code} value={r.code}>{r.label}</option>
            ))}
          </select>
        </label>
        {dimensionType !== 'SIRKET' && (
          <label className="form-col-span-2">
            {dimensionType === 'PERSONEL' ? 'Personel' : 'Departman'} <span style={{ color: 'var(--color-danger)' }}>*</span>
            {dimensionType === 'PERSONEL' ? (
              <SearchableSelect
                options={employees}
                getId={(emp) => emp.id!}
                getLabel={(emp) => emp.fullName}
                value={dimensionValueId}
                onChange={setDimensionValueId}
                placeholder="Personel seçin..."
                disabled={!!mapping}
              />
            ) : (
              <SearchableSelect
                options={departments}
                getId={(d) => d.id!}
                getLabel={(d) => d.name}
                value={dimensionValueId}
                onChange={setDimensionValueId}
                placeholder="Departman seçin..."
                disabled={!!mapping}
              />
            )}
          </label>
        )}
        {dimensionType === 'SIRKET' && (
          <div className="form-col-span-2 form-hint" style={{ marginTop: 0 }}>
            Şirket Geneli seçildiğinde belirli bir personel/departman seçilmez - bu, rolün
            şirketinizin TÜM personeli için varsayılan hesabını değiştirir (kişi/departman-özel
            eşleştirmeler yine önceliklidir).
          </div>
        )}
        <label className="form-col-span-2">
          Hedef Hesap Kodu <span style={{ color: 'var(--color-danger)' }}>*</span>
          <AccountOrTokenPicker
            accounts={accounts}
            tokens={[]}
            value={targetAccountCode}
            onChange={setTargetAccountCode}
            placeholder="Hesap planından bir hesap seçin..."
          />
          <span className="form-hint">
            {selectedRole?.defaultAccountCode
              ? `Sistemin kod içi son çare hesabı: ${selectedRole.defaultAccountCode} - burada seçilen hesap, bu boyut için onun yerine geçer.`
              : 'Bu rolün bugün kod içi bir varsayılan hesabı yok (Avans Mahsubu/SGK Teşvik Geliri gibi) - yalnızca burada eşleştirilirse görünür hale gelir.'}
          </span>
        </label>
        <label className="field-checkbox form-col-span-2">
          <input type="checkbox" checked={isActive} onChange={(e) => setIsActive(e.target.checked)} />
          Aktif
        </label>
      </div>
      <div className="card-actions">
        <button type="submit" className="btn btn-primary" disabled={saving}>
          Kaydet
        </button>
      </div>
    </form>
  )
}
