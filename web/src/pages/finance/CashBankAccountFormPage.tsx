import { Wallet } from 'lucide-react'
import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { CashBankAccount } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'
import { isFieldActive, useFieldDefinitions } from '../../hooks/useFieldDefinitions'
import { masterDataValue, useMasterData, withPreservedValue } from '../../hooks/useMasterData'

const SCREEN_KEY = 'finance.accounts.form'

const ACCOUNT_TYPE_LABELS: Record<string, string> = { KASA: 'Kasa', BANKA: 'Banka', POS: 'POS' }

const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

const emptyForm = {
  id: undefined as number | undefined,
  accountName: '',
  accountType: 'KASA' as 'KASA' | 'BANKA' | 'POS',
  currency: 'TRY',
  bankName: '',
  branchNo: '',
  accountNo: '',
  iban: '',
  accountCode: '',
  linkedBankAccountId: '',
  commissionRate: '',
  commissionVatRate: '20',
  valorDays: '',
  commissionExpenseAccountCode: '',
  commissionVatAccountCode: '',
}

/**
 * bkz. serp-spec.md SS4.1 (Kasa/Banka Kart Tanimlama), SS0.1/SS1/SS4/SS13.
 *
 * <p>bkz. "SERP Finans, Kasa/Banka, POS ve Tahsilat/Odeme Modulu..." master prompt bolum 1
 * - Hesap Tipi secimine gore TAM dinamik form (Kasa: yalnizca Hesap Adi/Para Birimi/TDHP
 * Kodu; Banka: +Banka Adi/Sube No/Hesap No/IBAN; POS: +Bagli Banka/Komisyon Orani/Komisyon
 * KDV Orani/Valor Gun Sayisi/POS TDHP Kodu/Komisyon Gider Kodu/Komisyon KDV Kodu). Tablo
 * artik `DataTable` (Tipine gore filtrelenebilir enum sutunu + reaktif Bakiye) kullanir.
 */
