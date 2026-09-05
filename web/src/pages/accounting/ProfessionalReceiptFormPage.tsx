import { useEffect, useMemo, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { CashBankAccount, ProfessionalReceipt } from '../../api/types'
import { useNotification } from '../../layout/NotificationContext'
import { todayLocalDate } from '../../utils/date'
import { formatMoney } from '../../utils/reportExport'
import { DateField } from '../../components/DateField'

/**
 * bkz. PROGRESS madde 140 - e-SMM / e-Müstahsil Makbuzu girişi artık MODAL/INLINE FORM DEĞİL,
 * Yevmiye Fişi (JournalEntryForm.tsx) + Stok Fişi (StockVoucherFormPage.tsx) ile BİREBİR AYNI
 * mimaride tam-sayfa form: sade "← Listeye Dön" + başlık üst satırı, TEK düz `.card` içinde
 * `.card-field-grid` alanlar + alt `.card-actions` kaydet satırı. İkon/emoji YOKTUR.
 *
 * <p>Aksiyonlar: [Taslak Olarak Kaydet] (DRAFT bırakır, muhasebe/kasa-banka etkisi YOK) ve
 * [Onayla ve Muhasebeleştir] (kaydeder + hemen `/approve` çağırır → parametrik yevmiye +
 * kasa/banka bakiyesi tek atomik işlemde). ONAYLANDI/İPTAL makbuz salt-okunur açılır.
 */
export function ProfessionalReceiptFormPage() {
  const { id: idParam } = useParams()
  const id = idParam ? Number(idParam) : undefined
  const navigate = useNavigate()
  const { showNotification } = useNotification()

  const [loaded, setLoaded] = useState(!id)
  const [status, setStatus] = useState('DRAFT')
  const [receiptNumber, setReceiptNumber] = useState<string | undefined>()
  const [saving, setSaving] = useState<'' | 'draft' | 'approve'>('')

  const [accounts, setAccounts] = useState<CashBankAccount[]>([])

  const [receiptType, setReceiptType] = useState<'SMM' | 'MUSTAHSIL'>('SMM')
  const [receiptDate, setReceiptDate] = useState(todayLocalDate())
  const [partyName, setPartyName] = useState('')
  const [partyTckn, setPartyTckn] = useState('')
  const [description, setDescription] = useState('')
  const [grossAmount, setGrossAmount] = useState('')
  const [withholdingRate, setWithholdingRate] = useState('')
  const [vatRate, setVatRate] = useState('20')
  const [cashBankAccountId, setCashBankAccountId] = useState<number | ''>('')

  const readOnly = status !== 'DRAFT'
  const smm = receiptType === 'SMM'

  useEffect(() => {
    apiClient.get<CashBankAccount[]>('/api/finance/accounts').then((r) => setAccounts(r.data))
  }, [])

  useEffect(() => {
    if (!id) return
    apiClient.get<ProfessionalReceipt>(`/api/accounting/professional-receipts/${id}`).then((r) => {
      const v = r.data
      setStatus(v.status ?? 'DRAFT')
      setReceiptNumber(v.receiptNumber)
      setReceiptType(v.receiptType)
      setReceiptDate(v.receiptDate)
      setPartyName(v.partyName)
      setPartyTckn(v.partyTckn ?? '')
      setDescription(v.description ?? '')
      setGrossAmount(String(v.grossAmount ?? ''))
      setWithholdingRate(v.withholdingRate ? String(v.withholdingRate) : '')
      setVatRate(v.vatRate ? String(v.vatRate) : '20')
      setCashBankAccountId(v.cashBankAccountId ?? '')
      setLoaded(true)
    })
  }, [id])

  const withholdingPreview = useMemo(() => {
    const gross = Number(grossAmount) || 0
    const rate = withholdingRate ? Number(withholdingRate) : smm ? 20 : 2
    return Math.round(gross * rate) / 100
  }, [grossAmount, withholdingRate, smm])
  const vatPreview = useMemo(() => (smm ? Math.round(((Number(grossAmount) || 0) * (Number(vatRate) || 0))) / 100 : 0), [smm, grossAmount, vatRate])
  const netPreview = (Number(grossAmount) || 0) + vatPreview - withholdingPreview

  const canSave = !readOnly && partyName.trim() !== '' && Number(grossAmount) > 0 && cashBankAccountId !== ''

  const buildPayload = (): ProfessionalReceipt => ({
    receiptType,
    receiptDate,
    partyName: partyName.trim(),
    partyTckn: partyTckn.trim() || undefined,
    description: description.trim() || undefined,
    grossAmount: Number(grossAmount),
    withholdingRate: withholdingRate ? Number(withholdingRate) : undefined,
    vatRate: smm ? Number(vatRate) : 0,
    cashBankAccountId: Number(cashBankAccountId),
  })

  const persist = async () => {
    const body = buildPayload()
    if (id) {
      await apiClient.put(`/api/accounting/professional-receipts/${id}`, body)
      return id
    }
    const res = await apiClient.post<ProfessionalReceipt>('/api/accounting/professional-receipts', body)
    return res.data.id!
  }

  const saveDraft = async () => {
    if (!canSave) return
    setSaving('draft')
    try {
      await persist()
      showNotification({ type: 'success', title: 'Kaydedildi', message: 'Makbuz TASLAK olarak kaydedildi.' })
      navigate('/accounting/operations/professional-receipts')
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Makbuz kaydedilemedi' })
    } finally {
      setSaving('')
    }
  }

  const saveAndApprove = async () => {
    if (!canSave) return
    setSaving('approve')
    try {
      const receiptId = await persist()
      await apiClient.post(`/api/accounting/professional-receipts/${receiptId}/approve`)
      showNotification({ type: 'success', title: 'Onaylandı', message: 'Makbuz onaylandı: yevmiye + stopaj işlendi.' })
      navigate('/accounting/operations/professional-receipts')
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({
        type: 'error',
        title: 'Onaylanamadı',
        message: e.response?.data?.message ?? 'Makbuz kaydedildi ancak onay başarısız oldu. Listeden düzeltip tekrar deneyin.',
      })
      navigate('/accounting/operations/professional-receipts')
    } finally {
      setSaving('')
    }
  }

  if (!loaded) return <p className="form-hint">Yükleniyor...</p>

  const title = id ? `Makbuz ${readOnly ? 'Görüntüle' : 'Düzenle'}${receiptNumber ? ` · ${receiptNumber}` : ''}` : 'Yeni Makbuz'

  return (
    <div>
      <div style={{ display: 'flex', alignItems: 'center', gap: 'var(--space-3)', marginBottom: '0.35rem' }}>
        <button type="button" className="form-page-back" onClick={() => navigate('/accounting/operations/professional-receipts')}>
          ← Makbuz Listesine Dön
        </button>
        <h2 style={{ margin: 0 }}>{title}</h2>
      </div>

      <div className="card">
        <fieldset disabled={readOnly} style={{ border: 0, padding: 0, margin: 0 }}>
          <div className="card-field-grid">
            <label>
              Makbuz Türü
              <select value={receiptType} onChange={(e) => setReceiptType(e.target.value as 'SMM' | 'MUSTAHSIL')} disabled={!!id}>
                <option value="SMM">e-Serbest Meslek Makbuzu</option>
                <option value="MUSTAHSIL">e-Müstahsil Makbuzu</option>
              </select>
            </label>
            <label>
              Tarih
              <DateField value={receiptDate} onChange={(e) => setReceiptDate(e.target.value)} />
            </label>
            <label style={{ minWidth: '14rem' }}>
              Taraf (Ad Soyad / Ünvan)
              <input value={partyName} onChange={(e) => setPartyName(e.target.value)} placeholder="Zorunlu" />
            </label>
            <label>
              TCKN / VKN
              <input value={partyTckn} onChange={(e) => setPartyTckn(e.target.value)} maxLength={11} />
            </label>
            <label style={{ minWidth: '14rem' }}>
              Açıklama
              <input value={description} onChange={(e) => setDescription(e.target.value)} placeholder="Opsiyonel" />
            </label>
            <label>
              Brüt Tutar
              <input type="number" step="0.01" value={grossAmount} onChange={(e) => setGrossAmount(e.target.value)} placeholder="Zorunlu" />
            </label>
            <label>
              Stopaj Oranı (%)
              <input
                type="number"
                step="0.001"
                placeholder={smm ? '20 (varsayılan)' : '2 (varsayılan)'}
                value={withholdingRate}
                onChange={(e) => setWithholdingRate(e.target.value)}
              />
            </label>
            {smm && (
              <label>
                KDV Oranı (%)
                <input type="number" step="0.01" value={vatRate} onChange={(e) => setVatRate(e.target.value)} />
              </label>
            )}
            <label style={{ minWidth: '14rem' }}>
              Ödeme / Muhasebe Hesabı (Kasa/Banka)
              <select value={cashBankAccountId} onChange={(e) => setCashBankAccountId(e.target.value ? Number(e.target.value) : '')}>
                <option value="">Seçiniz...</option>
                {accounts.map((a) => (
                  <option key={a.id} value={a.id}>
                    {a.accountName}
                  </option>
                ))}
              </select>
            </label>
          </div>

          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.5rem', marginTop: '1rem', flexWrap: 'wrap' }}>
            <span className="status-badge status-default">Stopaj: {formatMoney(withholdingPreview)}</span>
            {smm && <span className="status-badge status-default">KDV: {formatMoney(vatPreview)}</span>}
            <span className="status-badge status-default">Net Ödenecek: {formatMoney(netPreview)}</span>
          </div>

          <div className="card-actions">
            {readOnly ? (
              <span className="form-hint">
                Bu makbuz {status === 'POSTED' ? 'ONAYLANDI' : 'İPTAL'} durumundadır; salt-okunur görüntüleniyor.
              </span>
            ) : (
              <>
                <button type="button" className="btn btn-secondary" onClick={saveDraft} disabled={!canSave || saving !== ''}>
                  {saving === 'draft' ? 'Kaydediliyor...' : 'Taslak Olarak Kaydet'}
                </button>
                <button type="button" className="btn btn-primary" onClick={saveAndApprove} disabled={!canSave || saving !== ''}>
                  {saving === 'approve' ? 'İşleniyor...' : 'Onayla ve Muhasebeleştir'}
                </button>
                {!canSave && <span className="form-hint">Taraf, brüt tutar ve ödeme hesabı zorunludur.</span>}
              </>
            )}
          </div>
        </fieldset>
      </div>
    </div>
  )
}
