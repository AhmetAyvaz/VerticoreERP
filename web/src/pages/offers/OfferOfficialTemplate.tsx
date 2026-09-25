import { Download, Mail, Printer } from 'lucide-react'
import { useRef } from 'react'
import { formatDateTR } from '../../utils/reportExport'
import type { CompanyProfile, Customer, Offer, Supplier } from '../../api/types'

/**
 * bkz. PROGRESS madde 119 bölüm 6 - Teklif için resmi KURUMSAL PDF/yazdırma şablonu
 * (kullanıcının `image_d3802a.png` referans tasarımı). e-Fatura/e-İrsaliye şablonlarından
 * (EInvoiceOfficialTemplate / EDespatchOfficialTemplate) FARKLI olarak bu bir GİB belgesi
 * DEĞİLDİR - firma antetli, imza/kaşe alanlı ticari bir teklif çıktısıdır.
 *
 * <p>Aynı bileşen: (a) Modal içinde önizleme, (b) "Yazdır" → `window.print()` (bkz. index.css
 * `@media print` - yalnızca `.modal-panel` görünür), (c) "PDF İndir" → html2canvas + jsPDF ile
 * A4 PDF, (d) "E-Posta Gönder" → üretilen PDF'i base64 olarak parent'a verir (o da
 * `/api/sales/offers/{id}/send-email`e POST eder).
 */

const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

/** Şablon DOM'undan A4 PDF üretir; `mode='save'` indirir, `mode='base64'` data döner. */
export async function offerElementToPdf(el: HTMLElement, fileName: string, mode: 'save' | 'base64'): Promise<string | void> {
  const [{ default: html2canvas }, { jsPDF }] = await Promise.all([import('html2canvas'), import('jspdf')])
  const canvas = await html2canvas(el, { scale: 2, backgroundColor: '#ffffff', useCORS: true })
  const pdf = new jsPDF({ unit: 'pt', format: 'a4', orientation: 'portrait' })
  const pageWidth = pdf.internal.pageSize.getWidth()
  const pageHeight = pdf.internal.pageSize.getHeight()
  const imgWidth = pageWidth
  const imgHeight = (canvas.height * imgWidth) / canvas.width
  const img = canvas.toDataURL('image/jpeg', 0.92)
  let heightLeft = imgHeight
  let position = 0
  pdf.addImage(img, 'JPEG', 0, position, imgWidth, imgHeight)
  heightLeft -= pageHeight
  while (heightLeft > 0) {
    position -= pageHeight
    pdf.addPage()
    pdf.addImage(img, 'JPEG', 0, position, imgWidth, imgHeight)
    heightLeft -= pageHeight
  }
  if (mode === 'save') {
    pdf.save(fileName)
    return
  }
  return (pdf.output('datauristring') as string).split(',')[1]
}

