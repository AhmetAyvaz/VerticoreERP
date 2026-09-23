import { Receipt } from 'lucide-react'
import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { ChartOfAccount, SpecialTaxDefinition, VatRateAccountMapping } from '../../api/types'
import { AccountOrTokenPicker } from '../../components/AccountOrTokenPicker'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { masterDataValue, useMasterData } from '../../hooks/useMasterData'
import { useNotification } from '../../layout/NotificationContext'
import { IfPageAction } from '../../components/PermissionGuard'

// bkz. sınıf yorumu - bilinçli olarak DİZİ (obje DEĞİL): '600'/'391' gibi sayı-benzeri string
// key'ler bir objede JS'in kendi kuralı gereği insertion sırası GÖZ ARDI EDİLİP küçükten büyüğe
// otomatik sıralanır (153, 191, 391, 600, 610) - motorun kendi taksonomisiyle (Satış önce) AYNI
// sırayı korumak için dizi + küçük bir lookup fonksiyonu kullanılır.
const BASE_OPTIONS: { code: string; label: string }[] = [
  { code: '600', label: 'Yurtiçi Satışlar' },
  { code: '391', label: 'Hesaplanan KDV' },
  { code: '153', label: 'Ticari Mallar (Alış/İade Girişi)' },
  { code: '191', label: 'İndirilecek KDV' },
  { code: '610', label: 'Satıştan İadeler' },
]
const baseLabel = (code: string) => BASE_OPTIONS.find((b) => b.code === code)?.label ?? code
const BASES = BASE_OPTIONS.map((b) => b.code)

/** bkz. sınıf yorumu aşağıda - KDV eşleştirmesi ve ÖTV/ÖİV tanımı (yalnızca accountCode dolu
 * olanlar) TEK bir listede birleştirilir; "Cari Hesap Bağlantısı" ile AYNI görsel/etkileşim
 * deseni (DataTable + "+ Ekle" + Modal) için ortak bir satır şekli. */
interface UnifiedRow {
  kind: 'KDV' | 'OTV'
  id: number
  label: string
  subLabel: string
  targetAccountCode: string
  targetAccountName?: string
  isActive: boolean
  vat?: VatRateAccountMapping
  otv?: SpecialTaxDefinition
}

/**
 * bkz. "Hesap Eşleştirme Kuralları" - KDV Oranı × Taban + ÖTV/ÖİV Hesap Yönlendirmesi TEK sayfada.
 * "Cari Hesap Bağlantısı" (`AccountMappingRuleListPage.tsx`) ile BİREBİR aynı UI deseni: yalnızca
 * TANIMLI eşleştirmeler listelenir (tanımsız KDV oranı/ÖTV tanımı hiç görünmez - motor formülüne/
 * varsayılanına göre çalışmaya devam eder), "+ Ekle" ile Vergi Tipi (KDV/ÖTV) seçilip ilgili
 * modal doldurulur. KDV satırının SİLİNMESİ gerçek bir DELETE (`vat-rate-account-mappings`); ÖTV
 * satırının "silinmesi" `SpecialTaxDefinition.accountCode`'u temizler (tanımın kendisi KALIR -
 * Özel Vergi Listesi'nden yönetilir, burada yalnızca hesap eşleştirmesi kaldırılır).
 */
