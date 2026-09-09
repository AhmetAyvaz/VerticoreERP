import { Trash2 } from 'lucide-react'
import { useEffect, useMemo, useState, type FormEvent } from 'react'
import { useLocation, useNavigate, useParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Customer, Offer, Product, SalesRepresentative, Supplier } from '../../api/types'
import { FormPageHeader } from '../../components/FormPageHeader'
import { LineNotePopover } from '../../components/LineNotePopover'
import { PartySummaryCard } from '../../components/PartySummaryCard'
import { DocumentTotalsCard } from '../../components/DocumentTotalsCard'
import { FormSection, FormSplit, FormSubSection, FormFullRow } from '../../components/DocumentFormLayout'
import { SearchableSelect } from '../../components/SearchableSelect'
import { useNotification } from '../../layout/NotificationContext'
import { todayLocalDate } from '../../utils/date'
import { type ModuleKind, OFFER_STATUS_LABELS, money, statusBadgeClass } from '../orders/orderShared'
import { DateField } from '../../components/DateField'

interface Line {
  id?: number
  productId: string
  quantity: string
  unit: string
  unitPrice: string
  vatRate: string
  discountRate: string
  discount2: string
  discount3: string
  discountAmount: string
  lotNo: string
  serialNo: string
  lineNote: string
}

const emptyLine = (): Line => ({ productId: '', quantity: '1', unit: '', unitPrice: '', vatRate: '20', discountRate: '0', discount2: '0', discount3: '0', discountAmount: '0', lotNo: '', serialNo: '', lineNote: '' })

function lineNet(l: Line): number {
  const gross = (Number(l.quantity) || 0) * (Number(l.unitPrice) || 0)
  // bkz. PROGRESS madde 155 FAZ 4 - %d1 → %d2 → %d3 → TL sabit indirim zinciri.
  const afterPct =
    gross *
    (1 - (Number(l.discountRate) || 0) / 100) *
    (1 - (Number(l.discount2) || 0) / 100) *
    (1 - (Number(l.discount3) || 0) / 100)
  return Math.max(0, afterPct - (Number(l.discountAmount) || 0))
}
function lineVat(l: Line): number {
  return (lineNet(l) * (Number(l.vatRate) || 0)) / 100
}

