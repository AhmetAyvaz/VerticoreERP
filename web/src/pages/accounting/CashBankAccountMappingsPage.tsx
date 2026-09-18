import { Landmark } from 'lucide-react'
import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { CashBankAccount, ChartOfAccount } from '../../api/types'
import { AccountOrTokenPicker } from '../../components/AccountOrTokenPicker'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'

const TYPE_LABEL: Record<string, string> = { KASA: 'Kasa', BANKA: 'Banka', POS: 'POS' }

/**
 * bkz. "Hesap Eşleştirme Kuralları" - Kasa/Banka/POS kartlarının muhasebe hesap kodunu (+ POS'un
 * komisyon gider/KDV kodlarını) TEK sayfada topluca görüntüler/düzenler. Yeni bir alan/tablo
 * DEĞİL - `CashBankAccountController`'daki (`/api/finance/accounts`) AYNI alan, AYNI uç - buradan
 * yapılan değişiklik Kasa/Banka Kartı ekranında OTOMATİK görünür (aynı satır). Asıl kart (tip,
 * IBAN, komisyon oranı vb. diğer alanlar) hâlâ Kasa/Banka Kartı'ndan yönetilir.
 *
 * <p>"Cari Hesap Bağlantısı" (`AccountMappingRuleListPage.tsx`) ile AYNI DataTable+Modal deseni -
 * "+ Ekle" YOK (burada Cari'nin aksine YENİ bir kayıt oluşturulmuyor, var olan kartlar zaten
 * Finans &gt; Kasa/Banka Tanımlama'dan yönetiliyor - bu sayfa yalnızca DÜZENLER).
 */
export function CashBankAccountMappingsPage() {
  const [rows, setRows] = useState<CashBankAccount[]>([])
  const [accounts, setAccounts] = useState<ChartOfAccount[]>([])
  const [editing, setEditing] = useState<CashBankAccount | undefined>(undefined)
  const [modalOpen, setModalOpen] = useState(false)

  const load = () => {
    apiClient.get<CashBankAccount[]>('/api/finance/accounts').then((res) => setRows(res.data))
  }

  useEffect(load, [])
  useEffect(() => {
    apiClient.get<ChartOfAccount[]>('/api/accounting/chart-of-accounts').then((res) => setAccounts(res.data))
  }, [])

  const openEdit = (r: CashBankAccount) => {
    setEditing(r)
    setModalOpen(true)
  }
  const onSaved = () => {
    setModalOpen(false)
    load()
  }

  // bkz. diğer Hesap Bağlantısı sayfalarındaki AYNI fikir - "Tek Düzen Hesap Planı" ekranı her kodu ismiyle
  // gösteriyor, burada da AYNI tutarlılık sağlanır. Kod hesap planında bulunamazsa (bozuk/silinmiş
  // bir veri - canlı bulunan "CB-0001" gibi sahte kodlar örneği) "?" ile GÖRÜNÜR kalır, sessizce
  // yutulmaz - kullanıcı sorunu hemen fark eder.
  const accountLabel = (code?: string) => {
    if (!code) return '-'
    const account = accounts.find((a) => a.accountCode === code)
    return `${code} — ${account?.accountName ?? '?'}`
  }

  const columns: ColumnDef<CashBankAccount>[] = [
    { key: 'accountName', header: 'Hesap Adı', accessor: (r) => r.accountName, filterType: 'text' },
    {
      key: 'accountType',
      header: 'Tip',
      accessor: (r) => (r.accountType ? TYPE_LABEL[r.accountType] ?? r.accountType : '-'),
      filterType: 'enum',
      enumOptions: Object.values(TYPE_LABEL),
      width: '110px',
    },
    { key: 'currency', header: 'Para Birimi', accessor: (r) => r.currency ?? 'TRY', filterType: 'text', width: '110px' },
    {
      key: 'accountCode',
      header: 'Muhasebe Hesap Kodu',
      accessor: (r) => accountLabel(r.accountCode),
      filterType: 'text',
      width: '260px',
    },
    {
      key: 'commissionExpenseAccountCode',
      header: 'Komisyon Gider Kodu (POS)',
      accessor: (r) => accountLabel(r.commissionExpenseAccountCode),
      filterType: 'text',
      width: '240px',
    },
    {
      key: 'commissionVatAccountCode',
      header: 'Komisyon KDV Kodu (POS)',
      accessor: (r) => accountLabel(r.commissionVatAccountCode),
      filterType: 'text',
      width: '240px',
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe', 'Kurulum', 'Banka/Kasa Hesap Bağlantısı']}
        title="Banka/Kasa Hesap Bağlantısı"
        badge={{ icon: Landmark, text: `Toplam: ${rows.length} Hesap` }}
      />
      <p className="form-hint" style={{ marginTop: 0 }}>
        Tüm Kasa/Banka/POS kartlarının muhasebe hesap kodunu tek yerden görüp düzenleyin - burada
        yapılan değişiklik ilgili Kasa/Banka Kartı'nda da aynen görünür (aynı kayıt). Diğer kart
        bilgileri (IBAN, komisyon oranı vb.) hâlâ Finans &gt; Kasa/Banka Tanımlama'dan yönetilir.
      </p>
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => r.id!}
        onEdit={openEdit}
        searchPlaceholder="Kasa/Banka/POS ara..."
        storageKey="table_cash_bank_account_mappings_v2"
      />
      {modalOpen && editing && (
        <Modal title={`${editing.accountName} - Hesap Kodu Düzenle`} onClose={() => setModalOpen(false)}>
          <CashBankAccountMappingForm account={editing} accounts={accounts} onSaved={onSaved} />
        </Modal>
      )}
    </div>
  )
}

