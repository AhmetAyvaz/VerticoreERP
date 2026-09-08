import { useEffect, useState } from 'react'
import QRCode from 'qrcode'
import { Printer } from 'lucide-react'
import verticoreLogo from '../../assets/verticore-logo.png'
import type { CompanyProfile, Customer, Invoice, Supplier } from '../../api/types'

/**
 * bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP VE FİNANS MODÜLÜ SYSTEM REFACTORING" bölüm 2 -
 * "E-Fatura Şablonu: İrsaliye tarafında GIB_ONAYLANDI olduktan sonra açılan e-İrsaliye HTML/UBL
 * Önizleme modalının (resmi format şablonu) aynısını Fatura modülüne de uygula." Bu bileşen
 * `../delivery-notes/EDespatchOfficialTemplate.tsx`nin (bkz. o dosyanın sınıf yorumu - AYNI
 * bilinçli kapsam kararları burada da geçerlidir: gerçek GİB entegrasyonu/logosu/mührü YOK,
 * Karekod yalnızca bu belgenin kendi ETTN/No/Tarih bilgisini iç-amaçlı kodlar) fatura tarafındaki
 * BİREBİR karşılığıdır - GÖREV'in "aynısını uygula" talimatı gereği KASITLI olarak AYNI
 * `.edespatch-official*`/`.edo-*` CSS sınıf ailesini paylaşır (yeniden isimlendirmek yalnızca
 * ~150 satırlık bir CSS bloğunu birebir kopyalamak anlamına gelirdi - sınıf adları görsel/
 * yapısal olup irsaliyeye özgü bir anlam taşımıyor).
 *
 * <p><b>İrsaliyeden farkı:</b> `InvoiceItem` (bkz. api/types.ts) KDV/İskonto'yu zaten KENDİ
 * alanlarında taşır (`vatRate`/`discount1`/`discount2`/`discountAmount`) - DeliveryNote'taki gibi
 * "ürün master verisinden türetme" GEREKMEZ. Lojistik (Şoför/Araç/Taşıyıcı) bloğu faturada
 * anlamsız olduğundan YOK; yerine Ödeme Şekli/Vade Tarihi gösterilir.
 */
