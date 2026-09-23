import { Link2 } from 'lucide-react'
import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { AccountMappingRule, ChartOfAccount, Customer, PartyGroup, Supplier } from '../../api/types'
import { AccountOrTokenPicker } from '../../components/AccountOrTokenPicker'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { SearchableSelect } from '../../components/SearchableSelect'
import { LookupField } from '../../components/LookupField'
import { partyLookupColumns, partyDisplayLabel, partySearchText } from '../../components/lookupColumns'
import { usePartyGroups, partyGroupLabel } from '../../hooks/usePartyGroups'
import { useSystemSettings } from '../../layout/SystemSettingsContext'
import { useNotification } from '../../layout/NotificationContext'
import { IfPageAction } from '../../components/PermissionGuard'

const PARTY_TYPE_LABEL: Record<string, string> = { CUSTOMER: 'Müşteri', SUPPLIER: 'Tedarikçi' }
const DIMENSION_TYPE_LABEL: Record<string, string> = { CARI: 'Cari', CARI_GRUBU: 'Cari Grubu' }

/**
 * bkz. "Hesap Eşleştirme Kuralları" Faz 1 (Cari/Cari Grubu, Muhasebe > Kurulum). Otomatik
 * Yevmiye Kuralları motoru yalnızca OLAY TİPİNE göre (satış/alış/iade) sabit bir hesap
 * kullanıyordu (120.01/320.01, tüm cariler için TEK) - bu ekran belirli bir cariye ya da cari
 * grubuna özel bir hesap kodu tanımlar. Hiçbir eşleştirme tanımlanmazsa davranış aynen sürer.
 * Desen {@link SpecialTaxDefinitionListPage} ile AYNI (DataTable + Modal, fiziksel silme VAR -
 * bir eşleştirmeyi silmek o cariyi/grubu güvenle varsayılan hesaba geri döndürür).
 */
export function AccountMappingRuleListPage() {
  const [rows, setRows] = useState<AccountMappingRule[]>([])
  const [accounts, setAccounts] = useState<ChartOfAccount[]>([])
  const [editing, setEditing] = useState<AccountMappingRule | undefined>(undefined)
  const [modalOpen, setModalOpen] = useState(false)

  const load = () => {
    apiClient.get<AccountMappingRule[]>('/api/accounting/account-mappings').then((res) => setRows(res.data))
  }

  useEffect(load, [])
  useEffect(() => {
    apiClient.get<ChartOfAccount[]>('/api/accounting/chart-of-accounts').then((res) => setAccounts(res.data))
  }, [])

  const openNew = () => {
    setEditing(undefined)
    setModalOpen(true)
  }
  const openEdit = (r: AccountMappingRule) => {
    setEditing(r)
    setModalOpen(true)
  }
  const onSaved = () => {
    setModalOpen(false)
    load()
  }

  const toggleStatus = async (r: AccountMappingRule) => {
    await apiClient.put(`/api/accounting/account-mappings/${r.id}/status`, { isActive: !r.isActive })
    load()
  }

  const onDelete = async (r: AccountMappingRule) => {
    const ok = await deleteWithConfirm(() => apiClient.delete(`/api/accounting/account-mappings/${r.id}`))
    if (ok) load()
  }

  const columns: ColumnDef<AccountMappingRule>[] = [
    {
      key: 'partyType',
      header: 'Cari Tipi',
      accessor: (r) => PARTY_TYPE_LABEL[r.partyType] ?? r.partyType,
      filterType: 'enum',
      enumOptions: Object.values(PARTY_TYPE_LABEL),
      width: '130px',
    },
    {
      key: 'dimensionType',
      header: 'Boyut Tipi',
      accessor: (r) => DIMENSION_TYPE_LABEL[r.dimensionType] ?? r.dimensionType,
      filterType: 'enum',
      enumOptions: Object.values(DIMENSION_TYPE_LABEL),
      width: '140px',
    },
    { key: 'dimensionValueLabel', header: 'Cari / Cari Grubu', accessor: (r) => r.dimensionValueLabel ?? `#${r.dimensionValueId}`, filterType: 'text' },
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
      width: '120px',
      render: (r) => (
        <button
          type="button"
          className={`status-badge ${r.isActive ? 'status-approved' : 'status-cancelled'}`}
          onClick={() => toggleStatus(r)}
          title="Durumu değiştir"
        >
          {r.isActive ? 'Aktif' : 'Pasif'}
        </button>
      ),
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe', 'Kurulum', 'Cari Hesap Bağlantısı']}
        title="Cari Hesap Bağlantısı"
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
        Bir cari ya da cari grubu için özel bir hesap kodu tanımlar - tanımlamazsanız hiçbir şey
        değişmez (satış/alış faturaları bugünkü gibi 120.01/320.01'e yazılmaya devam eder).
      </p>
      <UnmatchedPartyDefaultsSection accounts={accounts} />
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => r.id!}
        onEdit={openEdit}
        onDelete={onDelete}
        searchPlaceholder="Cari / hesap kodu ara..."
        storageKey="table_account_mapping_rules_v1"
      />
      {modalOpen && (
        <Modal title={editing ? 'Hesap Eşleştirmesi Düzenle' : 'Yeni Hesap Eşleştirmesi'} onClose={() => setModalOpen(false)}>
          <AccountMappingRuleForm rule={editing} accounts={accounts} onSaved={onSaved} />
        </Modal>
      )}
    </div>
  )
}

