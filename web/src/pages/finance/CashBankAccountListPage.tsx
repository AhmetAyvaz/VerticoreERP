import { Pencil, Plus, Wallet } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { CashBankAccount } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { ExcelDataOperationsDropdown } from '../../components/ExcelDataOperationsDropdown'
import { PageHeader } from '../../components/PageHeader'
import { PermissionGuard } from '../../components/PermissionGuard'

const ACCOUNT_TYPE_LABELS: Record<string, string> = { KASA: 'Kasa', BANKA: 'Banka', POS: 'POS' }

const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

/**
 * bkz. "SERP Fatura, e-İrsaliye, Stok, Finans, Yevmiye Fişi ve Bilanço Modülleri..." master
 * prompt bölüm 2 - "Kasa/Banka Listesi": eskiden `CashBankAccountFormPage.tsx`nin İÇİNE
 * gömülü inline "Yeni Kart Ekle" formu buradan TAMAMEN kaldırıldı; bu sayfa artık YALNIZCA
 * tablo + `[ + Yeni Kart Ekle ]` (ayrı forma yönlendirir) + satır başına "Düzenle" (aynı
 * forma `?id=` ile yönlendirir) içerir - Stok/Ürün Listesi'nin Liste/Form ayrımıyla AYNI
 * mimari (bkz. ProductListPage.tsx/ProductFormPage.tsx).
 */
export function CashBankAccountListPage() {
  const navigate = useNavigate()
  const [accounts, setAccounts] = useState<CashBankAccount[]>([])

  const load = () => {
    apiClient.get<CashBankAccount[]>('/api/finance/accounts').then((res) => setAccounts(res.data))
  }

  useEffect(load, [])

  const bankAccounts = accounts.filter((a) => a.accountType === 'BANKA')

  const columns: ColumnDef<CashBankAccount>[] = [
    { key: 'accountName', header: 'Hesap Adı', accessor: (a) => a.accountName, filterType: 'text' },
    {
      key: 'accountType',
      header: 'Tip',
      accessor: (a) => ACCOUNT_TYPE_LABELS[a.accountType ?? ''] ?? a.accountType ?? '-',
      filterType: 'enum',
      enumOptions: ['KASA', 'BANKA', 'POS'],
      render: (a) => (
        <span className={`status-badge ${a.accountType === 'POS' ? 'status-default' : a.accountType === 'BANKA' ? 'status-approved' : 'status-draft'}`}>
          {ACCOUNT_TYPE_LABELS[a.accountType ?? ''] ?? a.accountType}
        </span>
      ),
    },
    {
      key: 'bankName',
      header: 'Banka',
      accessor: (a) => (a.accountType === 'POS' ? (bankAccounts.find((b) => b.id === a.linkedBankAccountId)?.accountName ?? '-') : (a.bankName ?? '-')),
      filterType: 'text',
    },
    { key: 'iban', header: 'IBAN', accessor: (a) => a.iban ?? '-', filterType: 'text' },
    { key: 'accountCode', header: 'TDHP Kodu', accessor: (a) => a.accountCode ?? '-', filterType: 'text' },
    { key: 'currency', header: 'Para Birimi', accessor: (a) => a.currency ?? '-', filterType: 'text' },
    { key: 'currentBalance', header: 'Bakiye', accessor: (a) => a.currentBalance ?? 0, render: (a) => money(a.currentBalance), filterType: 'numberRange' },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Finans Yönetimi', 'Kurulum', 'Kasa/Banka Listesi']}
        title="Kasa/Banka Listesi"
        badge={{ icon: Wallet, text: `Toplam: ${accounts.length} Kart` }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <ExcelDataOperationsDropdown entityKey="CASH_BANK_ACCOUNTS" entityLabel="Kasa/Banka" onImported={load} />
            <PermissionGuard permission="FINANCE.ACCOUNTS.CREATE">
              <button type="button" className="btn btn-primary" onClick={() => navigate('/finance/accounts/form')}>
                <Plus size={16} /> Yeni Kart Ekle
              </button>
            </PermissionGuard>
          </div>
        }
      />
      <DataTable
        rows={accounts}
        columns={columns}
        getRowId={(a) => a.id!}
        searchPlaceholder="Kart ara..."
        actionsWidth="90px"
        renderRowActions={(a) => (
          /* bkz. PROGRESS madde 144/10 - metin butonu ikon aksiyona dönüştürüldü. */
          <PermissionGuard permission="FINANCE.ACCOUNTS.UPDATE">
            <button type="button" className="icon-btn icon-btn-edit" title="Düzenle" onClick={() => navigate(`/finance/accounts/form?id=${a.id}`)}>
              <Pencil size={15} />
            </button>
          </PermissionGuard>
        )}
      />
    </div>
  )
}
