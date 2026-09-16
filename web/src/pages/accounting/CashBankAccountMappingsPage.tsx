import { Landmark } from 'lucide-react'
import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { CashBankAccount, ChartOfAccount } from '../../api/types'
import { AccountOrTokenPicker } from '../../components/AccountOrTokenPicker'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'

const TYPE_LABEL: Record<string, string> = { KASA: 'Kasa', BANKA: 'Banka', POS: 'POS' }

/**
 * bkz. "Hesap Eşleştirme Kuralları" Faz 3 (Bölüm C) - Kasa/Banka/POS kartlarının muhasebe hesap
 * kodunu (+ POS'un komisyon gider/KDV kodlarını) TEK sayfada topluca görüntüler/düzenler. Yeni
 * bir alan/tablo DEĞİL - `CashBankAccountController`'daki (`/api/finance/accounts`) AYNI alan,
 * AYNI uç - buradan yapılan değişiklik Kasa/Banka Kartı ekranında OTOMATİK görünür (aynı satır).
 * Asıl kart (tip, IBAN, komisyon oranı vb. diğer alanlar) hâlâ Kasa/Banka Kartı'ndan yönetilir.
 */
export function CashBankAccountMappingsPage() {
  const [rows, setRows] = useState<CashBankAccount[]>([])
  const [accounts, setAccounts] = useState<ChartOfAccount[]>([])
  const { showNotification } = useNotification()

  const load = () => {
    apiClient.get<CashBankAccount[]>('/api/finance/accounts').then((res) => setRows(res.data))
  }

  useEffect(load, [])
  useEffect(() => {
    apiClient.get<ChartOfAccount[]>('/api/accounting/chart-of-accounts').then((res) => setAccounts(res.data))
  }, [])

  const saveField = async (row: CashBankAccount, patch: Partial<CashBankAccount>) => {
    try {
      await apiClient.put(`/api/finance/accounts/${row.id}`, { ...row, ...patch })
      showNotification({ type: 'success', title: 'Kaydedildi', message: `${row.accountName} güncellendi.` })
      load()
    } catch (err: any) {
      showNotification({
        type: 'error',
        title: 'Kaydedilemedi',
        message: err.response?.data?.message ?? err.response?.data?.error ?? 'Hesap kodu kaydedilemedi',
      })
    }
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
      accessor: (r) => r.accountCode ?? '-',
      filterType: 'text',
      width: '280px',
      render: (r) => (
        <AccountOrTokenPicker
          accounts={accounts}
          tokens={[]}
          value={r.accountCode ?? ''}
          onChange={(code) => saveField(r, { accountCode: code })}
          placeholder="Hesap seçin..."
        />
      ),
    },
    {
      key: 'commissionExpenseAccountCode',
      header: 'Komisyon Gider Kodu (POS)',
      accessor: (r) => r.commissionExpenseAccountCode ?? '-',
      filterType: 'text',
      width: '220px',
      render: (r) =>
        r.accountType === 'POS' ? (
          <AccountOrTokenPicker
            accounts={accounts}
            tokens={[]}
            value={r.commissionExpenseAccountCode ?? ''}
            onChange={(code) => saveField(r, { commissionExpenseAccountCode: code })}
            placeholder="Hesap seçin..."
          />
        ) : (
          <span style={{ color: 'var(--color-text-muted)' }}>-</span>
        ),
    },
    {
      key: 'commissionVatAccountCode',
      header: 'Komisyon KDV Kodu (POS)',
      accessor: (r) => r.commissionVatAccountCode ?? '-',
      filterType: 'text',
      width: '220px',
      render: (r) =>
        r.accountType === 'POS' ? (
          <AccountOrTokenPicker
            accounts={accounts}
            tokens={[]}
            value={r.commissionVatAccountCode ?? ''}
            onChange={(code) => saveField(r, { commissionVatAccountCode: code })}
            placeholder="Hesap seçin..."
          />
        ) : (
          <span style={{ color: 'var(--color-text-muted)' }}>-</span>
        ),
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
        searchPlaceholder="Kasa/Banka/POS ara..."
        storageKey="table_cash_bank_account_mappings_v1"
      />
    </div>
  )
}
