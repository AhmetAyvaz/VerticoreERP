import { ArrowLeft } from 'lucide-react'
import { useEffect, useMemo, useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { ComponentSerialSelection, Product, ProductKitComponent, ReturnPrefill } from '../../api/types'
import { FormPageHeader } from '../../components/FormPageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { todayLocalDate } from '../../utils/date'
import { DateField } from '../../components/DateField'
import { SerialSelectionModal, type SerialSlot, type SerialSelectionResult } from '../../components/SerialSelectionModal'
import { UnitText } from '../../hooks/useUnitLabel'

interface Line {
  productId: number
  productName: string
  unit: string
  soldQuantity: number
  previouslyReturnedQuantity: number
  /** Kullanıcının bu ekranda girdiği İade Edilecek Miktar (metin - anlık doğrulama için). */
  returnQuantity: string
  /** bkz. GÖREV bölüm 4.B "Değiştirilemez Alan Kısıtı" - DEĞİŞTİRİLEMEZ, orijinal faturadan gelir. */
  unitPrice: number
  vatRate: number
  /** bkz. PROGRESS madde 185 - kit/BOM kalemi iadesinde bileşen başına lot/seri seçimi (hangi
   * fiziksel birim/lot geri geldiği - rastgele bir seri "iade edildi" denemez). */
  componentSerialSelections?: ComponentSerialSelection[]
  /** bkz. PROGRESS madde 193 - kit-DIŞI (plain) lot/seri takipli kalemde seçim. */
  lotNo?: string
  serialNo?: string
  serialNumbers?: string[]
}

const money = (n: number) => n.toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

/**
 * bkz. "ERP Muhasebe, Fatura ve İade Yönetimi" master prompt (bölüm 4) - "İade Oluşturma"
 * ekranının KATI iş mantığıyla TAM yeniden yazımı: eski serbest-metin/hiçbir kısıt taşımayan
 * form (elle ürün/miktar/fiyat/KDV girişi, satılan miktar kontrolü YOK) TAMAMEN kaldırıldı.
 *
 * <p>A. Header & Navigasyon Guard: sol üstte "← Fatura Listesine Dön", Orijinal Fatura No +
 * Cari Adı bilgi kartı. Numaratör Bağlantısı - bkz. `ReturnController.nextCreditNoteNumber()`
 * (backend, `SALES_RETURN`/`PURCHASE_RETURN` Numaratör nesneleri, tanımlı değilse eski
 * sisteme graceful düşer).
 *
 * <p>B. Otomatik Veri Yükleme: TEK bir `GET /api/returns/prefill` isteğiyle Cari/VKN/Tarih/
 * Kalemler (Satılan Miktar, Önceki İade, Birim Fiyat, KDV %) doldurulur. Birim Fiyat/KDV %
 * DEĞİŞTİRİLEMEZ (disabled), "+ Kalem Ekle" YOK (orijinal faturada olmayan bir ürün iadeye
 * eklenemez - satır kümesi SABİTTİR, yalnızca İade Edilecek Miktar girilir).
 *
 * <p>C. Çift Katmanlı Miktar Validasyonu: UI anlık kontrol (kırmızı çerçeve + uyarı + Kaydet
 * disabled) + backend'in AYNI kontrolü GÜNCEL veritabanı durumuyla TEKRAR yapması (bkz.
 * `ReturnController.assertNotOverReturned` - 400 ile reddeder, concurrency guard).
 *
 * <p>D. Canlı Dip Toplam Özeti: Ara Toplam + KDV oranı kırılımlı satırlar + Genel Toplam.
 *
 * <p>E. Otomatik Muhasebe Entegrasyonu: bilinçli olarak DEĞİŞTİRİLMEDİ - `ReturnService.
 * approve()` ZATEN mevcut, DOĞRU (610/391/120 satış iadesi; 320/153/191 alış iadesi - bkz.
 * V2__seed_posting_rules.sql) `posting_rules` motorunu kullanıyordu; bu ekran yalnızca o
 * ZATEN ÇALIŞAN akışı TETİKLER (create + approve), YENİ bir posting mantığı YAZILMADI (bkz.
 * PROGRESS.md madde 61 "Bulunan Çelişki" notu - GÖREV'in 191/391 hesap talimatı ile mevcut,
 * muhasebesel olarak DOĞRU kural arasındaki fark BİLİNÇLİ olarak KORUNDU).
 */
export function ReturnFormPage({ direction }: { direction: 'SALES' | 'PURCHASE' }) {
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const originalInvoiceId = searchParams.get('originalInvoiceId')

  const [prefill, setPrefill] = useState<ReturnPrefill | null>(null)
  const [lines, setLines] = useState<Line[]>([])
  // bkz. PROGRESS madde 185 - kit satırının hangi ürün olduğunu bilmek için (ReturnPrefill
  // bunu taşımıyor, satır kümesi sabit olduğundan diğer formlardaki gibi bir seçici yok).
  const [products, setProducts] = useState<Product[]>([])
  const [serialModalIndex, setSerialModalIndex] = useState<number | null>(null)
  const [serialModalSlots, setSerialModalSlots] = useState<SerialSlot[]>([])
  // bkz. PROGRESS madde 193 - aynı modal hem kit bileşen seçimi hem kit-dışı (plain) lot/seri
  // seçimi için kullanılır; hangi moddayız bilmek gerekir (onSave farklı alanlara yazar).
  const [serialModalMode, setSerialModalMode] = useState<'KIT' | 'PLAIN'>('KIT')
  const [reason, setReason] = useState('')
  const [creditNoteDate, setCreditNoteDate] = useState(() => todayLocalDate())
  const { showNotification } = useNotification()
  const [saving, setSaving] = useState(false)
  const [success, setSuccess] = useState<{ id: number; creditNoteNumber?: string } | null>(null)

  const invoiceListRoute = direction === 'SALES' ? '/sales/invoices' : '/purchases/invoices'
  const partyType = direction === 'SALES' ? 'CUSTOMER' : 'SUPPLIER'

  useEffect(() => {
    if (!originalInvoiceId) return
    apiClient.get<ReturnPrefill>('/api/returns/prefill', { params: { direction, originalInvoiceId } }).then((res) => {
      setPrefill(res.data)
      setLines(
        res.data.items.map((it) => ({
          productId: it.productId,
          productName: it.productName ?? `#${it.productId}`,
          unit: it.unit ?? '-',
          soldQuantity: it.soldQuantity,
          previouslyReturnedQuantity: it.previouslyReturnedQuantity,
          returnQuantity: '0',
          unitPrice: it.unitPrice,
          vatRate: it.vatRate,
        })),
      )
    })
  }, [direction, originalInvoiceId])

  useEffect(() => {
    apiClient.get<Product[]>('/api/inventory/products', { params: { activeCategoryOnly: true } }).then((res) => setProducts(res.data))
  }, [])

  const updateReturnQuantity = (productId: number, value: string) => {
    setLines((prev) => prev.map((l) => (l.productId === productId ? { ...l, returnQuantity: value } : l)))
  }

  // bkz. PROGRESS madde 185 - kit satırında iade edilen bileşenlerin lot/seri seçimi (satıştaki
  // AYNI SerialSelectionModal deseni - bkz. SalesInvoiceFormPage/DeliveryNoteFormPage).
  const openSerialModal = async (index: number) => {
    const line = lines[index]
    const product = products.find((p) => p.id === line.productId)
    const qty = Number(line.returnQuantity) || 0
    if (product?.isKit) {
      const res = await apiClient.get<ProductKitComponent[]>(`/api/inventory/products/${product.id}/components`)
      const slots: SerialSlot[] = res.data
        .map((c) => {
          const compProduct = products.find((p) => p.id === c.componentProductId)
          if (!compProduct?.trackingType || compProduct.trackingType === 'NONE') return null
          const existing = line.componentSerialSelections?.find((s) => s.componentProductId === c.componentProductId)
          return {
            key: String(c.componentProductId),
            label: compProduct.productName ?? `Ürün #${c.componentProductId}`,
            requiredQty: c.quantity * qty,
            trackingType: compProduct.trackingType as SerialSlot['trackingType'],
            initialLotNo: existing?.lotNo,
            initialSerialNumbers: existing?.serialNumbers,
            lotRequired: true,
          } satisfies SerialSlot
        })
        .filter((s): s is NonNullable<typeof s> => s !== null)
      if (slots.length === 0) {
        showNotification({ type: 'info', title: 'Bileşen Seçimi Gerekmiyor', message: 'Bu kit içinde lot/seri takipli bileşen yok.' })
        return
      }
      setSerialModalMode('KIT')
      setSerialModalSlots(slots)
      setSerialModalIndex(index)
      return
    }
    // bkz. PROGRESS madde 193 - canlı bulgu: kit-DIŞI (plain) lot/seri takipli kalemde iade
    // eskiden lot/seri hiç sormuyordu (alan dahi yoktu) - stock_lots kalıcı bayat kalıyordu.
    if (!product?.trackingType || product.trackingType === 'NONE') return
    const slots: SerialSlot[] = [
      {
        key: 'PLAIN',
        label: line.productName,
        requiredQty: qty,
        trackingType: product.trackingType as SerialSlot['trackingType'],
        initialLotNo: line.lotNo,
        initialSerialNumbers: line.serialNumbers,
        lotRequired: true,
      },
    ]
    setSerialModalMode('PLAIN')
    setSerialModalSlots(slots)
    setSerialModalIndex(index)
  }

  const handleSerialModalSave = (results: SerialSelectionResult[]) => {
    if (serialModalIndex === null) return
    if (serialModalMode === 'PLAIN') {
      const r = results[0]
      setLines((prev) =>
        prev.map((l, i) =>
          i === serialModalIndex
            ? {
                ...l,
                lotNo: r.lotNo ?? undefined,
                serialNo: r.serialNumbers?.[0] ?? undefined,
                serialNumbers: r.serialNumbers ?? undefined,
              }
            : l,
        ),
      )
    } else {
      const selections: ComponentSerialSelection[] = results.map((r) => ({
        componentProductId: Number(r.key),
        lotNo: r.lotNo ?? undefined,
        serialNumbers: r.serialNumbers ?? undefined,
      }))
      setLines((prev) => prev.map((l, i) => (i === serialModalIndex ? { ...l, componentSerialSelections: selections } : l)))
    }
    setSerialModalIndex(null)
    setSerialModalSlots([])
  }

  /** bkz. GÖREV bölüm 4.C - UI Validasyonu: (İade Edilecek Miktar + Önceki İade) > Satılan Miktar. */
  const lineError = (line: Line): string | null => {
    const qty = Number(line.returnQuantity)
    if (Number.isNaN(qty) || qty < 0) return 'Geçerli bir miktar girin'
    if (line.previouslyReturnedQuantity + qty > line.soldQuantity) return 'Satılan miktardan fazla iade yapılamaz'
    return null
  }

  const lineTotals = useMemo(
    () =>
      lines.map((l) => {
        const qty = Number(l.returnQuantity) || 0
        const net = qty * l.unitPrice
        const vat = net * (l.vatRate / 100)
        return { productId: l.productId, qty, net, vat, grand: net + vat }
      }),
    [lines],
  )

  const hasAnyLineError = lines.some((l) => Number(l.returnQuantity) > 0 && lineError(l) != null)
  const hasAnyQuantity = lineTotals.some((t) => t.qty > 0)

  const netTotal = lineTotals.reduce((s, t) => s + t.net, 0)
  const vatTotal = lineTotals.reduce((s, t) => s + t.vat, 0)
  const grandTotal = netTotal + vatTotal
  /** bkz. GÖREV bölüm 4.D - KDV Toplamı %10/%20 kırılımlı ayrı satırlar (bu projede en yaygın
   * iki oran; farklı bir oran varsa "Diğer" başlığı altında toplanır, hiçbir tutar
   * sessizce KAYBOLMAZ). */
  const vatByRate = useMemo(() => {
    const byRate = new Map<number, number>()
    lines.forEach((l, i) => {
      if (lineTotals[i].qty <= 0) return
      byRate.set(l.vatRate, (byRate.get(l.vatRate) ?? 0) + lineTotals[i].vat)
    })
    return [...byRate.entries()].sort((a, b) => a[0] - b[0])
  }, [lines, lineTotals])

  const canSave = !!prefill && hasAnyQuantity && !hasAnyLineError

  const onSubmit = async () => {
    if (!prefill || !originalInvoiceId) return
    setSaving(true)
    try {
      const createRes = await apiClient.post('/api/returns', {
        direction,
        originalInvoiceId: Number(originalInvoiceId),
        partyType,
        partyId: prefill.partyId,
        warehouseId: prefill.warehouseId,
        creditNoteDate,
        reason: reason || undefined,
        items: lines
          .filter((l) => Number(l.returnQuantity) > 0)
          .map((l) => ({
            productId: l.productId,
            quantity: Number(l.returnQuantity),
            unitPrice: l.unitPrice,
            vatRate: l.vatRate,
            componentSerialSelections: l.componentSerialSelections,
            lotNo: l.lotNo,
            serialNo: l.serialNo,
            serialNumbers: l.serialNumbers,
          })),
      })
      setSuccess({ id: createRes.data.id, creditNoteNumber: createRes.data.creditNoteNumber })
      showNotification({ type: 'success', title: 'İade Kaydedildi', message: `İade taslak olarak kaydedildi (${createRes.data.creditNoteNumber ?? `#${createRes.data.id}`}).` })
    } catch (err: any) {
      showNotification({ type: 'error', title: 'İade Kaydedilemedi', message: err.response?.data?.message ?? 'İade kaydedilemedi' })
    } finally {
      setSaving(false)
    }
  }

  const onApprove = async () => {
    if (!success) return
    try {
      await apiClient.post(`/api/returns/${success.id}/approve`)
      showNotification({ type: 'success', title: 'İade Onaylandı', message: 'İade onaylandı, muhasebe kaydı oluşturuldu.' })
      navigate(direction === 'SALES' ? '/sales/invoices' : '/purchases/invoices')
    } catch (err: any) {
      showNotification({ type: 'error', title: 'İade Onaylanamadı', message: err.response?.data?.message ?? 'İade onaylanamadı' })
    }
  }

  if (!originalInvoiceId) {
    return (
      <div className="form-page-wide">
        <FormPageHeader backRoute={invoiceListRoute} backLabel="Fatura Listesine Dön" title={direction === 'SALES' ? 'İade Oluştur (Satış)' : 'İade Oluştur (Satın Alma)'} hideActions />
        <div className="card">
          <p className="form-hint">Orijinal fatura belirtilmedi. Fatura Listesi'nden &quot;İade Et&quot; ile bu ekrana gelinmelidir.</p>
        </div>
      </div>
    )
  }

  return (
    <div className="form-page">
      {/* A. Header & Navigasyon Guard */}
      <div className="form-page-header">
        <div className="form-page-header-left">
          <button type="button" className="form-page-back" onClick={() => navigate(invoiceListRoute)}>
            <ArrowLeft size={16} /> Fatura Listesine Dön
          </button>
          <h2 className="form-page-title">{direction === 'SALES' ? 'İade Oluştur (Satış)' : 'İade Oluştur (Satın Alma)'}</h2>
        </div>
        <div className="form-page-actions">
          {!success ? (
            <button type="button" className="btn btn-primary" disabled={!canSave || saving} onClick={onSubmit}>
              {saving ? 'Kaydediliyor...' : 'İadeyi Kaydet'}
            </button>
          ) : (
            <button type="button" className="btn btn-primary" onClick={onApprove}>
              Onayla (Muhasebe Kaydı Oluştur)
            </button>
          )}
        </div>
      </div>

      <div className="form-page-body">
        {success && (
          <p className="saved-hint">
            İade taslak olarak kaydedildi ({success.creditNoteNumber ?? `#${success.id}`}). Muhasebe kaydının oluşması için "Onayla" butonuna basın.
          </p>
        )}

        {prefill && (
          <div style={{ background: 'var(--color-surface-alt, #f8fafc)', padding: '0.9rem', borderRadius: 'var(--radius)', marginBottom: '1rem' }}>
            <div className="form-grid-2">
              <div>
                <strong>Orijinal Fatura No:</strong> {prefill.invoiceNumber}
              </div>
              <div>
                <strong>Fatura Tarihi:</strong> {prefill.invoiceDate}
              </div>
              <div>
                <strong>Cari:</strong> {prefill.partyName}
              </div>
              <div>
                <strong>VKN/TCKN:</strong> {prefill.partyTaxNumber ?? '-'}
              </div>
            </div>
          </div>
        )}

        <div className="card-field-grid">
          <label>
            İade Tarihi
            <DateField value={creditNoteDate} onChange={(e) => setCreditNoteDate(e.target.value)} required disabled={!!success} />
          </label>
          <label>
            Neden
            <input value={reason} onChange={(e) => setReason(e.target.value)} disabled={!!success} />
          </label>
        </div>

        {/* B/C. Otomatik Veri Yükleme + Çift Katmanlı Miktar Validasyonu */}
        <div className="table-scroll-x">
          <table className="items-table">
            <thead>
              <tr>
                <th>Ürün Adı</th>
                <th>Satılan Miktar</th>
                <th>Önceki İade</th>
                <th>İade Edilecek Miktar</th>
                <th>Bileşen Seri/Lot</th>
                <th>Birim Fiyat</th>
                <th>KDV %</th>
                <th>İade Tutarı</th>
              </tr>
            </thead>
            <tbody>
              {lines.map((line, idx) => {
                const err = Number(line.returnQuantity) > 0 ? lineError(line) : null
                const remaining = line.soldQuantity - line.previouslyReturnedQuantity
                return (
                  <tr key={line.productId}>
                    <td>
                      {line.productName} <span className="form-hint">(<UnitText code={line.unit} />)</span>
                    </td>
                    <td>{line.soldQuantity}</td>
                    <td>{line.previouslyReturnedQuantity}</td>
                    <td>
                      <input
                        type="number"
                        min={0}
                        max={remaining}
                        step="0.001"
                        value={line.returnQuantity}
                        disabled={!!success}
                        onChange={(e) => updateReturnQuantity(line.productId, e.target.value)}
                        style={err ? { borderColor: 'var(--color-danger)', outlineColor: 'var(--color-danger)' } : undefined}
                      />
                      {err && (
                        <div style={{ color: 'var(--color-danger)', fontSize: '0.75rem', marginTop: '0.2rem' }}>{err}</div>
                      )}
                    </td>
                    <td>
                      {(() => {
                        const product = products.find((p) => p.id === line.productId)
                        if (product?.isKit) {
                          return (
                            <>
                              <button type="button" className="btn btn-secondary" style={{ padding: '2px 8px', fontSize: '0.8rem' }}
                                onClick={() => openSerialModal(idx)} disabled={!!success || Number(line.returnQuantity) <= 0}>
                                Bileşen Seri/Lot Seç
                              </button>
                              {(line.componentSerialSelections?.length ?? 0) > 0 && (
                                <div className="form-hint">{line.componentSerialSelections!.length} bileşen seçildi</div>
                              )}
                            </>
                          )
                        }
                        // bkz. PROGRESS madde 193 - kit-dışı lot/seri takipli kalem seçimi.
                        if (product?.trackingType && product.trackingType !== 'NONE') {
                          return (
                            <>
                              <button type="button" className="btn btn-secondary" style={{ padding: '2px 8px', fontSize: '0.8rem' }}
                                onClick={() => openSerialModal(idx)} disabled={!!success || Number(line.returnQuantity) <= 0}>
                                Lot/Seri Seç
                              </button>
                              {(line.lotNo || (line.serialNumbers?.length ?? 0) > 0) && (
                                <div className="form-hint">{line.lotNo ?? `${line.serialNumbers!.length} seri no seçildi`}</div>
                              )}
                            </>
                          )
                        }
                        return <span className="form-hint">-</span>
                      })()}
                    </td>
                    <td>
                      {/* bkz. GÖREV bölüm 4.B "Değiştirilemez Alan Kısıtı" - KESİNLİKLE disabled. */}
                      <input type="number" value={line.unitPrice} disabled title="Orijinal faturadan gelir, değiştirilemez" />
                    </td>
                    <td>
                      <input type="number" value={line.vatRate} disabled title="Orijinal faturadan gelir, değiştirilemez" />
                    </td>
                    <td>{money(lineTotals[idx].grand)}</td>
                  </tr>
                )
              })}
              {lines.length === 0 && (
                <tr>
                  <td colSpan={8} style={{ textAlign: 'center', color: 'var(--color-text-secondary)' }}>
                    Yükleniyor...
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
        {/* bkz. GÖREV bölüm 4.B - "+ Kalem Ekle" butonu BİLİNÇLİ olarak YOK (orijinal faturada
            olmayan bir ürün iadeye eklenemez). */}

        {/* D. Canlı Dip Toplam Özeti */}
        <div style={{ display: 'flex', justifyContent: 'flex-end', marginTop: '1rem' }}>
          <div style={{ minWidth: '280px', background: 'var(--color-surface-alt, #f8fafc)', padding: '0.9rem', borderRadius: 'var(--radius)' }}>
            <div style={{ display: 'flex', justifyContent: 'space-between' }}>
              <span>İade Ara Toplamı</span> <span>{money(netTotal)}</span>
            </div>
            {vatByRate.map(([rate, amount]) => (
              <div key={rate} style={{ display: 'flex', justifyContent: 'space-between', color: 'var(--color-text-secondary)', fontSize: '0.9rem' }}>
                <span>İade KDV Toplamı (%{rate})</span> <span>{money(amount)}</span>
              </div>
            ))}
            {vatByRate.length === 0 && (
              <div style={{ display: 'flex', justifyContent: 'space-between', color: 'var(--color-text-secondary)', fontSize: '0.9rem' }}>
                <span>İade KDV Toplamı</span> <span>{money(0)}</span>
              </div>
            )}
            <div style={{ display: 'flex', justifyContent: 'space-between', fontWeight: 700, marginTop: '0.4rem', borderTop: '1px solid var(--color-border)', paddingTop: '0.4rem' }}>
              <span>GENEL İADE TUTARI</span> <span>{money(grandTotal)}</span>
            </div>
          </div>
        </div>
      </div>
      {serialModalIndex !== null && (
        <SerialSelectionModal
          title="İade Edilen Bileşen Lot / Seri No Seçimi"
          slots={serialModalSlots}
          onClose={() => {
            setSerialModalIndex(null)
            setSerialModalSlots([])
          }}
          onSave={handleSerialModalSave}
        />
      )}
    </div>
  )
}
