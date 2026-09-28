import { useStandardVatRate } from '../../hooks/useStandardVatRate'
import { useEffect, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { CreditCard } from 'lucide-react'
import { apiClient } from '../../api/client'
import type { CashBankAccount } from '../../api/types'
import { FormPageHeader } from '../../components/FormPageHeader'
import { FormSectionCard } from '../../components/FormSectionCard'
import { LookupField } from '../../components/LookupField'
import { cashBankAccountLookupColumns, cashBankAccountDisplayLabel, cashBankAccountSearchText } from '../../components/lookupColumns'
import { useNotification } from '../../layout/NotificationContext'

/**
 * bkz. "UI/UX Standardizasyonu, Sayfa Yapılandırması ve Refactoring Yönergesi" madde F -
 * Yemek Çeki Firması EKLE/DÜZENLE tam sayfa formu (sistemin genel Müşteri Ekleme ekranı
 * mimarisiyle: `FormPageHeader` "Listeye Dön" + `FormSectionCard`).
 */
const FORM_ID = 'meal-ticket-provider-form'

export function MealTicketProviderFormPage() {
  const { id } = useParams<{ id: string }>()
  const defaultVat = useStandardVatRate()
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const [accounts, setAccounts] = useState<CashBankAccount[]>([])
  const [saving, setSaving] = useState(false)
  const [loaded, setLoaded] = useState(!id)
  const [form, setForm] = useState({
    name: '',
    code: '',
    commissionRate: '',
    commissionVatRate: '20',
    receivableAccount: '108.02',
    settlementBankAccountId: '' as number | '',
    settlementDay: '',
  })

  useEffect(() => { if (!id) setForm((f) => ({ ...f, commissionVatRate: defaultVat })) }, [defaultVat, id])

  useEffect(() => {
    apiClient.get<CashBankAccount[]>('/api/finance/accounts').then((r) => setAccounts(r.data)).catch(() => {})
  }, [])

  useEffect(() => {
    if (!id) return
    apiClient
      .get<{
        name: string; code?: string; commissionRate?: number; commissionVatRate?: number
        receivableAccount?: string; settlementBankAccountId?: number; settlementDay?: number
      }>(`/api/finance/meal-tickets/providers/${id}`)
      .then((r) => {
        const p = r.data
        setForm({
          name: p.name ?? '',
          code: p.code ?? '',
          commissionRate: p.commissionRate != null ? String(p.commissionRate) : '',
          commissionVatRate: p.commissionVatRate != null ? String(p.commissionVatRate) : '20',
          receivableAccount: p.receivableAccount ?? '108.02',
          settlementBankAccountId: p.settlementBankAccountId ?? '',
          settlementDay: p.settlementDay != null ? String(p.settlementDay) : '',
        })
        setLoaded(true)
      })
      .catch(() => {
        showNotification({ type: 'error', title: 'Bulunamadı', message: 'Yemek çeki firması yüklenemedi.' })
        navigate('/finance/meal-tickets')
      })
  }, [id, navigate, showNotification])

  const onSubmit = async (e: React.FormEvent) => {
    e.preventDefault()
    if (!form.name.trim()) {
      showNotification({ type: 'error', title: 'Eksik Bilgi', message: 'Firma adı zorunludur.' })
      return
    }
    setSaving(true)
    const payload = {
      name: form.name.trim(),
      code: form.code.trim() || undefined,
      commissionRate: Number(form.commissionRate) || 0,
      commissionVatRate: Number(form.commissionVatRate) || 20,
      receivableAccount: form.receivableAccount.trim() || '108.02',
      settlementBankAccountId: form.settlementBankAccountId === '' ? undefined : Number(form.settlementBankAccountId),
      settlementDay: form.settlementDay ? Number(form.settlementDay) : undefined,
    }
    try {
      if (id) await apiClient.put(`/api/finance/meal-tickets/providers/${id}`, payload)
      else await apiClient.post('/api/finance/meal-tickets/providers', payload)
      showNotification({ type: 'success', title: 'Kaydedildi', message: `${payload.name} kaydedildi.` })
      navigate('/finance/meal-tickets')
    } catch (err) {
      const ex = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: ex.response?.data?.message ?? 'Firma kaydedilemedi' })
    } finally {
      setSaving(false)
    }
  }

  if (!loaded) return <p className="form-hint">Yükleniyor…</p>

  return (
    <div className="form-page form-page-flow">
      <form id={FORM_ID} onSubmit={onSubmit}>
        <FormPageHeader
          backRoute="/finance/meal-tickets"
          title={id ? 'Yemek Çeki Firması Düzenle' : 'Yeni Yemek Çeki Firması'}
          formId={FORM_ID}
          saving={saving}
        />
        <div className="form-page-body">
          <FormSectionCard flat icon={CreditCard} title="Firma Bilgileri">
            <div className="form-grid-flow">
              <label className="form-col-span-2">
                Firma Adı<span style={{ color: 'var(--color-danger)' }}> *</span>
                <input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })}
                  placeholder="Sodexo / Edenred / Multinet / Ticket" required />
              </label>
              <label>
                Kod
                <input value={form.code} onChange={(e) => setForm({ ...form, code: e.target.value })} />
              </label>
              <label>
                Alacak Hesabı
                <input value={form.receivableAccount} onChange={(e) => setForm({ ...form, receivableAccount: e.target.value })}
                  placeholder="108.02" />
              </label>
              <label>
                Komisyon Oranı (%)
                <input type="number" step="0.001" value={form.commissionRate}
                  onChange={(e) => setForm({ ...form, commissionRate: e.target.value })} />
              </label>
              <label>
                Komisyon KDV (%)
                <input type="number" step="0.01" value={form.commissionVatRate}
                  onChange={(e) => setForm({ ...form, commissionVatRate: e.target.value })} />
              </label>
              <label>
                Mutabakat (Hakediş) Bankası
                <LookupField
                  options={accounts}
                  getId={(a) => a.id!}
                  columns={cashBankAccountLookupColumns}
                  getDisplayLabel={cashBankAccountDisplayLabel}
                  searchText={cashBankAccountSearchText}
                  value={form.settlementBankAccountId}
                  onChange={(id) => setForm({ ...form, settlementBankAccountId: id })}
                  placeholder="Banka hesabı ara..."
                />
              </label>
              <label>
                Hakediş Günü (Ayın)
                <input type="number" min={1} max={31} value={form.settlementDay}
                  onChange={(e) => setForm({ ...form, settlementDay: e.target.value })} />
              </label>
            </div>
          </FormSectionCard>
        </div>
      </form>
    </div>
  )
}
