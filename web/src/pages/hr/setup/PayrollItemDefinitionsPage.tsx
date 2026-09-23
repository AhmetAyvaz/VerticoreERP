import { ListPlus } from 'lucide-react'
import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../../api/client'
import type { ChartOfAccount, PayrollItemDefinition } from '../../../api/types'
import { AccountOrTokenPicker } from '../../../components/AccountOrTokenPicker'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../../components/DataTable'
import { Modal } from '../../../components/Modal'
import { PageHeader } from '../../../components/PageHeader'
import { useNotification } from '../../../layout/NotificationContext'
import { IfPageAction } from '../../../components/PermissionGuard'

const ITEM_TYPE_LABEL: Record<string, string> = { EARNING: 'Kazanç', DEDUCTION: 'Kesinti' }
const TAX_TREATMENT_LABEL: Record<string, string> = {
  TAXABLE: 'Vergiye Tabi (Brüte Eklenir)',
  FULLY_EXEMPT: 'Tamamen İstisna (Doğrudan Nete)',
  EXEMPT_WITH_DAILY_CAP: 'Günlük Tavana Kadar İstisna',
}

/**
 * bkz. PROGRESS madde 237 FAZ 3 - "Genelleştirilmiş Kazanç/Kesinti Kalemi" sistemi. Bugüne kadar
 * Yemek/Yol dışında yeni bir yardım/ikramiye/kesinti TİPİ eklemek kod değişikliği gerektiriyordu
 * (bkz. hafıza hr-module-comprehensive-overhaul-plan.md) - bu ekran (İK &gt; Kurulum) artık bunu
 * koda dokunmadan tanımlar. Tanımlanan kalemler Bordro Dönem Detayı'ndaki satır-detay modalından
 * "Kalem Ekle" ile bir çalışanın o ayki bordrosuna eklenebilir (bkz. PayrollPeriodDetailPage.tsx).
 * Desen {@link AccountMappingRuleListPage} İLE AYNI (DataTable + Modal, fiziksel silme VAR).
 */
