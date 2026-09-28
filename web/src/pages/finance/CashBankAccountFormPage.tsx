import { useStandardVatRate } from '../../hooks/useStandardVatRate'
import { Link2 } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import { useNotification } from '../../layout/NotificationContext'
import type { CashBankAccount } from '../../api/types'
import { FormPageHeader } from '../../components/FormPageHeader'
import { FormSectionCard } from '../../components/FormSectionCard'
import { LookupField } from '../../components/LookupField'
import { cashBankAccountLookupColumns, cashBankAccountDisplayLabel, cashBankAccountSearchText } from '../../components/lookupColumns'
import { isFieldActive, useFieldDefinitions } from '../../hooks/useFieldDefinitions'
import { masterDataValue, useMasterData, withPreservedValue } from '../../hooks/useMasterData'

const SCREEN_KEY = 'finance.accounts.form'
const BACK_ROUTE = '/finance/accounts'

const emptyForm = {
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
  defaultUsages: [] as string[],
}

/**
 * bkz. "SERP Fatura, e-İrsaliye, Stok, Finans, Yevmiye Fişi ve Bilanço Modülleri..." master
 * prompt bölüm 2 - Kasa/Banka/POS kart ekleme/düzenleme artık `CashBankAccountListPage.tsx`
 * gömülü DEĞİL, ayrı bir tam sayfa form (Stok Ekleme ekranı mimarisi - `FormPageHeader`, sol
 * üstte "← Kasa/Banka Listesine Dön"). Düzenleme, `?id=` query param'ıyla AYNI forma gelinir.
 */