export function TaxAccountMappingsPage() {
  const [vatRows, setVatRows] = useState<VatRateAccountMapping[]>([])
  const [taxDefs, setTaxDefs] = useState<SpecialTaxDefinition[]>([])
  const [accounts, setAccounts] = useState<ChartOfAccount[]>([])
  const [editing, setEditing] = useState<UnifiedRow | undefined>(undefined)
  const [modalOpen, setModalOpen] = useState(false)
  const { showNotification } = useNotification()

  const loadVat = () => {
    apiClient.get<VatRateAccountMapping[]>('/api/accounting/vat-rate-account-mappings').then((res) => setVatRows(res.data))
  }
  const loadOtv = () => {
    apiClient.get<SpecialTaxDefinition[]>('/api/accounting/special-taxes').then((res) => setTaxDefs(res.data))
  }
  const loadAll = () => {
    loadVat()
    loadOtv()
  }

  useEffect(loadAll, [])
  useEffect(() => {
    apiClient.get<ChartOfAccount[]>('/api/accounting/chart-of-accounts').then((res) => setAccounts(res.data))
  }, [])

  const rows: UnifiedRow[] = [
    ...vatRows.map((v): UnifiedRow => ({
      kind: 'KDV',
      id: v.id!,
      label: `${v.baseCode} - ${baseLabel(v.baseCode)}`,
      subLabel: `%${v.ratePercent}`,
      targetAccountCode: v.targetAccountCode,
      targetAccountName: v.targetAccountName,
      isActive: v.isActive ?? true,
      vat: v,
    })),
    ...taxDefs
      .filter((t) => !!t.accountCode)
      .map((t): UnifiedRow => ({
        kind: 'OTV',
        id: t.id!,
        label: t.name,
        subLabel: t.code,
        targetAccountCode: t.accountCode!,
        isActive: t.isActive ?? true,
        otv: t,
      })),
  ]

  const openNew = () => {
    setEditing(undefined)
    setModalOpen(true)
  }
  const openEdit = (r: UnifiedRow) => {
    setEditing(r)
    setModalOpen(true)
  }
  const onSaved = () => {
    setModalOpen(false)
    loadAll()
  }

  const onDelete = async (r: UnifiedRow) => {
    if (r.kind === 'KDV') {
      const ok = await deleteWithConfirm(() => apiClient.delete(`/api/accounting/vat-rate-account-mappings/${r.id}`))
      if (ok) loadAll()
      return
    }
    const ok = await deleteWithConfirm(async () => {
      const def = r.otv!
      await apiClient.put(`/api/accounting/special-taxes/${def.id}`, { ...def, accountCode: undefined })
    })
    if (ok) loadAll()
  }

  const toggleStatus = async (r: UnifiedRow) => {
    if (r.kind !== 'KDV') {
      // bkz. sınıf yorumu - ÖTV satırının "aktifliği" tanımın kendi isActive'i, bu sayfadan
      // değiştirilmez (Özel Vergi Listesi'nden yönetilir - karışıklık yaratmamak için).
      showNotification({ type: 'error', title: 'Bilgi', message: 'ÖTV tanımının durumu Özel Vergi Listesi ekranından değiştirilir.' })
      return
    }
    await apiClient.put(`/api/accounting/vat-rate-account-mappings/${r.id}/status`, { isActive: !r.isActive })
    loadAll()
  }

  const columns: ColumnDef<UnifiedRow>[] = [
    {
      key: 'kind',
      header: 'Tip',
      accessor: (r) => (r.kind === 'KDV' ? 'KDV' : 'ÖTV/ÖİV'),
      filterType: 'enum',
      enumOptions: ['KDV', 'ÖTV/ÖİV'],
      width: '110px',
    },
    { key: 'label', header: 'Taban / Tanım', accessor: (r) => r.label, filterType: 'text' },
    { key: 'subLabel', header: 'Oran / Kod', accessor: (r) => r.subLabel, filterType: 'text', width: '140px' },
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
          title={r.kind === 'KDV' ? 'Durumu değiştir' : 'Özel Vergi Listesi\'nden yönetilir'}
        >
          {r.isActive ? 'Aktif' : 'Pasif'}
        </button>
      ),
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe', 'Kurulum', 'Vergi Hesap Bağlantısı']}
        title="Vergi Hesap Bağlantısı"
        badge={{ icon: Receipt, text: `Toplam: ${rows.length} Eşleştirme` }}
        actions={
          <IfPageAction action="CREATE">
            <button type="button" className="btn btn-primary" onClick={openNew}>
              + Ekle
            </button>
          </IfPageAction>
        }
      />
      <p className="form-hint" style={{ marginTop: 0 }}>
        Bir KDV taban+oranı ya da bir ÖTV/ÖİV tanımı için özel bir hesap kodu tanımlar -
        tanımlamazsanız hiçbir şey değişmez (KDV formülle, ÖTV varsayılan 360.05'e yazılmaya
        devam eder).
      </p>
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => `${r.kind}-${r.id}`}
        onEdit={openEdit}
        onDelete={onDelete}
        searchPlaceholder="Taban / tanım / hesap kodu ara..."
        storageKey="table_tax_account_mappings_v2"
      />
      {modalOpen && (
        <Modal title={editing ? 'Vergi Hesap Eşleştirmesi Düzenle' : 'Yeni Vergi Hesap Eşleştirmesi'} onClose={() => setModalOpen(false)}>
          <TaxAccountMappingForm row={editing} accounts={accounts} taxDefs={taxDefs} onSaved={onSaved} />
        </Modal>
      )}
    </div>
  )
}