export function EInvoiceOfficialTemplate({
  invoice,
  direction,
  company,
  party,
}: {
  invoice: Invoice
  direction: 'SALES' | 'PURCHASE'
  company: CompanyProfile | null
  party: (Customer | Supplier) | undefined
}) {
  const onPrint = () => window.print()

  const qrPayload = `SERP-EFATURA|ETTN:${invoice.gibEttn ?? '-'}|NO:${invoice.invoiceNumber ?? '-'}|TARIH:${invoice.invoiceDate ?? '-'}`

  const senderIsCompany = direction === 'SALES'
  const senderTitle = senderIsCompany ? company?.name : party?.companyName
  const senderTaxNumber = senderIsCompany ? company?.taxNumber : (party as Supplier | undefined)?.taxNumber ?? invoice.customerTaxNumber
  const senderTaxOffice = senderIsCompany ? company?.taxOffice : (party as Supplier | undefined)?.taxOffice ?? invoice.customerTaxOffice
  const senderAddress = senderIsCompany
    ? company?.address
    : party?.addresses?.find((a) => a.isDefaultBilling)?.fullAddress ?? party?.addresses?.[0]?.fullAddress
  const senderPhone = senderIsCompany ? company?.phone : party?.phone
  const senderEmail = senderIsCompany ? company?.email : party?.email

  const receiverTitle = senderIsCompany ? party?.companyName : company?.name
  const receiverTaxNumber = senderIsCompany ? invoice.customerTaxNumber ?? party?.taxNumber : company?.taxNumber
  const receiverTaxOffice = senderIsCompany ? invoice.customerTaxOffice ?? party?.taxOffice : company?.taxOffice
  const receiverAddress = senderIsCompany
    ? invoice.billingAddressText ?? party?.addresses?.find((a) => a.isDefaultBilling)?.fullAddress ?? party?.addresses?.[0]?.fullAddress
    : company?.address
  const receiverPhone = senderIsCompany ? party?.phone : company?.phone
  const receiverEmail = senderIsCompany ? party?.email : company?.email

  const senaryoLabel: Record<string, string> = {
    TEMEL_FATURA: 'TEMEL FATURA',
    TICARI_FATURA: 'TİCARİ FATURA',
    EARSIV: 'E-ARŞİV FATURA',
  }
  const senaryo = senaryoLabel[invoice.invoiceProfile ?? ''] ?? invoice.invoiceProfile ?? '-'

  const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

  let goodsTotal = 0
  let discountTotal = 0
  let vatTotal = 0
  const rows = invoice.items.map((item, idx) => {
    const gross = (item.quantity ?? 0) * (item.unitPrice ?? 0) * (item.unitMultiplier ?? 1)
    const discountPercent = (item.discount1 ?? 0) + (item.discount2 ?? 0)
    const discountAmount = item.discountAmount ?? Math.round(((gross * discountPercent) / 100) * 100) / 100
    const net = gross - discountAmount
    const vatAmount = item.vatAmount ?? Math.round(((net * (item.vatRate ?? 0)) / 100) * 100) / 100
    goodsTotal += gross
    discountTotal += discountAmount
    vatTotal += vatAmount
    return { idx: idx + 1, item, net, discountPercent, discountAmount, vatAmount }
  })
  const grandTotal = goodsTotal - discountTotal + vatTotal

  return (
    <div className="edespatch-official">
      <div className="edespatch-official-toolbar no-print">
        <button type="button" className="btn btn-secondary btn-sm" onClick={onPrint}>
          <Printer size={14} /> Yazdır / PDF
        </button>
      </div>

      <div className="edespatch-official-header">
        <div className="edo-col edo-sender">
          {/* bkz. PROGRESS madde 153 - firma logosu (yoksa VertiCore ürün logosu). */}
          {senderIsCompany && (
            <img
              src={company?.logoDataUri || verticoreLogo}
              alt="Logo"
              style={{ maxHeight: 46, maxWidth: 190, marginBottom: 6, objectFit: 'contain' }}
            />
          )}
          <div className="edo-label">GÖNDEREN</div>
          <strong>{senderTitle ?? '-'}</strong>
          <div>{senderAddress ?? '-'}</div>
          <div>Tel/Faks: {senderPhone ?? '-'}</div>
          <div>E-Posta: {senderEmail ?? '-'}</div>
          {senderIsCompany && <div>Web: {company?.website ?? '-'}</div>}
          <div>Vergi Dairesi: {senderTaxOffice ?? '-'}</div>
          <div>VKN: {senderTaxNumber ?? '-'}</div>
          {senderIsCompany && (
            <>
              <div>Mersis No: {company?.mersisNo ?? '-'}</div>
              <div>Ticaret Sicil No: {company?.tradeRegistryNo ?? '-'}</div>
            </>
          )}
        </div>
        <div className="edo-col edo-badge">
          <div className="edo-gib-text">
            T.C. HAZİNE VE MALİYE BAKANLIĞI
            <br />
            GELİR İDARESİ BAŞKANLIĞI
          </div>
          <div className="edo-doc-type">e-Fatura</div>
        </div>
        <div className="edo-col edo-qr-block">
          <EInvoiceQrCode value={qrPayload} size={104} />
          <table className="edo-kunye-table">
            <tbody>
              <tr>
                <td>Özelleştirme No</td>
                <td>TR1.2</td>
              </tr>
              <tr>
                <td>Senaryo</td>
                <td>{senaryo}</td>
              </tr>
              <tr>
                <td>Fatura Tipi</td>
                <td>{invoice.invoiceType ?? '-'}</td>
              </tr>
              <tr>
                <td>Fatura No</td>
                <td>{invoice.invoiceNumber ?? '-'}</td>
              </tr>
              <tr>
                <td>Fatura Tarihi</td>
                <td>{invoice.invoiceDate ?? '-'}</td>
              </tr>
              <tr>
                <td>Ödeme Şekli / Vade</td>
                <td>
                  {invoice.paymentType === 'CREDIT' ? 'Kredili' : 'Peşin'}
                  {invoice.dueDate ? ` - ${invoice.dueDate}` : ''}
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>

      <div className="edespatch-official-receiver">
        <div className="edo-label">SAYIN</div>
        <strong>{receiverTitle ?? '-'}</strong>
        <div>{receiverAddress ?? '-'}</div>
        <div>
          E-Posta: {receiverEmail ?? '-'} &nbsp; Tel/Faks: {receiverPhone ?? '-'}
        </div>
        <div>
          Vergi Dairesi: {receiverTaxOffice ?? '-'} &nbsp; VKN/TCKN: {receiverTaxNumber ?? '-'}
        </div>
      </div>

      <div className="edespatch-official-ettn">ETTN: {invoice.gibEttn ?? '-'}</div>

      <table className="edespatch-official-items">
        <thead>
          <tr>
            <th>Sıra No</th>
            <th>Ürün Kodu</th>
            <th>Malzeme/Hizmet Açıklaması</th>
            <th>Miktar</th>
            <th>Birim Fiyat</th>
            <th>İskonto Oranı</th>
            <th>İskonto Tutarı</th>
            <th>KDV Oranı</th>
            <th>KDV Tutarı</th>
            <th>Mal Hizmet Tutarı</th>
          </tr>
        </thead>
        <tbody>
          {rows.map(({ idx, item, net, discountPercent, discountAmount, vatAmount }) => (
            <tr key={idx}>
              <td>{idx}</td>
              <td>{item.stockCode ?? '-'}</td>
              <td>{item.productName ?? `#${item.productId}`}</td>
              <td>
                {item.quantity} {item.unit ?? ''}
              </td>
              <td>{money(item.unitPrice)}</td>
              <td>%{discountPercent}</td>
              <td>{money(discountAmount)}</td>
              <td>%{item.vatRate}</td>
              <td>{money(vatAmount)}</td>
              <td>{money(net)}</td>
            </tr>
          ))}
        </tbody>
      </table>

      <div className="edespatch-official-totals">
        <table>
          <tbody>
            <tr>
              <td>Mal Hizmet Toplam Tutarı</td>
              <td>{money(goodsTotal)}</td>
            </tr>
            <tr>
              <td>İskonto Toplamı</td>
              <td>{money(discountTotal)}</td>
            </tr>
            <tr>
              <td>Hesaplanan KDV</td>
              <td>{money(vatTotal)}</td>
            </tr>
            <tr>
              <td>Vergiler Dahil Toplam Tutar</td>
              <td>{money(grandTotal)}</td>
            </tr>
            <tr className="edo-grand-row">
              <td>Ödenecek Tutar</td>
              <td>{money(invoice.grandTotal ?? grandTotal)} {invoice.currency ?? 'TRY'}</td>
            </tr>
          </tbody>
        </table>
      </div>

      {invoice.notes && (
        <div className="edespatch-official-logistics">
          <div className="edo-label">NOT / AÇIKLAMA</div>
          <div>{invoice.notes}</div>
        </div>
      )}
    </div>
  )
}

/** bkz. EDespatchOfficialTemplate.tsx'teki AYNI, gerçek (`qrcode` paketiyle üretilen) Karekod. */
function EInvoiceQrCode({ value, size }: { value: string; size: number }) {
  const [dataUrl, setDataUrl] = useState<string | null>(null)

  useEffect(() => {
    let cancelled = false
    QRCode.toDataURL(value, { margin: 1, width: size }).then((url) => {
      if (!cancelled) setDataUrl(url)
    })
    return () => {
      cancelled = true
    }
  }, [value, size])

  if (!dataUrl) return <div className="edo-qr-placeholder" style={{ width: size, height: size }} />
  return <img src={dataUrl} width={size} height={size} alt="Karekod" />
}
