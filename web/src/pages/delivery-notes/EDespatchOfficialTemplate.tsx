import { useEffect, useState } from 'react'
import QRCode from 'qrcode'
import { Printer } from 'lucide-react'
import type { CompanyProfile, Customer, DeliveryNote, Product, Supplier } from '../../api/types'

/**
 * bkz. "SERP UI Refactoring, IBAN Bypass, Multi-Despatch Invoicing, Driver Management &
 * e-İrsaliye Visual Template" master prompt bölüm 4 - "e-Belge" aksiyonuyla açılan resmi GİB
 * e-İrsaliye görsel şablonu. GERÇEK bir GİB entegrasyonu YOKTUR (bu projenin tüm e-Fatura/
 * e-İrsaliye akışı zaten SENKRON bir SİMÜLASYONDUR, bkz. PROGRESS.md madde 63/66 kapsam notları)
 * - bu bileşen yalnızca GÖREV'in istediği GÖRSEL/BASILI çerçeveyi üretir, resmi GİB logosu/mührü
 * KOPYALANMAZ (T.C. Hazine ve Maliye Bakanlığı ibaresi yalnızca DÜZ METİN olarak yazılır) ve
 * Karekod, gerçek bir GİB doğrulama servisini TAKLİT ETMEYEN, yalnızca bu belgenin kendi
 * ETTN/No/Tarih bilgisini taşıyan iç-amaçlı bir metin kodlar (bilinçli kapsam kararı).
 *
 * <p><b>Gönderen/Alıcı yönü:</b> gerçek e-İrsaliye'de belgeyi HER ZAMAN malı SEVK EDEN taraf
 * düzenler - SALES yönünde Gönderen=biz (Company)/Alıcı=Müşteri, PURCHASE yönünde (Gelen
 * İrsaliye) Gönderen=Tedarikçi/Alıcı=biz (Company) olacak şekilde bloklar YÖN'e göre YER
 * DEĞİŞTİRİR.
 *
 * <p><b>KDV/İskonto sütunları (bilinçli kapsam kararı):</b> `DeliveryNoteItem` bu ERP'de hiç
 * `vatRate`/`discount` alanı TAŞIMAZ (gerçek Türk pratiğinde de "sevk irsaliyesi" yalnızca
 * miktar belgesidir, KDV kırılımı FATURADA gösterilir) - KDV oranı/tutarı burada yalnızca
 * BİLGİ AMAÇLI, ilgili ürünün `salesVatRate`/`purchaseVatRate` MASTER verisinden TÜRETİLİR;
 * İskonto irsaliye kaleminde hiç modellenmediğinden her zaman 0 gösterilir.
 */