function TaxAccountMappingForm({
  row,
  accounts,
  taxDefs,
  onSaved,
}: {
  row?: UnifiedRow
  accounts: ChartOfAccount[]
  taxDefs: SpecialTaxDefinition[]
  onSaved: () => void
}) {
  const { showNotification } = useNotification()
  const [taxType, setTaxType] = useState<'KDV' | 'OTV'>(row?.kind ?? 'KDV')
  const [baseCode, setBaseCode] = useState(row?.vat?.baseCode ?? BASES[0])
  const [ratePercent, setRatePercent] = useState<number | ''>(row?.vat?.ratePercent ?? '')
  const [otvDefId, setOtvDefId] = useState<number | ''>(row?.otv?.id ?? '')
  const [targetAccountCode, setTargetAccountCode] = useState(row?.targetAccountCode ?? '')
  const [isActive, setIsActive] = useState(row?.isActive ?? true)
  const [saving, setSaving] = useState(false)
  const { items: vatRateItems } = useMasterData('VAT_RATE')

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (!targetAccountCode.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Hedef Hesap Kodu zorunludur' })
      return
    }
    if (taxType === 'KDV' && ratePercent === '') {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Oran zorunludur' })
      return
    }
    if (taxType === 'OTV' && !otvDefId) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Özel Vergi Tanımı zorunludur' })
      return
    }
    setSaving(true)
    try {
      if (taxType === 'KDV') {
        const payload = { baseCode, ratePercent: Number(ratePercent), targetAccountCode: targetAccountCode.trim(), isActive }
        if (row?.vat?.id) {
          await apiClient.put(`/api/accounting/vat-rate-account-mappings/${row.vat.id}`, payload)
        } else {
          await apiClient.post('/api/accounting/vat-rate-account-mappings', payload)
        }
      } else {
        const def = taxDefs.find((t) => t.id === otvDefId)
        if (!def) {
          showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Özel Vergi Tanımı bulunamadı' })
          setSaving(false)
          return
        }
        await apiClient.put(`/api/accounting/special-taxes/${def.id}`, { ...def, accountCode: targetAccountCode.trim() })
      }
      showNotification({ type: 'success', title: 'Kaydedildi', message: 'Vergi hesap eşleştirmesi başarıyla kaydedildi.' })
      onSaved()
    } catch (err: any) {
      showNotification({
        type: 'error',
        title: 'Kaydedilemedi',
        message: err.response?.data?.message ?? err.response?.data?.error ?? 'Vergi hesap eşleştirmesi kaydedilemedi',
      })
    } finally {
      setSaving(false)
    }
  }

  return (
    <form onSubmit={onSubmit}>
      <div className="form-grid-2">
        <label className="form-col-span-2">
          Vergi Tipi <span style={{ color: 'var(--color-danger)' }}>*</span>
          <div style={{ display: 'flex', gap: '0.4rem', marginTop: '0.3rem' }}>
            <button type="button" className={`btn btn-sm ${taxType === 'KDV' ? 'btn-primary' : 'btn-secondary'}`}
              disabled={!!row} onClick={() => setTaxType('KDV')}>
              KDV
            </button>
            <button type="button" className={`btn btn-sm ${taxType === 'OTV' ? 'btn-primary' : 'btn-secondary'}`}
              disabled={!!row} onClick={() => setTaxType('OTV')}>
              ÖTV/ÖİV
            </button>
          </div>
        </label>

        {taxType === 'KDV' ? (
          <>
            <label>
              Taban <span style={{ color: 'var(--color-danger)' }}>*</span>
              <select value={baseCode} onChange={(e) => setBaseCode(e.target.value)} disabled={!!row}>
                {BASES.map((b) => (
                  <option key={b} value={b}>
                    {b} - {baseLabel(b)}
                  </option>
                ))}
              </select>
            </label>
            <label>
              Oran <span style={{ color: 'var(--color-danger)' }}>*</span>
              <select value={ratePercent} onChange={(e) => setRatePercent(e.target.value === '' ? '' : Number(e.target.value))} disabled={!!row}>
                <option value="">Seçiniz</option>
                {vatRateItems.map((it) => {
                  const v = Number(masterDataValue(it))
                  return (
                    <option key={v} value={v}>
                      %{v}
                    </option>
                  )
                })}
              </select>
            </label>
          </>
        ) : (
          <label className="form-col-span-2">
            Özel Vergi Tanımı <span style={{ color: 'var(--color-danger)' }}>*</span>
            <select value={otvDefId} onChange={(e) => setOtvDefId(e.target.value === '' ? '' : Number(e.target.value))} disabled={!!row}>
              <option value="">Seçiniz</option>
              {taxDefs.map((t) => (
                <option key={t.id} value={t.id}>
                  {t.code} - {t.name}
                </option>
              ))}
            </select>
          </label>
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
            {taxType === 'KDV'
              ? 'Burada seçilen hesap, bu taban/oran için formülün (taban.oran) yerine geçer.'
              : 'Varsayılan: 360.05 - burada seçilen hesap, bu ÖTV/ÖİV tanımı için varsayılanın yerine geçer.'}
          </span>
        </label>
        {taxType === 'KDV' && (
          <label className="field-checkbox form-col-span-2">
            <input type="checkbox" checked={isActive} onChange={(e) => setIsActive(e.target.checked)} />
            Aktif
          </label>
        )}
      </div>
      <div className="card-actions">
        <button type="submit" className="btn btn-primary" disabled={saving}>
          Kaydet
        </button>
      </div>
    </form>
  )
}
