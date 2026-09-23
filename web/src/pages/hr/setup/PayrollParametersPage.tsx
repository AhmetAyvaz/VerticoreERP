import { useEffect, useState, type FormEvent } from 'react'
import { SlidersHorizontal } from 'lucide-react'
import { apiClient } from '../../../api/client'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../../components/DataTable'
import { Modal } from '../../../components/Modal'
import { PageHeader } from '../../../components/PageHeader'
import { useNotification } from '../../../layout/NotificationContext'
import { DateField } from '../../../components/DateField'
import { IfPageAction } from '../../../components/PermissionGuard'

interface ParamVersion {
  id?: number
  paramKey: string
  validFrom: string
  paramValue: string
  note?: string
}

const KNOWN_KEYS = [
  'HR_MIN_WAGE_GROSS', 'HR_SGK_CEILING', 'HR_SGK_EMPLOYEE_RATE', 'HR_UNEMPLOYMENT_EMPLOYEE_RATE',
  'HR_SGK_EMPLOYER_RATE', 'HR_UNEMPLOYMENT_EMPLOYER_RATE', 'HR_STAMP_TAX_RATE', 'HR_INCOME_TAX_BRACKETS',
  'HR_DISABILITY_DEDUCTION_1', 'HR_DISABILITY_DEDUCTION_2', 'HR_DISABILITY_DEDUCTION_3', 'HR_BES_RATE',
  'HR_SEVERANCE_CEILING', 'HR_MEAL_EXEMPT_DAILY', 'HR_TRANSPORT_EXEMPT_DAILY',
  'HR_SGK_INCENTIVE_5510_RATE', 'HR_SGK_INCENTIVE_6111_RATE', 'HR_SGK_INCENTIVE_7103_RATE',
  'HR_SGK_INCENTIVE_DEFAULT_RATE',
]

const empty: ParamVersion = { paramKey: '', validFrom: new Date().toISOString().slice(0, 10), paramValue: '', note: '' }

/** bkz. PROGRESS madde 135 BÖLÜM D ([TC-OZLUK-021]) - yıl-bazlı bordro parametre versiyonları:
 * asgari ücret, SGK tavanı, GV dilimleri, yemek/yol istisnası, teşvik oranları geçerlilik
 * tarihine göre yönetilir; geriye dönük bordro doğru versiyonla hesaplanır.
 *
 * bkz. UI Standardizasyon turu - eskiden sayfa içinde daima açık/kapalı bir `<div className=
 * "card">` inline form + satıra tıklayınca formu dolduran plain `<table>` kullanıyordu; Modal +
 * DataTable desenine geçirildi. BİLİNÇLİ FARK ({@link LeaveTypeRulesPage}'in AKSİNE): kullanıcı
 * onayıyla geçmiş versiyonlar SALT-OKUNUR kalır - "+ Yeni Versiyon" modalı HER ZAMAN boş formla
 * açılır (satıra tıklayınca doldurma davranışı TAMAMEN kaldırıldı), DataTable'a `onEdit`
 * VERİLMEZ (yalnızca `onDelete`) - versiyon geçmişi bir denetim kaydı gibi davranır. */
export function PayrollParametersPage() {
  const [rows, setRows] = useState<ParamVersion[]>([])
  const [modalOpen, setModalOpen] = useState(false)

  const load = () => apiClient.get<ParamVersion[]>('/api/hr/setup/payroll-parameters').then((r) => setRows(r.data))
  useEffect(() => { load() }, [])

  const onSaved = () => {
    setModalOpen(false)
    load()
  }

  const onDelete = async (r: ParamVersion) => {
    const ok = await deleteWithConfirm(() => apiClient.delete(`/api/hr/setup/payroll-parameters/${r.id}`))
    if (ok) load()
  }

  const columns: ColumnDef<ParamVersion>[] = [
    { key: 'paramKey', header: 'Anahtar', accessor: (r) => r.paramKey, filterType: 'text', width: '220px' },
    { key: 'validFrom', header: 'Geçerlilik', accessor: (r) => r.validFrom, filterType: 'dateRange', width: '130px' },
    { key: 'paramValue', header: 'Değer', accessor: (r) => r.paramValue, filterType: 'text' },
    { key: 'note', header: 'Not', accessor: (r) => r.note ?? '-', filterType: 'text' },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['İnsan Kaynakları', 'Kurulum', 'Yıl-Bazlı Bordro Parametreleri']}
        title="Yıl-Bazlı Bordro Parametreleri"
        badge={{ icon: SlidersHorizontal, text: 'Geçerlilik tarihine göre versiyonlanır' }}
        actions={
          <IfPageAction action="CREATE">
            <button type="button" className="btn btn-primary" onClick={() => setModalOpen(true)}>
              + Yeni Versiyon
            </button>
          </IfPageAction>
        }
      />
      <p className="form-hint" style={{ marginTop: 0 }}>
        Geçmiş versiyonlar denetim kaydı gibi salt-okunurdur - yalnızca yeni bir versiyon eklenebilir ya da (hatalıysa) silinebilir.
      </p>
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => r.id!}
        onDelete={onDelete}
        searchPlaceholder="Anahtar / değer / not ara..."
        storageKey="table_payroll_parameters_v1"
      />
      {modalOpen && (
        <Modal title="Yeni Bordro Parametre Versiyonu" onClose={() => setModalOpen(false)}>
          <PayrollParamForm onSaved={onSaved} />
        </Modal>
      )}
    </div>
  )
}

function PayrollParamForm({ onSaved }: { onSaved: () => void }) {
  const { showNotification } = useNotification()
  const [form, setForm] = useState<ParamVersion>(empty)
  const [saving, setSaving] = useState(false)

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (!form.paramKey.trim() || !form.paramValue.trim() || !form.validFrom) {
      showNotification({ type: 'error', title: 'Eksik', message: 'Anahtar, değer ve geçerlilik tarihi zorunludur.' })
      return
    }
    setSaving(true)
    try {
      await apiClient.post('/api/hr/setup/payroll-parameters', form)
      showNotification({ type: 'success', title: 'Kaydedildi', message: 'Parametre versiyonu kaydedildi.' })
      onSaved()
    } catch (err) {
      const e2 = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: e2.response?.data?.message ?? 'Hata' })
    } finally {
      setSaving(false)
    }
  }

  return (
    <form onSubmit={onSubmit}>
      <div className="form-grid-2">
        <label>
          Parametre Anahtarı <span style={{ color: 'var(--color-danger)' }}>*</span>
          <input list="hr-param-keys" value={form.paramKey} onChange={(e) => setForm({ ...form, paramKey: e.target.value })} />
          <datalist id="hr-param-keys">{KNOWN_KEYS.map((k) => <option key={k} value={k} />)}</datalist>
        </label>
        <label>
          Geçerlilik Başlangıcı <span style={{ color: 'var(--color-danger)' }}>*</span>
          <DateField value={form.validFrom} onChange={(e) => setForm({ ...form, validFrom: e.target.value })} />
        </label>
        <label>
          Değer <span style={{ color: 'var(--color-danger)' }}>*</span>
          <input value={form.paramValue} onChange={(e) => setForm({ ...form, paramValue: e.target.value })}
            placeholder="ör. 26005.50 veya 158000:15,330000:20,..." />
        </label>
        <label>
          Not
          <input value={form.note ?? ''} onChange={(e) => setForm({ ...form, note: e.target.value })} />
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