function AccountMappingRuleForm({
  rule,
  accounts,
  onSaved,
}: {
  rule?: AccountMappingRule
  accounts: ChartOfAccount[]
  onSaved: () => void
}) {
  const { showNotification } = useNotification()
  const [partyType, setPartyType] = useState<'CUSTOMER' | 'SUPPLIER'>(rule?.partyType ?? 'CUSTOMER')
  const [dimensionType, setDimensionType] = useState<'CARI' | 'CARI_GRUBU'>(rule?.dimensionType ?? 'CARI')
  const [dimensionValueId, setDimensionValueId] = useState<number | ''>(rule?.dimensionValueId ?? '')
  const [targetAccountCode, setTargetAccountCode] = useState(rule?.targetAccountCode ?? '')
  const [isActive, setIsActive] = useState(rule?.isActive ?? true)
  const [saving, setSaving] = useState(false)

  const [customers, setCustomers] = useState<Customer[]>([])
  const [suppliers, setSuppliers] = useState<Supplier[]>([])
  useEffect(() => {
    apiClient.get<Customer[]>('/api/sales/customers').then((r) => setCustomers(r.data)).catch(() => {})
    apiClient.get<Supplier[]>('/api/purchases/suppliers').then((r) => setSuppliers(r.data)).catch(() => {})
  }, [])
  const { items: customerGroups } = usePartyGroups('CUSTOMER')
  const { items: supplierGroups } = usePartyGroups('SUPPLIER')
  const groups: PartyGroup[] = partyType === 'CUSTOMER' ? customerGroups : supplierGroups

  // bkz. sınıf yorumu - Boyut Tipi ya da Cari Tipi değişince önceki seçim geçersiz kalır.
  const resetSelection = (nextPartyType: 'CUSTOMER' | 'SUPPLIER', nextDimensionType: 'CARI' | 'CARI_GRUBU') => {
    setPartyType(nextPartyType)
    setDimensionType(nextDimensionType)
    setDimensionValueId('')
  }

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (!dimensionValueId || !targetAccountCode.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Cari/Cari Grubu ve Hedef Hesap zorunludur' })
      return
    }
    setSaving(true)
    try {
      const payload = { partyType, dimensionType, dimensionValueId, targetAccountCode: targetAccountCode.trim(), isActive }
      if (rule?.id) {
        await apiClient.put(`/api/accounting/account-mappings/${rule.id}`, payload)
      } else {
        await apiClient.post('/api/accounting/account-mappings', payload)
      }
      showNotification({ type: 'success', title: 'Kaydedildi', message: 'Hesap eşleştirmesi başarıyla kaydedildi.' })
      onSaved()
    } catch (err: any) {
      showNotification({
        type: 'error',
        title: 'Kaydedilemedi',
        message: err.response?.data?.message ?? err.response?.data?.error ?? 'Hesap eşleştirmesi kaydedilemedi',
      })
    } finally {
      setSaving(false)
    }
  }

  return (
    <form onSubmit={onSubmit}>
      <div className="form-grid-2">
        <label>
          Cari Tipi <span style={{ color: 'var(--color-danger)' }}>*</span>
          <div style={{ display: 'flex', gap: '0.4rem', marginTop: '0.3rem' }}>
            <button type="button" className={`btn btn-sm ${partyType === 'CUSTOMER' ? 'btn-primary' : 'btn-secondary'}`}
              disabled={!!rule} onClick={() => resetSelection('CUSTOMER', dimensionType)}>
              Müşteri
            </button>
            <button type="button" className={`btn btn-sm ${partyType === 'SUPPLIER' ? 'btn-primary' : 'btn-secondary'}`}
              disabled={!!rule} onClick={() => resetSelection('SUPPLIER', dimensionType)}>
              Tedarikçi
            </button>
          </div>
        </label>
        <label>
          Boyut Tipi <span style={{ color: 'var(--color-danger)' }}>*</span>
          <div style={{ display: 'flex', gap: '0.4rem', marginTop: '0.3rem' }}>
            <button type="button" className={`btn btn-sm ${dimensionType === 'CARI' ? 'btn-primary' : 'btn-secondary'}`}
              disabled={!!rule} onClick={() => resetSelection(partyType, 'CARI')}>
              Cari
            </button>
            <button type="button" className={`btn btn-sm ${dimensionType === 'CARI_GRUBU' ? 'btn-primary' : 'btn-secondary'}`}
              disabled={!!rule} onClick={() => resetSelection(partyType, 'CARI_GRUBU')}>
              Cari Grubu
            </button>
          </div>
        </label>
        <label className="form-col-span-2">
          {dimensionType === 'CARI' ? (partyType === 'CUSTOMER' ? 'Müşteri' : 'Tedarikçi') : 'Cari Grubu'}{' '}
          <span style={{ color: 'var(--color-danger)' }}>*</span>
          {dimensionType === 'CARI' ? (
            <LookupField
              options={partyType === 'CUSTOMER' ? customers : suppliers}
              getId={(p) => p.id!}
              columns={partyLookupColumns<Customer | Supplier>()}
              getDisplayLabel={partyDisplayLabel}
              searchText={partySearchText}
              value={dimensionValueId}
              onChange={(id) => setDimensionValueId(id)}
              placeholder={partyType === 'CUSTOMER' ? 'Müşteri seçin...' : 'Tedarikçi seçin...'}
              disabled={!!rule}
            />
          ) : (
            <SearchableSelect
              options={groups}
              getId={(g) => g.id!}
              getLabel={(g) => partyGroupLabel(g)}
              value={dimensionValueId}
              onChange={(id) => setDimensionValueId(id)}
              placeholder="Cari grubu seçin..."
              disabled={!!rule}
            />
          )}
        </label>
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
            {partyType === 'CUSTOMER' ? 'Varsayılan: 120.01 (Alıcılar)' : 'Varsayılan: 320.01 (Satıcılar)'} - burada
            seçilen hesap, bu cari/cari grubu için varsayılanın yerine geçer.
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

/** bkz. "Yevmiye Otomasyonu {} Token Sadeleştirmesi" Bölüm E - `FX_REVAL_AR_ACCOUNT`/
 * `FX_REVAL_AP_ACCOUNT` (Kur Değerlemesi'nde bu cari için özel bir eşleştirme YOKSA düşülecek
 * varsayılan hesap) eskiden genel Sistem Kontrol Paneli'nde gömülüydü - anlamı tam olarak bu
 * sayfanın konusu olduğundan artık buraya taşındı. `useSystemSettings()` uygulamanın PAYLAŞILAN
 * parametre önbelleği (bkz. SystemSettingsContext.tsx) - SystemControlPanelPage'in
 * `onSaveParam`'ıyla AYNI "yoksa materialize et, sonra PUT" deseni. */
function UnmatchedPartyDefaultsSection({ accounts }: { accounts: ChartOfAccount[] }) {
  const { parameters, getParam, refresh } = useSystemSettings()
  const { showNotification } = useNotification()
  const [arAccount, setArAccount] = useState('')
  const [apAccount, setApAccount] = useState('')

  useEffect(() => {
    setArAccount(getParam('FX_REVAL_AR_ACCOUNT', '120.01') ?? '120.01')
    setApAccount(getParam('FX_REVAL_AP_ACCOUNT', '320.01') ?? '320.01')
  }, [parameters]) // eslint-disable-line react-hooks/exhaustive-deps

  const save = async (paramKey: string, value: string) => {
    try {
      if (!parameters.some((p) => p.paramKey === paramKey)) {
        await apiClient.post('/api/settings/parameters', { paramKey })
      }
      await apiClient.put(`/api/settings/parameters/${paramKey}`, { value })
      await refresh()
      showNotification({ type: 'success', title: 'Kaydedildi', message: 'Varsayılan hesap güncellendi.' })
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: e.response?.data?.message ?? 'Varsayılan hesap kaydedilemedi.' })
    }
  }

  return (
    <div className="card" style={{ marginBottom: '1rem' }}>
      <strong>Eşleşmeyen cariler hangi hesaba yazılsın?</strong>
      <p className="form-hint" style={{ marginTop: '0.25rem' }}>
        Bu iki hesap yalnızca Kur Değerlemesi'nde kullanılır: bir cari için yukarıdaki tabloda
        özel bir eşleştirme TANIMLI DEĞİLSE, kambiyo kârı/zararı bu varsayılan hesaba yazılır.
      </p>
      <div className="form-grid-2" style={{ marginTop: '0.5rem' }}>
        <label>
          Alıcılar (Müşteri) Varsayılanı
          <AccountOrTokenPicker
            accounts={accounts}
            tokens={[]}
            value={arAccount}
            onChange={(code) => {
              setArAccount(code)
              save('FX_REVAL_AR_ACCOUNT', code)
            }}
            placeholder="Hesap planından bir hesap seçin..."
          />
        </label>
        <label>
          Satıcılar (Tedarikçi) Varsayılanı
          <AccountOrTokenPicker
            accounts={accounts}
            tokens={[]}
            value={apAccount}
            onChange={(code) => {
              setApAccount(code)
              save('FX_REVAL_AP_ACCOUNT', code)
            }}
            placeholder="Hesap planından bir hesap seçin..."
          />
        </label>
      </div>
    </div>
  )
}