export function OfferOfficialTemplate({
  offer,
  company,
  party,
  kind = 'SALES',
  onRequestEmail,
}: {
  offer: Offer
  company: CompanyProfile | null
  /** Satışta Müşteri, Satın Almada Tedarikçi. */
  party: Customer | Supplier | undefined
  kind?: 'SALES' | 'PURCHASE'
  /** Verilirse "E-Posta Gönder" butonu görünür; üretilen PDF base64 + dosya adıyla çağrılır. */
  onRequestEmail?: (pdfBase64: string, fileName: string) => void
}) {
  const docRef = useRef<HTMLDivElement>(null)
  const fileName = `${offer.offerNumber ?? 'Teklif'}.pdf`
  const isPurchase = kind === 'PURCHASE'
  const docTitle = isPurchase ? 'SATIN ALMA TEKLİF TALEBİ' : 'FİYAT TEKLİFİ'
  const partyHeadLabel = isPurchase ? 'TEDARİKÇİ BİLGİLERİ' : 'MÜŞTERİ BİLGİLERİ'
  const numberLabel = isPurchase ? 'TALEP NO' : 'TEKLİF NO'
  const approvalLabel = isPurchase ? 'TEDARİKÇİ ONAYI (İmza / Kaşe)' : 'MÜŞTERİ ONAYI (İmza / Kaşe)'
  const customer = party

  const onPrint = () => window.print()
  const onDownload = async () => {
    if (docRef.current) await offerElementToPdf(docRef.current, fileName, 'save')
  }
  const onEmail = async () => {
    if (!docRef.current || !onRequestEmail) return
    const base64 = (await offerElementToPdf(docRef.current, fileName, 'base64')) as string
    onRequestEmail(base64, fileName)
  }

  const contact = customer?.contacts?.find((c) => c.isPrimary) ?? customer?.contacts?.[0]
  const address =
    customer?.addresses?.find((a) => a.isDefaultBilling || a.isDefaultShipping)?.fullAddress ??
    customer?.addresses?.[0]?.fullAddress ??
    '-'
  const currency = offer.currency ?? 'TRY'

  // "AÇIKLAMALAR VE KOŞULLAR" - teklife girilmiş özel koşul metni (satır satır) yoksa standart
  // maddeler; her satır numaralanır.
  const terms = (offer.terms ?? offer.notes ?? '')
    .split(/\r?\n/)
    .map((s) => s.trim())
    .filter(Boolean)
  const conditions = terms.length
    ? terms
    : [
        'Fiyatlarımıza KDV dahil değildir; toplam üzerinden ayrıca hesaplanmıştır.',
        `Teslimat süresi sipariş onayından itibaren belirtilen termine göre planlanır.`,
        `Ödeme koşulu: ${offer.paymentType ?? 'Peşin / mutabık kalınan vade'}.`,
        `Teklif geçerlilik süresi: ${formatDateTR(offer.validUntilDate) || '-'} tarihine kadardır.`,
      ]

  return (
    <div className="offer-quote">
      <div className="offer-quote-toolbar no-print">
        <button type="button" className="btn btn-secondary btn-sm" onClick={onPrint}>
          <Printer size={14} /> Yazdır
        </button>
        <button type="button" className="btn btn-secondary btn-sm" onClick={onDownload}>
          <Download size={14} /> PDF İndir
        </button>
        {onRequestEmail && (
          <button type="button" className="btn btn-primary btn-sm" onClick={onEmail}>
            <Mail size={14} /> E-Posta Gönder
          </button>
        )}
      </div>

      <div className="offer-quote-doc" ref={docRef}>
        {/* Üst antet */}
        <div className="offer-quote-header">
          <div className="offer-quote-firm">
            <div className="offer-quote-firm-name">{company?.name ?? 'FİRMA ADI'}</div>
            <div>{company?.address ?? '-'}</div>
            <div>Tel: {company?.phone ?? '-'}{company?.fax ? ` · Faks: ${company.fax}` : ''}</div>
            <div>
              {company?.email ?? '-'}
              {company?.website ? ` · ${company.website}` : ''}
            </div>
            <div>
              VKN: {company?.taxNumber ?? '-'}
              {company?.taxOffice ? ` · V.D.: ${company.taxOffice}` : ''}
            </div>
          </div>
          <div className="offer-quote-meta">
            <div className="offer-quote-title">{docTitle}</div>
            <table>
              <tbody>
                <tr>
                  <th>TARİH</th>
                  <td>{formatDateTR(offer.offerDate) || '-'}</td>
                </tr>
                <tr>
                  <th>{numberLabel}</th>
                  <td>{offer.offerNumber ?? '-'}{offer.revisionNo ? ` / Rev.${offer.revisionNo}` : ''}</td>
                </tr>
                <tr>
                  <th>GEÇERLİLİK</th>
                  <td>{formatDateTR(offer.validUntilDate) || '-'}</td>
                </tr>
              </tbody>
            </table>
          </div>
        </div>

        {/* Müşteri bilgileri ızgarası */}
        <div className="offer-quote-party">
          <div className="offer-quote-party-head">{partyHeadLabel}</div>
          <div className="offer-quote-party-grid">
            <div>
              <span>FİRMA ADI</span>
              <strong>{customer?.companyName ?? offer.partyName ?? '-'}</strong>
            </div>
            <div>
              <span>YETKİLİ</span>
              <strong>{contact?.fullName ?? '-'}</strong>
            </div>
            <div>
              <span>TELEFON</span>
              <strong>{contact?.phone ?? customer?.phone ?? '-'}</strong>
            </div>
            <div>
              <span>ADRES</span>
              <strong>{address}</strong>
            </div>
          </div>
        </div>

        {/* Kalem tablosu */}
        <table className="offer-quote-items">
          <thead>
            <tr>
              <th>NO</th>
              <th>KOD</th>
              <th>ÜRÜN / HİZMET ADI</th>
              <th className="num">MİKTAR</th>
              <th className="num">BİRİM FİYAT</th>
              <th className="num">KDV %</th>
              <th className="num">TOPLAM</th>
            </tr>
          </thead>
          <tbody>
            {offer.items.map((it, i) => {
              const line = it.lineTotal ?? (it.quantity ?? 0) * (it.unitPrice ?? 0)
              return (
                <tr key={it.id ?? i}>
                  <td>{i + 1}</td>
                  <td>{(it as { stockCode?: string }).stockCode ?? '-'}</td>
                  <td>{it.productName ?? `#${it.productId}`}</td>
                  <td className="num">
                    {(it.quantity ?? 0).toLocaleString('tr-TR')} {it.unit ?? ''}
                  </td>
                  <td className="num">{money(it.unitPrice)}</td>
                  <td className="num">%{it.vatRate ?? 0}</td>
                  <td className="num">{money(line)}</td>
                </tr>
              )
            })}
            {offer.items.length === 0 && (
              <tr>
                <td colSpan={7} style={{ textAlign: 'center', color: '#94a3b8' }}>
                  Kalem yok
                </td>
              </tr>
            )}
          </tbody>
        </table>

        {/* Koşullar + toplamlar */}
        <div className="offer-quote-foot">
          <div className="offer-quote-conditions">
            <div className="offer-quote-conditions-head">AÇIKLAMALAR VE KOŞULLAR</div>
            <ol>
              {conditions.map((c, i) => (
                <li key={i}>{c}</li>
              ))}
            </ol>
          </div>
          <div className="offer-quote-totals">
            <div className="row">
              <span>ARA TOPLAM</span>
              <span>
                {money(offer.netTotal)} {currency}
              </span>
            </div>
            {(offer.discountTotal ?? 0) > 0 && (
              <div className="row">
                <span>İSKONTO</span>
                <span>
                  -{money(offer.discountTotal)} {currency}
                </span>
              </div>
            )}
            <div className="row">
              <span>TOPLAM KDV</span>
              <span>
                {money(offer.vatTotal)} {currency}
              </span>
            </div>
            <div className="row grand">
              <span>GENEL TOPLAM</span>
              <span>
                {money(offer.grandTotal)} {currency}
              </span>
            </div>
          </div>
        </div>

        {/* İmza alanı */}
        <div className="offer-quote-sign">
          <div>
            <div className="offer-quote-sign-line" />
            FİRMA YETKİLİSİ (İmza / Kaşe)
          </div>
          <div>
            <div className="offer-quote-sign-line" />
            {approvalLabel}
          </div>
        </div>
      </div>
    </div>
  )
}