export function CashBankAccountFormPage() {
  const { fields } = useFieldDefinitions(SCREEN_KEY)
  const { items: currencyItems } = useMasterData('CURRENCY')
  const [accounts, setAccounts] = useState<CashBankAccount[]>([])
  const [form, setForm] = useState(emptyForm)
  const [error, setError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)

  const accountNameActive = isFieldActive(fields, 'account_name')
  const accountTypeActive = isFieldActive(fields, 'account_type')
  const currencyActive = isFieldActive(fields, 'currency')

  const load = () => {
    apiClient.get<CashBankAccount[]>('/api/finance/accounts').then((res) => setAccounts(res.data))
  }

  useEffect(load, [])

  const bankAccounts = accounts.filter((a) => a.accountType === 'BANKA')

  const set = <K extends keyof typeof form>(key: K, value: (typeof form)[K]) => setForm((prev) => ({ ...prev, [key]: value }))

  const startEdit = (a: CashBankAccount) => {
    setForm({
      id: a.id,
      accountName: a.accountName,
      accountType: (a.accountType as 'KASA' | 'BANKA' | 'POS') ?? 'KASA',
      currency: a.currency ?? 'TRY',
      bankName: a.bankName ?? '',
      branchNo: a.branchNo ?? '',
      accountNo: a.accountNo ?? '',
      iban: a.iban ?? '',
      accountCode: a.accountCode ?? '',
      linkedBankAccountId: a.linkedBankAccountId ? String(a.linkedBankAccountId) : '',
      commissionRate: a.commissionRate != null ? String(a.commissionRate) : '',
      commissionVatRate: a.commissionVatRate != null ? String(a.commissionVatRate) : '20',
      valorDays: a.valorDays != null ? String(a.valorDays) : '',
      commissionExpenseAccountCode: a.commissionExpenseAccountCode ?? '',
      commissionVatAccountCode: a.commissionVatAccountCode ?? '',
    })
    window.scrollTo({ top: 0, behavior: 'smooth' })
  }

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    setSaving(true)
    try {
      const payload = {
        accountName: form.accountName,
        accountType: form.accountType,
        currency: form.currency,
        accountCode: form.accountCode || undefined,
        bankName: form.accountType === 'BANKA' ? form.bankName || undefined : undefined,
        branchNo: form.accountType === 'BANKA' ? form.branchNo || undefined : undefined,
        accountNo: form.accountType === 'BANKA' ? form.accountNo || undefined : undefined,
        iban: form.accountType === 'BANKA' ? form.iban || undefined : undefined,
        linkedBankAccountId: form.accountType === 'POS' && form.linkedBankAccountId ? Number(form.linkedBankAccountId) : undefined,
        commissionRate: form.accountType === 'POS' && form.commissionRate ? Number(form.commissionRate) : undefined,
        commissionVatRate: form.accountType === 'POS' && form.commissionVatRate ? Number(form.commissionVatRate) : undefined,
        valorDays: form.accountType === 'POS' && form.valorDays ? Number(form.valorDays) : undefined,
        commissionExpenseAccountCode: form.accountType === 'POS' ? form.commissionExpenseAccountCode || undefined : undefined,
        commissionVatAccountCode: form.accountType === 'POS' ? form.commissionVatAccountCode || undefined : undefined,
      }
      if (form.id) {
        await apiClient.put(`/api/finance/accounts/${form.id}`, payload)
      } else {
        await apiClient.post('/api/finance/accounts', payload)
      }
      setForm(emptyForm)
      load()
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Hesap kaydedilemedi')
    } finally {
      setSaving(false)
    }
  }

  const columns: ColumnDef<CashBankAccount>[] = [
    { key: 'accountName', header: 'Hesap Adi', accessor: (a) => a.accountName, filterType: 'text' },
    {
      key: 'accountType',
      header: 'Tip',
      accessor: (a) => ACCOUNT_TYPE_LABELS[a.accountType ?? ''] ?? a.accountType ?? '-',
      filterType: 'enum',
      enumOptions: ['KASA', 'BANKA', 'POS'],
      render: (a) => <span className={`status-badge ${a.accountType === 'POS' ? 'status-default' : a.accountType === 'BANKA' ? 'status-approved' : 'status-draft'}`}>{ACCOUNT_TYPE_LABELS[a.accountType ?? ''] ?? a.accountType}</span>,
    },
    { key: 'bankName', header: 'Banka', accessor: (a) => (a.accountType === 'POS' ? (bankAccounts.find((b) => b.id === a.linkedBankAccountId)?.accountName ?? '-') : (a.bankName ?? '-')), filterType: 'text' },
    { key: 'iban', header: 'IBAN', accessor: (a) => a.iban ?? '-', filterType: 'text' },
    { key: 'accountCode', header: 'TDHP Kodu', accessor: (a) => a.accountCode ?? '-', filterType: 'text' },
    { key: 'currency', header: 'Para Birimi', accessor: (a) => a.currency ?? '-', filterType: 'text' },
    { key: 'currentBalance', header: 'Bakiye', accessor: (a) => a.currentBalance ?? 0, render: (a) => money(a.currentBalance), filterType: 'numberRange' },
  ]

  return (
    <div>
      <PageHeader breadcrumb={['Finans Yonetimi', 'Kurulum', 'Kasa/Banka/POS Kart Tanimlama']} title="Kasa / Banka / POS Hesaplari" badge={{ icon: Wallet, text: `Toplam: ${accounts.length} Kart` }} />

      <div className="card" style={{ marginBottom: '1rem' }}>
        <h3 style={{ marginTop: 0 }}>{form.id ? 'Karti Duzenle' : 'Yeni Kart Ekle'}</h3>
        {error && <p className="form-error">{error}</p>}
        <form onSubmit={onSubmit}>
          <div className="card-field-grid">
            {accountTypeActive && (
              <label>
                Hesap Tipi
                <select value={form.accountType} onChange={(e) => set('accountType', e.target.value as 'KASA' | 'BANKA' | 'POS')}>
                  <option value="KASA">Kasa</option>
                  <option value="BANKA">Banka</option>
                  <option value="POS">POS</option>
                </select>
              </label>
            )}
            {accountNameActive && (
              <label>
                Hesap Adi
                <input value={form.accountName} onChange={(e) => set('accountName', e.target.value)} required />
              </label>
            )}
            {currencyActive && (
              <label>
                Para Birimi
                <select value={form.currency} onChange={(e) => set('currency', e.target.value)}>
                  {withPreservedValue(currencyItems, form.currency).map((it) => (
                    <option key={masterDataValue(it)} value={masterDataValue(it)}>
                      {masterDataValue(it)} - {it.name}
                    </option>
                  ))}
                </select>
              </label>
            )}
            <label>
              TDHP Hesap Kodu
              <input
                value={form.accountCode}
                onChange={(e) => set('accountCode', e.target.value)}
                placeholder={form.accountType === 'KASA' ? 'orn. 100.01.001' : form.accountType === 'BANKA' ? 'orn. 102.01.001' : 'orn. 108.01.001'}
              />
            </label>

            {/* bkz. GOREV bolum 1 - "Banka Secildiginde" yalnizca bu alanlar. */}
            {form.accountType === 'BANKA' && (
              <>
                <label>
                  Banka Adi
                  <input value={form.bankName} onChange={(e) => set('bankName', e.target.value)} required />
                </label>
                <label>
                  Sube No
                  <input value={form.branchNo} onChange={(e) => set('branchNo', e.target.value)} />
                </label>
                <label>
                  Hesap No
                  <input value={form.accountNo} onChange={(e) => set('accountNo', e.target.value)} />
                </label>
                <label>
                  IBAN
                  <input value={form.iban} onChange={(e) => set('iban', e.target.value)} required />
                </label>
              </>
            )}

            {/* bkz. GOREV bolum 1 - "POS Secildiginde" komisyon/valor/TDHP kod alanlari. */}
            {form.accountType === 'POS' && (
              <>
                <label>
                  Bagli Banka
                  <select value={form.linkedBankAccountId} onChange={(e) => set('linkedBankAccountId', e.target.value)} required>
                    <option value="">Seciniz</option>
                    {bankAccounts.map((b) => (
                      <option key={b.id} value={b.id}>
                        {b.accountName}
                      </option>
                    ))}
                  </select>
                </label>
                <label>
                  Komisyon Orani (%)
                  <input type="number" step="0.01" value={form.commissionRate} onChange={(e) => set('commissionRate', e.target.value)} required />
                </label>
                <label>
                  Komisyon KDV Orani (%)
                  <input type="number" step="0.01" value={form.commissionVatRate} onChange={(e) => set('commissionVatRate', e.target.value)} required />
                </label>
                <label>
                  Valor Gun Sayisi
                  <input type="number" value={form.valorDays} onChange={(e) => set('valorDays', e.target.value)} />
                </label>
                <label>
                  Komisyon Gider Kodu
                  <input value={form.commissionExpenseAccountCode} onChange={(e) => set('commissionExpenseAccountCode', e.target.value)} placeholder="orn. 653.01.001" required />
                </label>
                <label>
                  Komisyon KDV Kodu
                  <input
                    value={form.commissionVatAccountCode}
                    onChange={(e) => set('commissionVatAccountCode', e.target.value)}
                    placeholder={`orn. 191.${String(Math.round(Number(form.commissionVatRate) || 20)).padStart(2, '0')}.001`}
                    required
                  />
                </label>
              </>
            )}
          </div>
          <div className="card-actions">
            <button type="submit" className="btn btn-primary" disabled={saving}>
              {saving ? 'Kaydediliyor...' : form.id ? 'Guncelle' : 'Ekle'}
            </button>
            {form.id && (
              <button type="button" className="btn btn-secondary" onClick={() => setForm(emptyForm)}>
                Vazgec
              </button>
            )}
          </div>
        </form>
      </div>

      <DataTable
        rows={accounts}
        columns={columns}
        getRowId={(a) => a.id!}
        searchPlaceholder="Kart ara..."
        actionsWidth="90px"
        renderRowActions={(a) => (
          <button className="icon-btn" title="Duzenle" onClick={() => startEdit(a)}>
            Duzenle
          </button>
        )}
      />
    </div>
  )
}