/** bkz. PROGRESS madde 116 bölüm 32 - Satış/Satın Alma Teklifi Formu (ortak bileşen). */
export function OfferFormPage({ kind }: { kind: ModuleKind }) {
  const { id: idParam } = useParams()
  const id = idParam ? Number(idParam) : undefined
  const location = useLocation()
  const editMode = location.pathname.endsWith('/edit')
  const navigate = useNavigate()
  const { showNotification } = useNotification()

  const base = kind === 'SALES' ? '/api/sales/offers' : '/api/purchases/offers'
  const uiBase = kind === 'SALES' ? '/sales/offers' : '/purchases/offers'
  const partyEndpoint = kind === 'SALES' ? '/api/sales/customers' : '/api/purchases/suppliers'
  const partyLabel = kind === 'SALES' ? 'Müşteri' : 'Tedarikçi'

  const [parties, setParties] = useState<(Customer | Supplier)[]>([])
  const [products, setProducts] = useState<Product[]>([])
  const [salesReps, setSalesReps] = useState<SalesRepresentative[]>([])
  const [salesRepId, setSalesRepId] = useState('')
  const [partyId, setPartyId] = useState('')
  const [offerDate, setOfferDate] = useState(todayLocalDate())
  const [validUntilDate, setValidUntilDate] = useState('')
  const [revisionNo, setRevisionNo] = useState('0')
  const [currency, setCurrency] = useState('TRY')
  const [paymentType, setPaymentType] = useState('')
  const [terms, setTerms] = useState('')
  const [notes, setNotes] = useState('')
  const [lines, setLines] = useState<Line[]>([emptyLine()])
  const [status, setStatus] = useState<string>('DRAFT')
  const [offerNumber, setOfferNumber] = useState('')
  const [loaded, setLoaded] = useState(!id)
  const [saving, setSaving] = useState(false)

  const readOnly = !!id && !editMode

  useEffect(() => {
    apiClient.get<(Customer | Supplier)[]>(partyEndpoint).then((res) => setParties(res.data))
    apiClient.get<Product[]>('/api/inventory/products').then((res) => setProducts(res.data))
    if (kind === 'SALES') {
      apiClient.get<SalesRepresentative[]>('/api/sales-representatives/active').then((res) => setSalesReps(res.data)).catch(() => {})
    }
  }, [partyEndpoint, kind])

  useEffect(() => {
    if (!id) return
    apiClient.get<Offer>(`${base}/${id}`).then((res) => {
      const o = res.data
      setOfferNumber(o.offerNumber ?? '')
      setPartyId(String(o.customerId ?? o.supplierId ?? ''))
      setOfferDate(o.offerDate ?? todayLocalDate())
      setValidUntilDate(o.validUntilDate ?? '')
      setRevisionNo(String(o.revisionNo ?? 0))
      setCurrency(o.currency ?? 'TRY')
      setPaymentType(o.paymentType ?? '')
      setSalesRepId(o.salesRepresentativeId ? String(o.salesRepresentativeId) : '')
      setTerms(o.terms ?? '')
      setNotes(o.notes ?? '')
      setStatus(o.status ?? 'DRAFT')
      setLines(
        (o.items ?? []).map((it) => ({
          id: it.id,
          productId: String(it.productId ?? ''),
          quantity: String(it.quantity ?? ''),
          unit: it.unit ?? '',
          unitPrice: String(it.unitPrice ?? ''),
          vatRate: String(it.vatRate ?? '20'),
          discountRate: String(it.discountRate ?? '0'),
          discount2: String(it.discount2 ?? '0'),
          discount3: String(it.discount3 ?? '0'),
          discountAmount: String(it.discountAmount ?? '0'),
          lotNo: it.lotNo ?? '',
          serialNo: it.serialNo ?? '',
          lineNote: it.lineNote ?? '',
        })),
      )
      setLoaded(true)
    }).catch(() => {
      showNotification({ type: 'error', title: 'Bulunamadı', message: 'Teklif kaydına ulaşılamadı.' })
      navigate(uiBase)
    })
  }, [id, base, navigate, showNotification, uiBase])

  const totals = useMemo(() => {
    // bkz. PROGRESS madde 155 FAZ 4D - dip toplam kartı için kademeli iskonto kırılımı.
    let gross = 0
    let d1 = 0
    let d2 = 0
    let d3 = 0
    let da = 0
    let net = 0
    let vat = 0
    for (const l of lines) {
      const q = Number(l.quantity) || 0
      const p = Number(l.unitPrice) || 0
      const g = q * p
      const a1 = g * ((Number(l.discountRate) || 0) / 100)
      const after1 = g - a1
      const a2 = after1 * ((Number(l.discount2) || 0) / 100)
      const after2 = after1 - a2
      const a3 = after2 * ((Number(l.discount3) || 0) / 100)
      gross += g
      d1 += a1
      d2 += a2
      d3 += a3
      da += Number(l.discountAmount) || 0
      net += lineNet(l)
      vat += lineVat(l)
    }
    return { gross, d1, d2, d3, da, net, vat, grand: net + vat }
  }, [lines])

  const selectedParty = parties.find((p) => p.id === Number(partyId)) as Customer | undefined

  const setLine = (i: number, patch: Partial<Line>) =>
    setLines((prev) => prev.map((l, idx) => (idx === i ? { ...l, ...patch } : l)))

  const onProductChange = (i: number, productId: number) => {
    const p = products.find((x) => x.id === productId)
    setLine(i, {
      productId: String(productId),
      unit: p?.unit ?? '',
      unitPrice: p ? String(kind === 'SALES' ? (p.salesPrice ?? '') : (p.purchasePrice ?? '')) : '',
      vatRate: p ? String(kind === 'SALES' ? (p.salesVatRate ?? 20) : (p.purchaseVatRate ?? 20)) : '20',
    })
  }

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (!partyId) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: `${partyLabel} zorunludur.` })
      return
    }
    const valid = lines.filter((l) => l.productId && Number(l.quantity) > 0)
    if (valid.length === 0) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'En az bir ürün satırı ekleyin (Miktar > 0).' })
      return
    }
    if (validUntilDate && validUntilDate < offerDate) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Son geçerlilik tarihi teklif tarihinden önce olamaz.' })
      return
    }
    const payload = {
      [kind === 'SALES' ? 'customerId' : 'supplierId']: Number(partyId),
      offerDate,
      validUntilDate: validUntilDate || undefined,
      revisionNo: Number(revisionNo) || 0,
      currency,
      paymentType: paymentType || undefined,
      salesRepresentativeId: kind === 'SALES' && salesRepId ? Number(salesRepId) : undefined,
      terms: terms || undefined,
      notes: notes || undefined,
      items: valid.map((l) => ({
        id: l.id,
        productId: Number(l.productId),
        quantity: Number(l.quantity),
        unit: l.unit || undefined,
        unitPrice: Number(l.unitPrice) || 0,
        vatRate: Number(l.vatRate) || 0,
        discountRate: Number(l.discountRate) || 0,
        discount2: Number(l.discount2) || 0,
        discount3: Number(l.discount3) || 0,
        discountAmount: Number(l.discountAmount) || 0,
        lotNo: l.lotNo || undefined,
        serialNo: l.serialNo || undefined,
        lineNote: l.lineNote || undefined,
      })),
    }
    setSaving(true)
    try {
      const res = id
        ? await apiClient.put<Offer>(`${base}/${id}`, payload)
        : await apiClient.post<Offer>(base, payload)
      showNotification({ type: 'success', title: 'Kaydedildi', message: `${res.data.offerNumber} kaydedildi.` })
      navigate(uiBase)
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: err.response?.data?.message ?? err.response?.data?.error ?? 'Teklif kaydedilemedi.' })
    } finally {
      setSaving(false)
    }
  }

  if (!loaded) return <p className="form-hint">Yükleniyor...</p>

  return (
    <div className="form-page" style={{ maxWidth: 'none' }}>
      <form id="offer-form" onSubmit={onSubmit}>
        <FormPageHeader
          backRoute={uiBase}
          title={id ? (readOnly ? `Teklif: ${offerNumber}` : `Teklif Düzenle: ${offerNumber}`) : 'Yeni Teklif Oluştur'}
          formId="offer-form"
          saving={saving}
          hideSave={readOnly}
          extraActions={
            id ? <span className={statusBadgeClass(status)}>{OFFER_STATUS_LABELS[status] ?? status}</span> : undefined
          }
        />
        <div className="form-page-body">
          <FormSection number="1" icon="⚙️" title="Evrak Genel Bilgileri ve Ticari Şartlar">
            <FormSplit
              left={
                <FormSubSection icon="🏢" title="A. Cari ve Müşteri Bilgileri">
                  <label className="form-col-span-2">
                    {partyLabel} <span style={{ color: 'var(--color-danger)' }}> *</span>
                    <SearchableSelect
                      options={parties}
                      getId={(p) => p.id!}
                      getLabel={(p) => (p as any).companyName}
                      value={partyId ? Number(partyId) : ''}
                      onChange={(v) => setPartyId(String(v))}
                      placeholder={`${partyLabel} ara...`}
                      disabled={readOnly}
                    />
                  </label>
                  {kind === 'SALES' && (
                    <label>
                      Plasiyer / Satış Temsilcisi
                      <select value={salesRepId} onChange={(e) => setSalesRepId(e.target.value)} disabled={readOnly}>
                        <option value="">- Seçiniz -</option>
                        {salesReps.map((r) => (
                          <option key={r.id} value={r.id}>
                            [{r.code}] {r.fullName ?? `${r.firstName ?? ''} ${r.lastName ?? ''}`.trim()}
                          </option>
                        ))}
                      </select>
                    </label>
                  )}
                  <label>
                    Ödeme Tipi
                    <select value={paymentType} onChange={(e) => setPaymentType(e.target.value)} disabled={readOnly}>
                      <option value="">- Seçiniz -</option>
                      <option value="CASH">Peşin</option>
                      <option value="CREDIT">Vadeli</option>
                    </select>
                  </label>
                  {kind === 'SALES' && selectedParty && (
                    <div className="form-col-span-2" style={{ marginTop: '0.25rem' }}>
                      <PartySummaryCard
                        name={selectedParty.companyName}
                        taxNumber={selectedParty.taxNumber}
                        balance={selectedParty.balance}
                        riskLimit={selectedParty.riskLimit}
                      />
                    </div>
                  )}
                </FormSubSection>
              }
              right={
                <FormSubSection icon="📅" title="B. Teklif Parametreleri">
                  <label>
                    Teklif Tarihi <span style={{ color: 'var(--color-danger)' }}> *</span>
                    <DateField value={offerDate} onChange={(e) => setOfferDate(e.target.value)} disabled={readOnly} required />
                  </label>
                  <label>
                    Son Geçerlilik Tarihi
                    <DateField value={validUntilDate} onChange={(e) => setValidUntilDate(e.target.value)} disabled={readOnly} />
                  </label>
                  <label>
                    Revizyon No
                    <input type="number" min={0} value={revisionNo} onChange={(e) => setRevisionNo(e.target.value)} disabled={readOnly} />
                  </label>
                  <label>
                    Para Birimi
                    <input value={currency} onChange={(e) => setCurrency(e.target.value.toUpperCase())} maxLength={3} disabled={readOnly} />
                  </label>
                  <label className="form-col-span-2">
                    Teklif Koşulları / Teslimat / Garanti
                    <textarea value={terms} onChange={(e) => setTerms(e.target.value)} rows={2} disabled={readOnly} />
                  </label>
                </FormSubSection>
              }
            />
            <FormFullRow icon="📝" title="C. Belge Genel Açıklaması ve Özel Notlar">
              <textarea
                value={notes}
                onChange={(e) => setNotes(e.target.value)}
                rows={2}
                disabled={readOnly}
                style={{ width: '100%' }}
                placeholder="Teklife ilişkin genel açıklama / özel notlar…"
              />
            </FormFullRow>
          </FormSection>

          <FormSection number="2" icon="🛍️" title="Belge Kalemleri ve Fiyatlandırma">
            <div style={{ width: '100%', overflowX: 'auto' }}>
              <table className="items-table" style={{ minWidth: '1120px' }}>
                <thead>
                  <tr>
                    <th style={{ width: '30%' }}>ÜRÜN</th>
                    <th>BİRİM</th>
                    <th>MİKTAR</th>
                    <th>BİRİM FİYAT</th>
                    <th>KDV %</th>
                    <th>İSK. 1 %</th>
                    <th>İSK. 2 %</th>
                    <th>İSK. 3 %</th>
                    <th>İSK. TL</th>
                    <th>LOT / SERİ</th>
                    <th>TUTAR</th>
                    <th></th>
                  </tr>
                </thead>
                <tbody>
                  {lines.map((l, i) => (
                    <tr key={i}>
                      <td>
                        <SearchableSelect
                          options={products}
                          getId={(p) => p.id!}
                          getLabel={(p) => `${p.productName} (${p.unit ?? '-'})`}
                          value={l.productId ? Number(l.productId) : ''}
                          onChange={(v) => onProductChange(i, v)}
                          placeholder="Ürün ara..."
                          tableCell
                          disabled={readOnly}
                        />
                      </td>
                      <td><input value={l.unit} onChange={(e) => setLine(i, { unit: e.target.value })} disabled={readOnly} style={{ width: '70px' }} /></td>
                      <td><input type="number" step="0.001" value={l.quantity} onChange={(e) => setLine(i, { quantity: e.target.value })} disabled={readOnly} style={{ width: '90px' }} /></td>
                      <td><input type="number" step="0.01" value={l.unitPrice} onChange={(e) => setLine(i, { unitPrice: e.target.value })} disabled={readOnly} style={{ width: '110px' }} /></td>
                      <td><input type="number" step="0.01" value={l.vatRate} onChange={(e) => setLine(i, { vatRate: e.target.value })} disabled={readOnly} style={{ width: '70px' }} /></td>
                      <td><input type="number" step="0.01" value={l.discountRate} onChange={(e) => setLine(i, { discountRate: e.target.value })} disabled={readOnly} style={{ width: '64px' }} /></td>
                      <td><input type="number" step="0.01" value={l.discount2} onChange={(e) => setLine(i, { discount2: e.target.value })} disabled={readOnly} style={{ width: '64px' }} /></td>
                      <td><input type="number" step="0.01" value={l.discount3} onChange={(e) => setLine(i, { discount3: e.target.value })} disabled={readOnly} style={{ width: '64px' }} /></td>
                      <td><input type="number" step="0.01" value={l.discountAmount} onChange={(e) => setLine(i, { discountAmount: e.target.value })} disabled={readOnly} style={{ width: '80px' }} /></td>
                      <td>
                        <input value={l.lotNo} onChange={(e) => setLine(i, { lotNo: e.target.value })} disabled={readOnly} placeholder="Lot" style={{ width: '70px' }} />
                        <input value={l.serialNo} onChange={(e) => setLine(i, { serialNo: e.target.value })} disabled={readOnly} placeholder="Seri" style={{ width: '70px' }} />
                      </td>
                      <td style={{ textAlign: 'right' }}>{money(lineNet(l) + lineVat(l))}</td>
                      <td style={{ whiteSpace: 'nowrap' }}>
                        <LineNotePopover value={l.lineNote} onChange={(v) => setLine(i, { lineNote: v })} disabled={readOnly} />
                        {!readOnly && (
                          <button type="button" className="btn-icon" onClick={() => setLines((prev) => prev.filter((_, idx) => idx !== i))}>
                            <Trash2 size={15} />
                          </button>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            {!readOnly && (
              <button type="button" className="btn btn-secondary" style={{ marginTop: '0.5rem' }} onClick={() => setLines((prev) => [...prev, emptyLine()])}>
                + Kalem Ekle
              </button>
            )}
          </FormSection>

          <FormSection number="3" icon="📊" title="Dip Toplam Özet Kartı">
            <DocumentTotalsCard
              currency={currency}
              gross={totals.gross}
              discount1={totals.d1}
              discount2={totals.d2}
              discount3={totals.d3}
              discountAmount={totals.da}
              net={totals.net}
              vat={totals.vat}
              grand={totals.grand}
            />
          </FormSection>
        </div>
      </form>
    </div>
  )
}