export function CashBankAccountFormPage() {
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const editId = searchParams.get('id')
  const defaultVat = useStandardVatRate()
  useEffect(() => { if (!editId) setForm((f) => ({ ...f, commissionVatRate: defaultVat })) }, [defaultVat, editId])
  const { fields } = useFieldDefinitions(SCREEN_KEY)
  const { items: currencyItems } = useMasterData('CURRENCY')
  const [accounts, setAccounts] = useState<CashBankAccount[]>([])
  const [form, setForm] = useState(emptyForm)
  const { showNotification } = useNotification()
  const [saving, setSaving] = useState(false)

  const accountNameActive = isFieldActive(fields, 'account_name')
  const accountTypeActive = isFieldActive(fields, 'account_type')
  const currencyActive = isFieldActive(fields, 'currency')

  useEffect(() => {
    apiClient.get<CashBankAccount[]>('/api/finance/accounts').then((res) => setAccounts(res.data))
  }, [])

  useEffect(() => {
    if (!editId) {
      setForm(emptyForm)
      return
    }
    apiClient.get<CashBankAccount>(`/api/finance/accounts/${editId}`).then((res) => {
      const a = res.data
      setForm({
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
        defaultUsages: a.defaultUsages ?? [],
        valorDays: a.valorDays != null ? String(a.valorDays) : '',
        commissionExpenseAccountCode: a.commissionExpenseAccountCode ?? '',
        commissionVatAccountCode: a.commissionVatAccountCode ?? '',
      })
    })
  }, [editId])

  const bankAccounts = accounts.filter((a) => a.accountType === 'BANKA' && String(a.id) !== editId)

  const set = <K extends keyof typeof form>(key: K, value: (typeof form)[K]) => setForm((prev) => ({ ...prev, [key]: value }))

  const onSubmit = async (e: React.FormEvent) => {
    e.preventDefault()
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
        defaultUsages: form.defaultUsages,
      }
      if (editId) {
        await apiClient.put(`/api/finance/accounts/${editId}`, payload)
      } else {
        await apiClient.post('/api/finance/accounts', payload)
      }
      showNotification({ type: 'success', title: 'Hesap Kaydedildi', message: `${form.accountName} başarıyla kaydedildi.` })
      navigate(BACK_ROUTE)
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Hesap Kaydedilemedi', message: err.response?.data?.message ?? 'Hesap kaydedilemedi' })
      setSaving(false)
    }
  }

  return (
    <div className="form-page form-page-flow">
      <FormPageHeader
        backRoute={BACK_ROUTE}
        backLabel="Kasa/Banka Listesine Dön"
        title={editId ? 'Kasa/Banka/POS Kartını Düzenle' : 'Yeni Kasa/Banka/POS Kartı Ekle'}
        formId="cash-bank-account-form"
        saving={saving}
      />
      <div className="form-page-body">
        <form id="cash-bank-account-form" onSubmit={onSubmit}>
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
                Hesap Adı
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
            {form.accountType === 'BANKA' && (
              <>
                <label>
                  Banka Adı
                  <input value={form.bankName} onChange={(e) => set('bankName', e.target.value)} required />
                </label>
                <label>
                  Şube No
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

            {form.accountType === 'POS' && (
              <>
                <label>
                  Bağlı Banka
                  <LookupField
                    options={bankAccounts}
                    getId={(b) => b.id!}
                    columns={cashBankAccountLookupColumns}
                    getDisplayLabel={cashBankAccountDisplayLabel}
                    searchText={cashBankAccountSearchText}
                    value={form.linkedBankAccountId ? Number(form.linkedBankAccountId) : ''}
                    onChange={(id) => set('linkedBankAccountId', String(id))}
                    required
                    placeholder="Banka hesabı ara..."
                  />
                </label>
                <label>
                  Komisyon Oranı (%)
                  <input type="number" step="0.01" value={form.commissionRate} onChange={(e) => set('commissionRate', e.target.value)} required />
                </label>
                <label>
                  Komisyon KDV Oranı (%)
                  <input type="number" step="0.01" value={form.commissionVatRate} onChange={(e) => set('commissionVatRate', e.target.value)} required />
                </label>
                <label>
                  Valör Gün Sayısı
                  <input type="number" value={form.valorDays} onChange={(e) => set('valorDays', e.target.value)} />
                </label>
              </>
            )}
          </div>

          <FormSectionCard flat icon={Link2} title="Varsayılan Kullanım">
            <p className="form-hint">
              Bu kart aşağıdaki işlemlerde otomatik kullanılsın. Her kullanım şirkette tek kartta durur; başka karta verirseniz eski karttan kalkar.
            </p>
            {[
              ['SALES_STANDARD', 'Peşin satış tahsilatı'],
              ['POS', 'POS gün sonu tahsilatı'],
              ['VAN_SALES', 'Sıcak satış tahsilatı'],
              ['PURCHASE_PAYMENT', 'Peşin alış ödemesi'],
            ].map(([key, label]) => (
              <label key={key} className="field-checkbox">
                <input
                  type="checkbox"
                  checked={form.defaultUsages.includes(key)}
                  onChange={(e) => set('defaultUsages', e.target.checked ? [...form.defaultUsages, key] : form.defaultUsages.filter((u) => u !== key))}
                />
                {label}
              </label>
            ))}
          </FormSectionCard>

          <FormSectionCard
            flat
            icon={Link2}
            title="Muhasebe Hesap Bağlantısı"
            helpKey="cashbank.accounts"
          >
            <div className="card-field-grid">
              <label>
                TDHP Hesap Kodu
                <input
                  value={form.accountCode}
                  onChange={(e) => set('accountCode', e.target.value)}
                  placeholder={form.accountType === 'KASA' ? 'örn. 100.01.001' : form.accountType === 'BANKA' ? 'örn. 102.01.001' : 'örn. 108.01.001'}
                />
              </label>
              {form.accountType === 'POS' && (
                <>
                  <label>
                    Komisyon Gider Kodu
                    <input value={form.commissionExpenseAccountCode} onChange={(e) => set('commissionExpenseAccountCode', e.target.value)} placeholder="örn. 653.01.001" required />
                  </label>
                  <label>
                    Komisyon KDV Kodu
                    <input
                      value={form.commissionVatAccountCode}
                      onChange={(e) => set('commissionVatAccountCode', e.target.value)}
                      placeholder={`örn. 191.${String(Math.round(Number(form.commissionVatRate) || 20)).padStart(2, '0')}.001`}
                      required
                    />
                  </label>
                </>
              )}
            </div>
          </FormSectionCard>
        </form>
      </div>
    </div>
  )
}
