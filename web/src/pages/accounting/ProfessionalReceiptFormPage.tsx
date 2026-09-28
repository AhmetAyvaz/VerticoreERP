import { useStandardVatRate } from '../../hooks/useStandardVatRate'
import { FormPageHeader } from '../../components/FormPageHeader'
import { useEffect, useMemo, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { CashBankAccount, ProfessionalReceipt } from '../../api/types'
import { useNotification } from '../../layout/NotificationContext'
import { todayLocalDate } from '../../utils/date'
import { formatMoney } from '../../utils/reportExport'
import { DateField } from '../../components/DateField'
import { EDocumentViewerModal } from '../../components/EDocumentViewerModal'
import { LookupField } from '../../components/LookupField'
import { cashBankAccountLookupColumns, cashBankAccountDisplayLabel, cashBankAccountSearchText } from '../../components/lookupColumns'

/** bkz. "Tüm e-Dönüşüm Modülleri" 2.A - status (iş/muhasebe) + edocumentStatus (e-belge) → 7 statü. */
function lifecycleLabel(status: string, ed: string): { label: string; cls: string } {
  if (status === 'CANCELLED' || ed === 'CANCELLED') return { label: 'İPTAL EDİLDİ', cls: 'status-badge-gray' }
  if (ed === 'REJECTED') return { label: 'REDDEDİLDİ / HATA', cls: 'status-rejected' }
  if (ed === 'CONFIRMED') return { label: 'KESİNLEŞTİ', cls: 'status-approved' }
  if (ed === 'PENDING') return { label: 'CEVAP BEKLENİYOR', cls: 'status-badge-blue' }
  if (status === 'POSTED') return { label: 'ONAYLANDI', cls: 'status-approved' }
  return { label: 'TASLAK', cls: 'status-badge-amber' }
}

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
  const [edocumentStatus, setEdocumentStatus] = useState('NONE')
  const [edocumentError, setEdocumentError] = useState<string | null>(null)
  const [ettn, setEttn] = useState<string | null>(null)
  const [receiptNumber, setReceiptNumber] = useState<string | undefined>()
  const [saving, setSaving] = useState<'' | 'draft' | 'approve' | 'gib'>('')
  const [eBelgeOpen, setEBelgeOpen] = useState(false)

  const [accounts, setAccounts] = useState<CashBankAccount[]>([])

  const [receiptType, setReceiptType] = useState<'SMM' | 'MUSTAHSIL'>('SMM')
  const [receiptDate, setReceiptDate] = useState(todayLocalDate())
  const [partyName, setPartyName] = useState('')
  const [partyTckn, setPartyTckn] = useState('')
  const [description, setDescription] = useState('')
  const [grossAmount, setGrossAmount] = useState('')
  const [withholdingRate, setWithholdingRate] = useState('')
  const defaultVat = useStandardVatRate()
  const [vatRate, setVatRate] = useState(defaultVat)
  useEffect(() => { if (!id) setVatRate(defaultVat) }, [defaultVat, id])
  const [cashBankAccountId, setCashBankAccountId] = useState<number | ''>('')

  const readOnly = status !== 'DRAFT'
  const smm = receiptType === 'SMM'
  // Varsayılan stopaj oranı: Vergi Kodları > Gelir Vergisi Stopaj Kodları'nda bu makbuz türü için işaretli kodun oranı
  const [defaultWithholding, setDefaultWithholding] = useState<number | undefined>(undefined)
  useEffect(() => {
    apiClient.get<Array<{ receiptType?: string; ratePercent: number }>>('/api/accounting/tax-reference/income-tax-codes')
      .then((r) => setDefaultWithholding(r.data.find((c) => c.receiptType === (smm ? 'SMM' : 'MUSTAHSIL'))?.ratePercent))
      .catch(() => setDefaultWithholding(undefined))
  }, [smm])

  useEffect(() => {
    apiClient.get<CashBankAccount[]>('/api/finance/accounts').then((r) => setAccounts(r.data))
  }, [])

  useEffect(() => {
    if (!id) return
    apiClient.get<ProfessionalReceipt>(`/api/accounting/professional-receipts/${id}`).then((r) => {
      const v = r.data
      setStatus(v.status ?? 'DRAFT')
      setEdocumentStatus(v.edocumentStatus ?? 'NONE')
      setEdocumentError(v.edocumentError ?? null)
      setEttn(v.ettn ?? null)
      setReceiptNumber(v.receiptNumber)
      setReceiptType(v.receiptType)
      setReceiptDate(v.receiptDate)
      setPartyName(v.partyName)
      setPartyTckn(v.partyTckn ?? '')
      setDescription(v.description ?? '')
      setGrossAmount(String(v.grossAmount ?? ''))
      setWithholdingRate(v.withholdingRate ? String(v.withholdingRate) : '')
      setVatRate(v.vatRate ? String(v.vatRate) : defaultVat)
      setCashBankAccountId(v.cashBankAccountId ?? '')
      setLoaded(true)
    })
  }, [id])

  const withholdingPreview = useMemo(() => {
    const gross = Number(grossAmount) || 0
    const rate = withholdingRate ? Number(withholdingRate) : defaultWithholding ?? 0
    return Math.round(gross * rate) / 100
  }, [grossAmount, withholdingRate, defaultWithholding])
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

  const reloadReceipt = () => {
    if (!id) return
    apiClient.get<ProfessionalReceipt>(`/api/accounting/professional-receipts/${id}`).then((r) => {
      setStatus(r.data.status ?? 'DRAFT')
      setEdocumentStatus(r.data.edocumentStatus ?? 'NONE')
      setEdocumentError(r.data.edocumentError ?? null)
      setEttn(r.data.ettn ?? null)
    })
  }

  const gibAction = async (action: 'send-to-gib' | 'sorgula', okMsg: string) => {
    if (!id) return
    setSaving('gib')
    try {
      await apiClient.post(`/api/accounting/professional-receipts/${id}/${action}`)
      showNotification({ type: 'success', title: 'Tamam', message: okMsg })
      reloadReceipt()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'İşlem Başarısız', message: e.response?.data?.message ?? 'Hata' })
    } finally {
      setSaving('')
    }
  }

  if (!loaded) return <p className="form-hint">Yükleniyor...</p>

  const title = id ? `Makbuz ${readOnly ? 'Görüntüle' : 'Düzenle'}${receiptNumber ? ` · ${receiptNumber}` : ''}` : 'Yeni Makbuz'

  return (
    <div>
      <FormPageHeader backRoute="/accounting/operations/professional-receipts" backLabel="Makbuz Listesine Dön" title={title} hideActions />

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
                placeholder={defaultWithholding != null ? `${defaultWithholding} (varsayılan kod)` : 'Stopaj kodu tanımlı değil'}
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
              <LookupField
                options={accounts}
                getId={(a) => a.id!}
                columns={cashBankAccountLookupColumns}
                getDisplayLabel={cashBankAccountDisplayLabel}
                searchText={cashBankAccountSearchText}
                value={cashBankAccountId}
                onChange={(id) => setCashBankAccountId(id)}
                placeholder="Hesap ara..."
              />
            </label>
          </div>

          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.5rem', marginTop: '1rem', flexWrap: 'wrap' }}>
            <span className="status-badge status-default">Stopaj: {formatMoney(withholdingPreview)}</span>
            {smm && <span className="status-badge status-default">KDV: {formatMoney(vatPreview)}</span>}
            <span className="status-badge status-default">Net Ödenecek: {formatMoney(netPreview)}</span>
          </div>

          {!readOnly && (
            <div className="card-actions">
              <button type="button" className="btn btn-primary" onClick={saveDraft} disabled={!canSave || saving !== ''}>
                {saving === 'draft' ? 'Kaydediliyor...' : id ? 'Taslağı Kaydet' : 'Taslak Olarak Kaydet'}
              </button>
              {/* bkz. PROGRESS madde 153 - yaşam döngüsü: makbuz oluşturulunca TASLAK'ta kalır; onay
                  yalnızca kayıtlı bir taslak üzerinde (liste ya da bu form) ayrı bir adımdır. */}
              {id && (
                <button type="button" className="btn btn-secondary" onClick={saveAndApprove} disabled={!canSave || saving !== ''}>
                  {saving === 'approve' ? 'İşleniyor...' : 'Onayla ve Muhasebeleştir'}
                </button>
              )}
              {!canSave && <span className="form-hint">Taraf, brüt tutar ve ödeme hesabı zorunludur.</span>}
            </div>
          )}
        </fieldset>

        {/* bkz. "Tüm e-Dönüşüm Modülleri" - e-belge aksiyonları fieldset DIŞINDA (readOnly disable etmesin). */}
        {readOnly && (
          <div className="card-actions" style={{ flexWrap: 'wrap', gap: '0.5rem', alignItems: 'center' }}>
            {(() => {
              const lc = lifecycleLabel(status, edocumentStatus)
              return <span className={`status-badge ${lc.cls}`}>{lc.label}</span>
            })()}
            {ettn && <span className="form-hint" style={{ fontFamily: 'monospace' }}>ETTN: {ettn}</span>}
            {edocumentError && <span className="form-error" style={{ width: '100%' }}>{edocumentError}</span>}
            {status === 'POSTED' && (edocumentStatus === 'NONE' || edocumentStatus === 'REJECTED') && (
              <button type="button" className="btn btn-primary" disabled={saving !== ''}
                onClick={() => gibAction('send-to-gib', "Makbuz GİB'e gönderildi, yanıt bekleniyor.")}>
                {saving === 'gib' ? 'Gönderiliyor...' : edocumentStatus === 'REJECTED' ? "Tekrar GİB'e Gönder" : "GİB'e Gönder"}
              </button>
            )}
            {edocumentStatus === 'PENDING' && (
              <button type="button" className="btn btn-secondary" disabled={saving !== ''}
                onClick={() => gibAction('sorgula', 'Makbuz durumu güncellendi.')}>
                {saving === 'gib' ? 'Sorgulanıyor...' : 'Durum Sorgula'}
              </button>
            )}
            {(edocumentStatus === 'CONFIRMED' || edocumentStatus === 'REJECTED') && (
              <button type="button" className="btn btn-secondary" onClick={() => setEBelgeOpen(true)}>
                e-Belge Gör
              </button>
            )}
          </div>
        )}
      </div>

      {eBelgeOpen && id != null && (
        <EDocumentViewerModal
          documentType={receiptType === 'SMM' ? 'E_SMM' : 'E_MUSTAHSIL'}
          documentId={id}
          title={`${receiptType === 'SMM' ? 'e-SMM' : 'e-Müstahsil'} ${receiptNumber ?? ''}`}
          onClose={() => setEBelgeOpen(false)}
          fallback={
            <div style={{ padding: 'var(--space-4)', color: 'var(--color-text-muted)' }}>
              Entegratörden resmi çıktı henüz alınmadı. "UBL XML" sekmesinden giden belgeyi görebilirsiniz.
            </div>
          }
        />
      )}
    </div>
  )
}