export function PayrollItemDefinitionsPage() {
  const [rows, setRows] = useState<PayrollItemDefinition[]>([])
  const [accounts, setAccounts] = useState<ChartOfAccount[]>([])
  const [editing, setEditing] = useState<PayrollItemDefinition | undefined>(undefined)
  const [modalOpen, setModalOpen] = useState(false)

  const load = () => {
    apiClient.get<PayrollItemDefinition[]>('/api/hr/payroll/item-definitions').then((res) => setRows(res.data))
  }
  useEffect(load, [])
  useEffect(() => {
    apiClient.get<ChartOfAccount[]>('/api/accounting/chart-of-accounts').then((res) => setAccounts(res.data))
  }, [])

  const openNew = () => {
    setEditing(undefined)
    setModalOpen(true)
  }
  const openEdit = (r: PayrollItemDefinition) => {
    setEditing(r)
    setModalOpen(true)
  }
  const onSaved = () => {
    setModalOpen(false)
    load()
  }

  const toggleStatus = async (r: PayrollItemDefinition) => {
    await apiClient.put(`/api/hr/payroll/item-definitions/${r.id}/status`, { isActive: !r.isActive })
    load()
  }

  const onDelete = async (r: PayrollItemDefinition) => {
    const ok = await deleteWithConfirm(() => apiClient.delete(`/api/hr/payroll/item-definitions/${r.id}`))
    if (ok) load()
  }

  const columns: ColumnDef<PayrollItemDefinition>[] = [
    { key: 'code', header: 'Kod', accessor: (r) => r.code, filterType: 'text', width: '140px' },
    { key: 'name', header: 'Kalem Adı', accessor: (r) => r.name, filterType: 'text' },
    {
      key: 'itemType',
      header: 'Tip',
      accessor: (r) => ITEM_TYPE_LABEL[r.itemType] ?? r.itemType,
      filterType: 'enum',
      enumOptions: Object.values(ITEM_TYPE_LABEL),
      width: '120px',
      render: (r) => (
        <span className={`status-badge ${r.itemType === 'EARNING' ? 'status-approved' : 'status-cancelled'}`}>
          {ITEM_TYPE_LABEL[r.itemType] ?? r.itemType}
        </span>
      ),
    },
    {
      key: 'taxTreatment',
      header: 'Vergi Muamelesi',
      accessor: (r) => (r.itemType === 'EARNING' ? TAX_TREATMENT_LABEL[r.taxTreatment] ?? r.taxTreatment : '-'),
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
        breadcrumb={['İnsan Kaynakları', 'Kurulum', 'Bordro Kalem Tanımları']}
        title="Bordro Kalem Tanımları"
        badge={{ icon: ListPlus, text: `Toplam: ${rows.length} Kalem` }}
        actions={
          <IfPageAction action="CREATE">
            <button type="button" className="btn btn-primary" onClick={openNew}>
              + Yeni Kalem Tanımı
            </button>
          </IfPageAction>
        }
      />
      <p className="form-hint" style={{ marginTop: 0 }}>
        Yemek/Yol yardımı dışında (İkramiye, Erzak Yardımı, Bayram İkramiyesi vb.) yeni bir kazanç
        ya da kesinti TİPİ burada tanımlanır - tanımladıktan sonra Bordro Dönem Detayı'nda bir
        satırın "Kalem Ekle" bölümünden o ayki bordroya eklenebilir. Kesinti kalemleri her zaman
        net'ten düşer, SGK/Gelir Vergisi matrahını etkilemez (Avans Kesintisi İLE AYNI mantık).
      </p>
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => r.id!}
        onEdit={openEdit}
        onDelete={onDelete}
        searchPlaceholder="Kod / kalem adı ara..."
        storageKey="table_payroll_item_definitions_v1"
      />
      {modalOpen && (
        <Modal title={editing ? 'Bordro Kalemi Düzenle' : 'Yeni Bordro Kalemi'} onClose={() => setModalOpen(false)}>
          <PayrollItemDefinitionForm definition={editing} accounts={accounts} onSaved={onSaved} />
        </Modal>
      )}
    </div>
  )
}