function CashBankAccountMappingForm({
  account,
  accounts,
  onSaved,
}: {
  account: CashBankAccount
  accounts: ChartOfAccount[]
  onSaved: () => void
}) {
  const { showNotification } = useNotification()
  const [accountCode, setAccountCode] = useState(account.accountCode ?? '')
  const [commissionExpenseAccountCode, setCommissionExpenseAccountCode] = useState(account.commissionExpenseAccountCode ?? '')
  const [commissionVatAccountCode, setCommissionVatAccountCode] = useState(account.commissionVatAccountCode ?? '')
  const [saving, setSaving] = useState(false)
  const isPos = account.accountType === 'POS'

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setSaving(true)
    try {
      await apiClient.put(`/api/finance/accounts/${account.id}`, {
        ...account,
        accountCode: accountCode.trim() || undefined,
        commissionExpenseAccountCode: isPos ? commissionExpenseAccountCode.trim() || undefined : account.commissionExpenseAccountCode,
        commissionVatAccountCode: isPos ? commissionVatAccountCode.trim() || undefined : account.commissionVatAccountCode,
      })
      showNotification({ type: 'success', title: 'Kaydedildi', message: `${account.accountName} güncellendi.` })
      onSaved()
    } catch (err: any) {
      showNotification({
        type: 'error',
        title: 'Kaydedilemedi',
        message: err.response?.data?.message ?? err.response?.data?.error ?? 'Hesap kodu kaydedilemedi',
      })
    } finally {
      setSaving(false)
    }
  }

  return (
    <form onSubmit={onSubmit}>
      <div className="form-grid-2">
        <label>
          Hesap Adı
          <input value={account.accountName} disabled />
        </label>
        <label>
          Tip
          <input value={TYPE_LABEL[account.accountType ?? ''] ?? account.accountType ?? '-'} disabled />
        </label>
        <label className="form-col-span-2">
          Muhasebe Hesap Kodu <span style={{ color: 'var(--color-danger)' }}>*</span>
          <AccountOrTokenPicker
            accounts={accounts}
            tokens={[]}
            value={accountCode}
            onChange={setAccountCode}
            placeholder="Hesap planından bir hesap seçin..."
          />
        </label>
        {isPos && (
          <>
            <label className="form-col-span-2">
              Komisyon Gider Kodu
              <AccountOrTokenPicker
                accounts={accounts}
                tokens={[]}
                value={commissionExpenseAccountCode}
                onChange={setCommissionExpenseAccountCode}
                placeholder="Hesap planından bir hesap seçin..."
              />
            </label>
            <label className="form-col-span-2">
              Komisyon KDV Kodu
              <AccountOrTokenPicker
                accounts={accounts}
                tokens={[]}
                value={commissionVatAccountCode}
                onChange={setCommissionVatAccountCode}
                placeholder="Hesap planından bir hesap seçin..."
              />
            </label>
          </>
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
