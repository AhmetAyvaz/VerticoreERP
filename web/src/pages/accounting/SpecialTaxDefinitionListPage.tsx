import { Percent } from 'lucide-react'
import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { ChartOfAccount, SpecialTaxDefinition } from '../../api/types'
import { AccountOrTokenPicker } from '../../components/AccountOrTokenPicker'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { IfPageAction } from '../../components/PermissionGuard'

/**
 * bkz. UI/UX Yeniden Tasarım Paketi madde 12 - "Özel Vergi Listesi" (Muhasebe > Tanımlamalar).
 * Ürün formundaki ÖTV/ÖİV alanları artık bu tanım listesinden seçilir (dropdown, seçim yapılınca
 * nispi oran/maktu tutar/GİB kodu ürüne SNAPSHOT olarak kopyalanır - canlı FK değil, ileride bir
 * tanımın oranı düzeltilirse geçmiş faturaların matematiği geriye dönük değişmesin diye).
 * Fiziksel silme yok (yalnızca Aktif/Pasif) - `ProductTypeListPage.tsx` ile AYNI desen.
 */
export function SpecialTaxDefinitionListPage() {
  const [rows, setRows] = useState<SpecialTaxDefinition[]>([])
  const [accounts, setAccounts] = useState<ChartOfAccount[]>([])
  const [editing, setEditing] = useState<SpecialTaxDefinition | undefined>(undefined)
  const [modalOpen, setModalOpen] = useState(false)

  const load = () => {
    apiClient.get<SpecialTaxDefinition[]>('/api/accounting/special-taxes').then((res) => setRows(res.data))
  }

  useEffect(load, [])
  useEffect(() => {
    apiClient.get<ChartOfAccount[]>('/api/accounting/chart-of-accounts').then((res) => setAccounts(res.data))
  }, [])

  const openNew = () => {
    setEditing(undefined)
    setModalOpen(true)
  }
  const openEdit = (t: SpecialTaxDefinition) => {
    setEditing(t)
    setModalOpen(true)
  }
  const onSaved = () => {
    setModalOpen(false)
    load()
  }

  const toggleStatus = async (t: SpecialTaxDefinition) => {
    await apiClient.put(`/api/accounting/special-taxes/${t.id}/status`, { isActive: !t.isActive })
    load()
  }

  const columns: ColumnDef<SpecialTaxDefinition>[] = [
    { key: 'code', header: 'Kod', accessor: (t) => t.code, filterType: 'text', width: '140px' },
    { key: 'name', header: 'Vergi Adı', accessor: (t) => t.name, filterType: 'text' },
    { key: 'gibListNo', header: 'GİB Liste No', accessor: (t) => t.gibListNo ?? '-', filterType: 'text', width: '150px' },
    {
      key: 'ratePercent',
      header: 'Nispi Oran (%)',
      accessor: (t) => t.ratePercent ?? 0,
      filterType: 'numberRange',
      width: '150px',
    },
    {
      key: 'fixedAmount',
      header: 'Maktu Tutar (₺/birim)',
      accessor: (t) => t.fixedAmount ?? 0,
      filterType: 'numberRange',
      width: '170px',
    },
    {
      key: 'accountCode',
      header: 'Muhasebe Hesap Kodu',
      accessor: (t) => t.accountCode ?? '-',
      filterType: 'text',
      width: '170px',
    },
    {
      key: 'isActive',
      header: 'Durum',
      accessor: (t) => (t.isActive ? 'Aktif' : 'Pasif'),
      filterType: 'enum',
      enumOptions: ['Aktif', 'Pasif'],
      width: '120px',
      render: (t) => (
        <button
          type="button"
          className={`status-badge ${t.isActive ? 'status-approved' : 'status-cancelled'}`}
          onClick={() => toggleStatus(t)}
          title="Durumu değiştir"
        >
          {t.isActive ? 'Aktif' : 'Pasif'}
        </button>
      ),
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe', 'Tanımlamalar', 'Özel Vergi Listesi']}
        title="Özel Vergi Listesi"
        badge={{ icon: Percent, text: `Toplam: ${rows.length} Tanım` }}
        actions={
          <IfPageAction action="CREATE">
            <button type="button" className="btn btn-primary" onClick={openNew}>
              + Yeni Özel Vergi Tanımı
            </button>
          </IfPageAction>
        }
      />
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(t) => t.id!}
        onEdit={openEdit}
        searchPlaceholder="Özel vergi tanımı ara..."
        storageKey="table_special_tax_definitions_v1"
      />
      {modalOpen && (
        <Modal title={editing ? 'Özel Vergi Tanımı Düzenle' : 'Yeni Özel Vergi Tanımı'} onClose={() => setModalOpen(false)}>
          <SpecialTaxDefinitionForm definition={editing} accounts={accounts} onSaved={onSaved} />
        </Modal>
      )}
    </div>
  )
}