function PayrollItemDefinitionForm({ definition, accounts, onSaved }: { definition?: PayrollItemDefinition; accounts: ChartOfAccount[]; onSaved: () => void }) {
  const { showNotification } = useNotification()
  const [code, setCode] = useState(definition?.code ?? '')
  const [name, setName] = useState(definition?.name ?? '')
  const [itemType, setItemType] = useState<'EARNING' | 'DEDUCTION'>(definition?.itemType ?? 'EARNING')
  const [taxTreatment, setTaxTreatment] = useState<'TAXABLE' | 'FULLY_EXEMPT' | 'EXEMPT_WITH_DAILY_CAP'>(definition?.taxTreatment ?? 'TAXABLE')
  const [exemptDailyCapParamKey, setExemptDailyCapParamKey] = useState(definition?.exemptDailyCapParamKey ?? '')
  const [accountCode, setAccountCode] = useState(definition?.accountCode ?? '')
  const [isActive, setIsActive] = useState(definition?.isActive ?? true)
  const [saving, setSaving] = useState(false)

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (!code.trim() || !name.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Kod ve Kalem Adı zorunludur' })
      return
    }
    if (itemType === 'EARNING' && taxTreatment === 'EXEMPT_WITH_DAILY_CAP' && !exemptDailyCapParamKey.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Günlük istisna tavanı için bir parametre anahtarı zorunludur (örn. HR_MEAL_EXEMPT_DAILY)' })
      return
    }
    setSaving(true)
    try {
      const payload = {
        code: code.trim(),
        name: name.trim(),
        itemType,
        taxTreatment: itemType === 'EARNING' ? taxTreatment : 'TAXABLE',
        exemptDailyCapParamKey: itemType === 'EARNING' && taxTreatment === 'EXEMPT_WITH_DAILY_CAP' ? exemptDailyCapParamKey.trim() : null,
        accountCode: accountCode.trim() ? accountCode.trim() : null,
        isActive,
      }
      if (definition?.id) {
        await apiClient.put(`/api/hr/payroll/item-definitions/${definition.id}`, payload)
      } else {
        await apiClient.post('/api/hr/payroll/item-definitions', payload)
      }
      showNotification({ type: 'success', title: 'Kaydedildi', message: 'Bordro kalemi başarıyla kaydedildi.' })
      onSaved()
    } catch (err) {
      const e2 = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: e2.response?.data?.message ?? 'Bordro kalemi kaydedilemedi' })
    } finally {
      setSaving(false)
    }
  }

  return (
    <form onSubmit={onSubmit}>
      <div className="form-grid-2">
        <label>
          Kod <span style={{ color: 'var(--color-danger)' }}>*</span>
          <input value={code} onChange={(e) => setCode(e.target.value)} placeholder="ORN: IKRAMIYE" />
        </label>
        <label>
          Kalem Adı <span style={{ color: 'var(--color-danger)' }}>*</span>
          <input value={name} onChange={(e) => setName(e.target.value)} placeholder="Örn: Bayram İkramiyesi" />
        </label>
        <label>
          Kalem Tipi <span style={{ color: 'var(--color-danger)' }}>*</span>
          <div style={{ display: 'flex', gap: '0.4rem', marginTop: '0.3rem' }}>
            <button type="button" className={`btn btn-sm ${itemType === 'EARNING' ? 'btn-primary' : 'btn-secondary'}`} onClick={() => setItemType('EARNING')}>
              Kazanç
            </button>
            <button type="button" className={`btn btn-sm ${itemType === 'DEDUCTION' ? 'btn-primary' : 'btn-secondary'}`} onClick={() => setItemType('DEDUCTION')}>
              Kesinti
            </button>
          </div>
        </label>
        {itemType === 'EARNING' && (
          <label>
            Vergi Muamelesi <span style={{ color: 'var(--color-danger)' }}>*</span>
            <select value={taxTreatment} onChange={(e) => setTaxTreatment(e.target.value as typeof taxTreatment)}>
              {Object.entries(TAX_TREATMENT_LABEL).map(([value, label]) => (
                <option key={value} value={value}>{label}</option>
              ))}
            </select>
          </label>
        )}
        {itemType === 'EARNING' && taxTreatment === 'EXEMPT_WITH_DAILY_CAP' && (
          <label className="form-col-span-2">
            İstisna Parametre Anahtarı <span style={{ color: 'var(--color-danger)' }}>*</span>
            <input
              value={exemptDailyCapParamKey}
              onChange={(e) => setExemptDailyCapParamKey(e.target.value)}
              placeholder="Örn: HR_MEAL_EXEMPT_DAILY"
            />
            <span className="form-hint">
              Yıl-Bazlı Bordro Parametreleri'nde (İK &gt; Kurulum) tanımlı bir günlük tutar
              parametresinin anahtarı - günlük tavan × çalışılan gün kadarı istisna, kalanı brüte
              eklenir (Yemek/Yol Yardımı İLE AYNI mantık).
            </span>
          </label>
        )}
        <label className="form-col-span-2">
          Hesap Kodu (opsiyonel)
          <AccountOrTokenPicker
            accounts={accounts}
            tokens={[]}
            value={accountCode}
            onChange={setAccountCode}
            placeholder="Boş bırakılırsa bordronun genel hesaplarına gömülü kalır..."
          />
          <span className="form-hint">
            Doldurulursa bu kalemin tutarı, Finansa Tahakkuk Ettirilirken doğrudan bu hesaba
            yazılır (Personel Hesap Bağlantısı motoru) - boş bırakılırsa bugünkü gibi bordronun
            genel gider/kesinti hesaplarının içinde görünmeye devam eder.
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