export function EDespatchOfficialTemplate({
  note,
  direction,
  company,
  party,
  products,
}: {
  note: DeliveryNote
  direction: 'SALES' | 'PURCHASE'
  company: CompanyProfile | null
  party: (Customer | Supplier) | undefined
  products: Product[]
}) {
  const onPrint = () => window.print()

  // bkz. sınıf yorumu - GİB'in gerçek doğrulama URL şemasını TAKLİT ETMEYEN, yalnızca bu
  // belgenin kendi bilgilerini taşıyan iç-amaçlı bir metin (Karekod içeriği).
  const qrPayload = `SERP-EIRSALIYE|ETTN:${note.ettn ?? '-'}|NO:${note.deliveryNoteNumber ?? '-'}|TARIH:${note.deliveryDate ?? '-'}`

  const senderIsCompany = direction === 'SALES'
  const senderTitle = senderIsCompany ? company?.name : party?.companyName
  const senderTaxNumber = senderIsCompany ? company?.taxNumber : party?.taxNumber
  const senderTaxOffice = senderIsCompany ? company?.taxOffice : party?.taxOffice
  const senderAddress = senderIsCompany ? company?.address : party?.addresses?.find((a) => a.isDefaultShipping || a.isDefaultBilling)?.fullAddress ?? party?.addresses?.[0]?.fullAddress
  const senderPhone = senderIsCompany ? company?.phone : party?.phone
  const senderEmail = senderIsCompany ? company?.email : party?.email

  const receiverTitle = senderIsCompany ? party?.companyName : company?.name
  const receiverTaxNumber = senderIsCompany ? party?.taxNumber : company?.taxNumber
  const receiverTaxOffice = senderIsCompany ? party?.taxOffice : company?.taxOffice
  const receiverAddress = senderIsCompany
    ? note.shippingAddressText ?? party?.addresses?.find((a) => a.isDefaultShipping || a.isDefaultBilling)?.fullAddress ?? party?.addresses?.[0]?.fullAddress
    : company?.address
  const receiverPhone = senderIsCompany ? party?.phone : company?.phone
  const receiverEmail = senderIsCompany ? party?.email : company?.email

  // bkz. Invoice'daki isEfaturaUser tabanlı Senaryo otomasyonuyla AYNI ilke (madde 39) - burada
  // yalnızca GÖRSEL etikettir, backend'de ayrı bir alan olarak SAKLANMAZ.
  const senaryo = party?.isEfaturaUser ? 'TİCARİ İRSALİYE' : 'TEMEL İRSALİYE'

  const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

  const vatRateFor = (productId: number) => {
    const p = products.find((x) => x.id === productId)
    return (direction === 'SALES' ? p?.salesVatRate : p?.purchaseVatRate) ?? 0
  }

  let goodsTotal = 0
  let vatTotal = 0
  const rows = note.items.map((item, idx) => {
    const lineTotal = (item.quantity ?? 0) * (item.unitPrice ?? 0) * (item.unitMultiplier ?? 1)
    const vatRate = vatRateFor(item.productId)
    const vatAmount = Math.round(((lineTotal * vatRate) / 100) * 100) / 100
    goodsTotal += lineTotal
    vatTotal += vatAmount
    return { idx: idx + 1, item, lineTotal, vatRate, vatAmount }
  })
  const grandTotal = goodsTotal + vatTotal

  return (
    <div className="edespatch-official">
      <div className="edespatch-official-toolbar no-print">
        <button type="button" className="btn btn-secondary btn-sm" onClick={onPrint}>
          <Printer size={14} /> Yazdır / PDF
        </button>
      </div>

      <div className="edespatch-official-header">
        <div className="edo-col edo-sender">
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
          <div className="edo-doc-type">e-İrsaliye</div>
        </div>
        <div className="edo-col edo-qr-block">
          <EDespatchQrCode value={qrPayload} size={104} />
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
                <td>İrsaliye Tipi</td>
                <td>SEVK</td>
              </tr>
              <tr>
                <td>İrsaliye No</td>
                <td>{note.deliveryNoteNumber ?? '-'}</td>
              </tr>
              <tr>
                <td>İrsaliye Tarihi</td>
                <td>{note.deliveryDate ?? '-'}</td>
              </tr>
              <tr>
                <td>Düzenleme Saati / Fiili Sevk</td>
                <td>{note.actualShipDate ?? '-'}</td>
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

      <div className="edespatch-official-ettn">ETTN: {note.ettn ?? '-'}</div>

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
            <th>Diğer Vergiler</th>
            <th>Mal Hizmet Tutarı</th>
          </tr>
        </thead>
        <tbody>
          {rows.map(({ idx, item, lineTotal, vatRate, vatAmount }) => (
            <tr key={idx}>
              <td>{idx}</td>
              <td>{item.stockCode ?? '-'}</td>
              <td>{item.productName ?? `#${item.productId}`}</td>
              <td>
                {item.quantity} {item.unit ?? ''}
              </td>
              <td>{money(item.unitPrice)}</td>
              <td>%0</td>
              <td>{money(0)}</td>
              <td>%{vatRate}</td>
              <td>{money(vatAmount)}</td>
              <td>{money(0)}</td>
              <td>{money(lineTotal)}</td>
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
              <td>{money(0)}</td>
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
              <td>{money(grandTotal)}</td>
            </tr>
          </tbody>
        </table>
      </div>

      <div className="edespatch-official-logistics">
        <div className="edo-label">SEVK / LOJİSTİK BİLGİLERİ</div>
        <div className="edo-logistics-grid">
          <div>
            <strong>Şoför Adı Soyadı:</strong> {note.driverName ?? '-'}
          </div>
          <div>
            <strong>Şoför TCKN:</strong> {note.carrierTaxNumber ?? '-'}
          </div>
          <div>
            <strong>Araç Plakası:</strong> {note.vehiclePlate ?? '-'}
          </div>
          <div>
            <strong>Taşıyıcı Firma İsmi:</strong> {note.carrierTitle ?? '-'}
          </div>
          <div>
            <strong>Taşıyıcı VKN/TCKN:</strong> {note.carrierTaxNumber ?? '-'}
          </div>
        </div>
      </div>
    </div>
  )
}

/** bkz. sınıf yorumu - gerçek, çalışan (`qrcode` paketiyle üretilen) bir Karekod resmi;
 * ETTN/No/Tarih dışında hiçbir dış servise istek ATILMAZ (tamamen istemci taraflı üretim). */
function EDespatchQrCode({ value, size }: { value: string; size: number }) {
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