function SpecialTaxDefinitionForm({
  definition,
  accounts,
  onSaved,
}: {
  definition?: SpecialTaxDefinition
  accounts: ChartOfAccount[]
  onSaved: () => void
}) {
  const { showNotification } = useNotification()
  const [code, setCode] = useState(definition?.code ?? '')
  const [name, setName] = useState(definition?.name ?? '')
  const [gibListNo, setGibListNo] = useState(definition?.gibListNo ?? '')
  const [ratePercent, setRatePercent] = useState(String(definition?.ratePercent ?? 0))
  const [fixedAmount, setFixedAmount] = useState(String(definition?.fixedAmount ?? 0))
  const [accountCode, setAccountCode] = useState(definition?.accountCode ?? '')
  const [isActive, setIsActive] = useState(definition?.isActive ?? true)
  const [saving, setSaving] = useState(false)

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (!code.trim() || !name.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Kod ve Vergi Adı zorunludur' })
      return
    }
    setSaving(true)
    try {
      const payload = {
        code: code.trim(),
        name: name.trim(),
        gibListNo: gibListNo.trim() || undefined,
        ratePercent: Number(ratePercent) || 0,
        fixedAmount: Number(fixedAmount) || 0,
        accountCode: accountCode.trim() || undefined,
        isActive,
      }
      if (definition?.id) {
        await apiClient.put(`/api/accounting/special-taxes/${definition.id}`, payload)
      } else {
        await apiClient.post('/api/accounting/special-taxes', payload)
      }
      showNotification({ type: 'success', title: 'Kaydedildi', message: `${name} başarıyla kaydedildi.` })
      onSaved()
    } catch (err: any) {
      showNotification({
        type: 'error',
        title: 'Kaydedilemedi',
        message: err.response?.data?.message ?? err.response?.data?.error ?? 'Özel vergi tanımı kaydedilemedi',
      })
    } finally {
      setSaving(false)
    }
  }

  return (
    <form onSubmit={onSubmit}>
      <div className="form-grid-2">
        <label>
          Kod <span style={{ color: 'var(--color-danger)' }}>*</span>
          <input value={code} onChange={(e) => setCode(e.target.value.toUpperCase())} required placeholder="Örn. OTV-I" />
        </label>
        <label>
          GİB Liste No
          <input value={gibListNo} onChange={(e) => setGibListNo(e.target.value)} placeholder="Örn. I / II-A / III / IV" />
        </label>
        <label className="form-col-span-2">
          Vergi Adı <span style={{ color: 'var(--color-danger)' }}>*</span>
          <input value={name} onChange={(e) => setName(e.target.value)} required />
        </label>
        <label>
          Nispi Oran (%)
          <input type="number" min={0} step="0.0001" value={ratePercent} onChange={(e) => setRatePercent(e.target.value)} />
        </label>
        <label>
          Maktu Tutar (ana birim başına)
          <input type="number" min={0} step="0.0001" value={fixedAmount} onChange={(e) => setFixedAmount(e.target.value)} />
        </label>
        <span className="form-hint form-col-span-2">
          İkisi de kullanılabilir - ÖTV/ÖİV tutarı = net tutar × nispi oran% + ana birim miktarı × maktu tutar (KDV matrahına dahil edilir).
        </span>
        <label className="form-col-span-2">
          Muhasebe Hesap Kodu
          <AccountOrTokenPicker
            accounts={accounts}
            tokens={[]}
            value={accountCode}
            onChange={setAccountCode}
            placeholder="Boş bırakılırsa varsayılan 360.05 kullanılır..."
          />
          <span className="form-hint">
            Opsiyonel - bu vergiye tabi kalemlerin yevmiye kaydında kullanılacağı hesap (bkz.
            Muhasebe &gt; Kurulum &gt; Vergi Hesap Bağlantısı). Boş bırakılırsa tüm ÖTV/ÖİV'ler
            varsayılan 360.05 hesabına yazılmaya devam eder.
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
