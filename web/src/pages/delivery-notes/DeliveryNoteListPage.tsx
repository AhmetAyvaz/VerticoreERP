import { useEffect, useMemo, useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Customer, DeliveryNote, Invoice, PurchaseInvoice, Supplier } from '../../api/types'
import {
  AlertOctagon,
  AlertTriangle,
  CheckCircle2,
  Copy,
  Eye,
  FileOutput,
  ListChecks,
  Pencil,
  Plus,
  Printer,
  QrCode,
  Search,
  Send,
  SplitSquareHorizontal,
  Trash2,
  Truck,
  XCircle,
} from 'lucide-react'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Drawer } from '../../components/Drawer'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { todayLocalDate } from '../../utils/date'

/** bkz. "SERP Fatura, e-İrsaliye, Stok, Finans, Yevmiye Fişi ve Bilanço Modülleri..." master
 * prompt bölüm 12/13 - e-İrsaliye Statü ve Lojistik Yönetimi State Machine. `status`
 * (OPEN/INVOICED/CANCELLED, "faturalaştırıldı mı" ekseni) İLE KARIŞTIRILMASIN;
 * `approvalStatus`/`edespatchStatus` YENİ, ORTOGONAL eksenlerdir (bkz. DeliveryNote.java
 * sınıf yorumu).
 *
 * bkz. "SERP Yevmiye Fişi UI Revizyonu, Otomatik Açıklama Temizliği, e-İrsaliye State Machine
 * ve e-Dönüşüm Aksiyon Yönetimi Refactoring" master prompt bölüm 3 - 9 KESİN duruma çıkarıldı:
 * eskiden TEK bir `edespatchStatus=PENDING` hem "GİB'e Gönderiliyor" hem "Yolda/Alıcı Onayı
 * Bekleniyor" fazlarını temsil ediyordu; artık backend'de AYRI (`SUBMITTING`/`PENDING`) ve
 * YENİ bir "Hata Aldı" (`ERROR`) terminal durumu var (bkz. DespatchEfaturaStatus.java).
 */
type DespatchUiState =
  | 'TASLAK'
  | 'ONAY_BEKLIYOR'
  | 'GONDERIME_HAZIR'
  | 'GIB_GONDERILIYOR'
  | 'GIB_BEKLENIYOR'
  | 'TAMAMLANDI'
  | 'KISMI_KABUL'
  | 'REDDEDILDI'
  | 'HATA_ALDI'
  | 'FATURALASTIRILDI'
  | 'IPTAL'

function classifyDespatch(note: DeliveryNote): DespatchUiState {
  if (note.status === 'CANCELLED') return 'IPTAL'
  if (note.status === 'INVOICED') return 'FATURALASTIRILDI'
  if (note.approvalStatus === 'DRAFT') return 'TASLAK'
  if (note.approvalStatus === 'PENDING_APPROVAL') return 'ONAY_BEKLIYOR'
  switch (note.edespatchStatus) {
    case 'SUBMITTING':
      return 'GIB_GONDERILIYOR'
    case 'PENDING':
      return 'GIB_BEKLENIYOR'
    case 'ACCEPTED':
      return 'TAMAMLANDI'
    case 'PARTIALLY_ACCEPTED':
      return 'KISMI_KABUL'
    case 'REJECTED':
      return 'REDDEDILDI'
    case 'ERROR':
      return 'HATA_ALDI'
    default:
      return 'GONDERIME_HAZIR'
  }
}

const DESPATCH_STATE_LABELS: Record<DespatchUiState, string> = {
  TASLAK: 'Taslak',
  ONAY_BEKLIYOR: 'Onay Bekliyor',
  GONDERIME_HAZIR: 'Gönderime Hazır',
  GIB_GONDERILIYOR: "GİB'e Gönderiliyor",
  GIB_BEKLENIYOR: 'Yolda / Alıcı Onayı Bekliyor',
  TAMAMLANDI: 'Başarıyla Tamamlandı',
  KISMI_KABUL: 'Kısmi Kabul Edildi',
  REDDEDILDI: 'Reddedildi / Mal Geri Dönüyor',
  HATA_ALDI: 'Hata Aldı',
  FATURALASTIRILDI: 'Faturalaştırıldı',
  IPTAL: 'İptal Edildi',
}
const DESPATCH_STATE_BADGE_CLASS: Record<DespatchUiState, string> = {
  TASLAK: 'status-draft',
  ONAY_BEKLIYOR: 'status-default',
  GONDERIME_HAZIR: 'status-default',
  GIB_GONDERILIYOR: 'status-default',
  GIB_BEKLENIYOR: 'status-default',
  TAMAMLANDI: 'status-approved',
  KISMI_KABUL: 'status-draft',
  REDDEDILDI: 'status-cancelled',
  HATA_ALDI: 'status-cancelled',
  FATURALASTIRILDI: 'status-approved',
  IPTAL: 'status-cancelled',
}

/** bkz. GÖREV bölüm 3 - "Kesin State Machine ve Buton Yönetimi" tablosunun literal okuması:
 * Taslak satırının notu ("*Yazdır, GİB'e Gönder, İptal Et yok*") Yazdır/İptal Et'in DİĞER
 * durumlarda mevcut, yalnızca Taslak'ta İSTİSNAİ olarak YOK sayıldığı anlamına gelir - bu
 * yüzden ikisi de "baseline" kabul edilip yalnızca Taslak'ta gizlenir; İptal Et ayrıca
 * sonuçlanmış (Tamamlandı/Kısmi Kabul/Reddedildi/Hata Aldı) durumlarda da GİZLENİR (kendi
 * özel çözüm yollarına sahipler - Faturalaştır/Yeni İrsaliye/Kopyala). */
function canPrint(state: DespatchUiState): boolean {
  return state !== 'TASLAK'
}
function canCancelDespatch(state: DespatchUiState): boolean {
  return state === 'ONAY_BEKLIYOR' || state === 'GONDERIME_HAZIR' || state === 'GIB_GONDERILIYOR' || state === 'GIB_BEKLENIYOR'
}

/**
 * bkz. serp-spec.md SS1.8 (Satis) / SS2.7 (Satin Alma) - Irsaliye Listesi, PROGRESS.md
 * madde 39 - Akilli Islemler menusu (3 kademeli) + coklu secim ile "Secilenleri
 * Birlestirerek Faturalastir". Coklu birlestirme HALEN eski (server-side, dogrudan
 * kaydeden) `POST /api/delivery-notes/convert-to-*-invoice` uc noktasini kullanir
 * (bkz. DeliveryNoteToInvoiceService) - GÖREV bölüm 3 (madde 48) yalnizca TEKIL
 * "📄 Faturalaştır" aksiyonunun davranışını DEĞİŞTİRDİ: artık sunucuda dogrudan
 * fatura oluşturmuyor, bunun yerine Fatura formuna ÖNCEDEN DOLDURULMUŞ (ama henüz
 * kaydedilmemiş) state ile yönlendiriyor (bkz. onFaturalastirClick,
 * SalesInvoiceFormPage/PurchaseInvoiceFormPage `prefillInvoice`) - kullanıcı formu
 * gözden geçirip/değiştirip normal "Fatura Oluştur" ile kaydeder; o an backend
 * `sourceDeliveryNoteIds` üzerinden İrsaliye'yi INVOICED yapar ve join'i kurar
 * (bkz. SalesInvoiceController/PurchaseInvoiceController.linkSourceDeliveryNotes).
 *
 * bkz. GÖREV bölüm 3 (madde 48) - "Statü Kısıt Mimarisi": bu şemada ayrı bir
 * Hazırlanıyor/Yolda/Sevk Edildi katmanı YOK (delivery_notes.status yalnızca
 * OPEN/INVOICED/CANCELLED taşır, bkz. DeliveryNoteStatus.java) - bilinçli kapsam
 * kararı: OPEN = "Hazırlanıyor/Taslak" katmanına (editable/deletable/faturalastirilabilir/
 * iptal edilebilir), INVOICED/CANCELLED = kilitli katmana karşılık gelir (bkz.
 * PROGRESS.md madde 48 "Bilinçli Kapsam Sınırları").
 */
/** bkz. GÖREV bölüm 14 (madde 63) - "İrsaliye listesinden GİB'e gönderilen belgeler; Satış ise
 * Giden İrsaliyeler, Satın Alma ise Gelen İrsaliyeler listesinde de gösterilmeye devam
 * etmelidir" - `mode="sent"` bu AYNI bileşeni (tüm state machine/aksiyonlarıyla BİRLİKTE,
 * KOD TEKRARI OLMADAN) yalnızca GİB'e fiilen gönderilmiş (edespatchStatus != NONE) kayıtlara
 * daraltılmış bir görünüm olarak sunar - bkz. EDespatchInboxPage.tsx/EDespatchOutboxPage.tsx.
 *
 * bkz. "SERP Yevmiye Fişi UI Revizyonu..." master prompt bölüm 4 - "e-Dönüşüm / e-Fatura ve
 * e-İrsaliye Aksiyon Butonları": `mode='sent'` görünümünde "Yolda/Alıcı Onayı Bekliyor"
 * durumundaki satırların aksiyonları artık YÖNE göre AYRIŞIR - `direction==='PURCHASE'`
 * ("Gelen İrsaliyeler", biz ALICIYIZ) SADECE [Onayla]/[Reddet]/[Kısmi Onayla] doğrudan satır
 * butonlarını gösterir (e-Fatura Gelen kutusundaki [Onaylandı]/[Reddedildi] deseniyle AYNI);
 * `direction==='SALES'` ("Giden İrsaliyeler", biz GÖNDERENİZ) bu üç butonu HİÇ GÖSTERMEZ -
 * satıcı kendi gönderdiği irsaliyeyi onaylayamaz, yalnızca salt-okunur [Sorgula] (durumu
 * yeniler) kalır. Genel "İrsaliye Listesi" (`mode='all'`) ekranında ise bu ayrım YOKTUR -
 * oradaki [Sorgula] HER ZAMAN "Alıcı Onayı" simülasyon modalını açar (bkz. GÖREV bölüm 3
 * tablosu, satır 5 - genel operasyonel liste ekranı).
 */
export function DeliveryNoteListPage({ direction, mode = 'all' }: { direction: 'SALES' | 'PURCHASE'; mode?: 'all' | 'sent' }) {
  const navigate = useNavigate()
  const [searchParams, setSearchParams] = useSearchParams()
  const despatchNoFilter = searchParams.get('despatch_no')
  const [notes, setNotes] = useState<DeliveryNote[]>([])
  const [parties, setParties] = useState<(Customer | Supplier)[]>([])
  const [error, setError] = useState<string | null>(null)
  // bkz. GÖREV bölüm 5.5 (Coklu Secim Checkbox Entegrasyonu) - artik ozel bir
  // "select" kolonu degil, DataTable'in ortak `selectable`/`isRowSelectable`/
  // `onSelectionChange` API'si kullanilir (bkz. asagidaki DataTable cagrisi).
  const [selectedIds, setSelectedIds] = useState<Set<string | number>>(new Set())
  const [detail, setDetail] = useState<DeliveryNote | null>(null)
  const [printMode, setPrintMode] = useState(false)
  // bkz. bölüm 12 - "Alıcı Onayı" simülasyon modalı (Sorgula / doğrudan Onayla-Reddet-Kısmi Onayla).
  const [respondingNote, setRespondingNote] = useState<DeliveryNote | null>(null)
  const [partialMode, setPartialMode] = useState(false)
  const [partialLines, setPartialLines] = useState<Record<number, { acceptedQuantity: string; reason: string }>>({})
  // bkz. bölüm 13 - "Hatalı/Eksik Listesi" Drawer'ı (700px).
  const [discrepancyNote, setDiscrepancyNote] = useState<DeliveryNote | null>(null)
  // bkz. "SERP Yevmiye Fişi UI Revizyonu..." master prompt bölüm 3 - "GİB'e Gönderiliyor"
  // durumunda [Sorgula]: GİB'in şema/format kontrolü simülasyonu (Başarılı/Hatalı).
  const [submittingNote, setSubmittingNote] = useState<DeliveryNote | null>(null)
  // bkz. aynı bölüm - "Hata Aldı" durumunda [Hata Detayı].
  const [errorDetailNote, setErrorDetailNote] = useState<DeliveryNote | null>(null)

  const partyEndpoint = direction === 'SALES' ? '/api/sales/customers' : '/api/purchases/suppliers'
  const formRoute = direction === 'SALES' ? '/sales/delivery-notes/form' : '/purchases/delivery-notes/form'
  const invoiceFormRoute = direction === 'SALES' ? '/sales/invoices/form' : '/purchases/invoices/form'
  const convertEndpoint = direction === 'SALES' ? '/api/delivery-notes/convert-to-sales-invoice' : '/api/delivery-notes/convert-to-purchase-invoice'
  const invoiceListRoute = direction === 'SALES' ? '/sales/invoices' : '/purchases/invoices'

  const load = () => {
    apiClient.get<DeliveryNote[]>('/api/delivery-notes', { params: { direction } }).then((res) => setNotes(res.data))
  }

  useEffect(() => {
    load()
    setSelectedIds(new Set())
    apiClient.get<(Customer | Supplier)[]>(partyEndpoint).then((res) => setParties(res.data))
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [direction])

  const partyName = (id: number) => parties.find((p) => p.id === id)?.companyName ?? `#${id}`

  const withError = async (action: () => Promise<void>, fallback: string) => {
    setError(null)
    try {
      await action()
      load()
    } catch (err: any) {
      setError(err.response?.data?.message ?? fallback)
    }
  }

  const cancel = (note: DeliveryNote) => {
    if (!window.confirm(`${note.deliveryNoteNumber} numarali irsaliye iptal edilsin mi? Stok otomatik olarak geri alinacak.`)) return
    withError(async () => {
      await apiClient.post(`/api/delivery-notes/${note.id}/cancel`)
    }, 'Irsaliye iptal edilemedi')
  }

  const onDelete = (note: DeliveryNote) => {
    if (!window.confirm(`${note.deliveryNoteNumber} numarali irsaliye silinsin mi?`)) return
    withError(async () => {
      await apiClient.delete(`/api/delivery-notes/${note.id}`)
    }, 'Irsaliye silinemedi')
  }

  // bkz. bölüm 12 - Taslak/Onay Bekliyor/GİB gönderim aksiyonları.
  const onSubmitForApproval = (note: DeliveryNote) =>
    withError(async () => {
      await apiClient.post(`/api/delivery-notes/${note.id}/submit-for-approval`)
    }, 'İrsaliye onaya gönderilemedi')

  const onApproveInternal = (note: DeliveryNote) =>
    withError(async () => {
      await apiClient.post(`/api/delivery-notes/${note.id}/approve`)
    }, 'İrsaliye onaylanamadı')

  const onRejectApprovalInternal = (note: DeliveryNote) => {
    const reason = window.prompt(`${note.deliveryNoteNumber} numaralı irsaliye reddediliyor. Gerekçe giriniz:`)
    if (!reason) return
    withError(async () => {
      await apiClient.post(`/api/delivery-notes/${note.id}/reject-approval`, { reason })
    }, 'İrsaliye reddedilemedi')
  }

  const onSendToGib = (note: DeliveryNote) =>
    withError(async () => {
      await apiClient.post(`/api/delivery-notes/${note.id}/send-to-gib`)
    }, "İrsaliye GİB'e gönderilemedi")

  // bkz. GÖREV bölüm 3 (satır 4) - "GİB'e Gönderiliyor" durumunda [Sorgula]: GİB'in şema/format
  // kontrolü simülasyonu. Genel "İrsaliye Listesi"nde HER ZAMAN bu modal açılır; "sent" modunda
  // (e-Dönüşüm) da AYNI mekanizma kullanılır (bu faz yöne göre AYRIŞMAZ - GİB kontrolü nötr bir
  // devlet sistemi yanıtıdır, e-Fatura'nın Onaylandı/Reddedildi'siyle AYNI ilke).
  const openSubmittingQuery = (note: DeliveryNote) => setSubmittingNote(note)

  const confirmGibSubmission = () => {
    if (!submittingNote) return
    withError(async () => {
      await apiClient.post(`/api/delivery-notes/${submittingNote.id}/confirm-gib-submission`)
      setSubmittingNote(null)
    }, 'GİB gönderim sorgusu işlenemedi')
  }

  const rejectGibSubmission = () => {
    if (!submittingNote) return
    const message = window.prompt('GİB şema/format hatası mesajını girin:', 'Zorunlu alan eksik (simülasyon)')
    if (!message) return
    withError(async () => {
      await apiClient.post(`/api/delivery-notes/${submittingNote.id}/reject-gib-submission`, { message })
      setSubmittingNote(null)
    }, 'GİB gönderim sorgusu işlenemedi')
  }

  // bkz. bölüm 12 - "Sorgula": Alıcı Onayı yanıtı simülasyonu (Kabul/Kısmi Kabul/Red).
  const openRespond = (note: DeliveryNote) => {
    setRespondingNote(note)
    setPartialMode(false)
    const lines: Record<number, { acceptedQuantity: string; reason: string }> = {}
    note.items.forEach((it) => {
      if (it.id != null) lines[it.id] = { acceptedQuantity: String(it.quantity), reason: '' }
    })
    setPartialLines(lines)
  }

  // bkz. GÖREV bölüm 4 - "Gelen İrsaliye Tablosu (Alıcı Onay Ekranı)": [Kısmi Onayla] doğrudan
  // Kısmi Kabul moduyla açılır (Sorgula'yı atlar).
  const openRespondPartial = (note: DeliveryNote) => {
    openRespond(note)
    setPartialMode(true)
  }

  const respondAccepted = () => {
    if (!respondingNote) return
    withError(async () => {
      await apiClient.post(`/api/delivery-notes/${respondingNote.id}/respond`, { result: 'ACCEPTED' })
      setRespondingNote(null)
    }, 'Yanıt işlenemedi')
  }

  const respondRejected = () => {
    if (!respondingNote) return
    if (!window.confirm('Mal geri dönüyor - çıkışı yapılmış stok Karantina stoğuna aktarılacaktır. Onaylıyor musunuz?')) return
    withError(async () => {
      await apiClient.post(`/api/delivery-notes/${respondingNote.id}/respond`, { result: 'REJECTED' })
      setRespondingNote(null)
    }, 'Yanıt işlenemedi')
  }

  // bkz. GÖREV bölüm 4 - "Gelen İrsaliye Tablosu"nda doğrudan [Onayla]/[Reddet]: Sorgula
  // adımını/modalını hiç AÇMADAN doğrudan işler (e-Fatura Gelen kutusundaki [Onaylandı]/
  // [Reddedildi] doğrudan-satır-butonu deseniyle AYNI).
  const respondAcceptedFor = (note: DeliveryNote) =>
    withError(async () => {
      await apiClient.post(`/api/delivery-notes/${note.id}/respond`, { result: 'ACCEPTED' })
    }, 'Yanıt işlenemedi')

  const respondRejectedFor = (note: DeliveryNote) => {
    if (!window.confirm('Mal geri dönüyor - çıkışı yapılmış stok Karantina stoğuna aktarılacaktır. Onaylıyor musunuz?')) return
    withError(async () => {
      await apiClient.post(`/api/delivery-notes/${note.id}/respond`, { result: 'REJECTED' })
    }, 'Yanıt işlenemedi')
  }

  // bkz. GÖREV bölüm 4 - "Miktar Sınır Guard'ı": Kabul Edilen Miktar, Giden Miktarı KESİNLİKLE
  // aşamaz; aşan satırlar burada tespit edilip input'ları kırmızıya döner VE gönderim engellenir
  // (backend'de {@link DeliveryNoteService#respondPartiallyAccepted} zaten AYNI kısıtı tekrar
  // zorlar - çift katmanlı guard).
  const partialLineInvalid = (it: { id?: number; quantity: number }) => {
    if (it.id == null) return false
    const accepted = Number(partialLines[it.id]?.acceptedQuantity ?? it.quantity)
    return Number.isNaN(accepted) || accepted < 0 || accepted > it.quantity
  }
  const hasInvalidPartialLine = respondingNote ? respondingNote.items.some((it) => partialLineInvalid(it)) : false

  const respondPartiallyAccepted = () => {
    if (!respondingNote || hasInvalidPartialLine) return
    const lines = respondingNote.items
      .filter((it) => it.id != null)
      .map((it) => ({
        itemId: it.id,
        acceptedQuantity: Number(partialLines[it.id!]?.acceptedQuantity ?? it.quantity),
        reason: partialLines[it.id!]?.reason || undefined,
      }))
    withError(async () => {
      await apiClient.post(`/api/delivery-notes/${respondingNote.id}/respond`, { result: 'PARTIALLY_ACCEPTED', lines })
      setRespondingNote(null)
    }, 'Yanıt işlenemedi')
  }

  // bkz. bölüm 12 - "Reddedildi/Mal Geri Dönüyor" -> "Yeni İrsaliye Oluştur". Bilinçli kapsam
  // sınırı: alan-bazlı prefill (Fatura/Faturalaştır'daki `location.state` deseninin AYNISI)
  // bu görevde eklenmedi - kullanıcı boş bir forma yönlendirilir (irsaliye formu zaten Cari/
  // Depo/Ürün alanlarını hızlıca doldurmaya uygun tek sayfalık kısa bir formdur).
  const onNewFromRejected = () => navigate(formRoute)

  // bkz. "SERP Yevmiye Fişi UI Revizyonu..." master prompt bölüm 3 (satır 9) - "Hata Aldı" ->
  // "Kopyala / Yeni Taslak". Bilinçli kapsam sınırı: "Yeni İrsaliye Oluştur" (REDDEDİLDİ) ile
  // AYNI basitleştirme - alan-bazlı prefill EKLENMEDİ, kullanıcı boş bir forma yönlendirilir.
  const onCopyFromError = () => navigate(formRoute)

  /** bkz. GÖREV bölüm 3 (madde 48) - "📄 Faturalaştır": client-side pre-fill akışı (üstteki dosya
   * yorumuna bkz.) - AYNI cari/depo/kalemlerle önceden doldurulmuş bir Fatura formuna yönlendirir. */
  const onFaturalastir = (note: DeliveryNote) => {
    const prefillInvoice: Partial<Invoice & PurchaseInvoice> = {
      customerId: direction === 'SALES' ? note.partyId : undefined,
      supplierId: direction === 'PURCHASE' ? note.partyId : undefined,
      warehouseId: note.warehouseId,
      invoiceDate: todayLocalDate(),
      paymentType: 'CREDIT',
      source: note.source as any,
      waybillNumber: note.deliveryNoteNumber,
      waybillDate: note.deliveryDate,
      sourceDeliveryNoteIds: [note.id!],
      // bkz. bölüm 12 "Miktar Geçiş Kuralı" - Kısmi Kabul edilmiş bir irsaliyede satır miktarı
      // "Giden Miktar - Eksik Miktar" (acceptedQuantity) olarak otomatik netleştirilir; Tam
      // Kabul/normal akışta acceptedQuantity boş olduğundan orijinal miktar KORUNUR.
      items: note.items.map((it) => ({
        productId: it.productId,
        quantity: it.acceptedQuantity ?? it.quantity,
        unitPrice: it.unitPrice ?? 0,
        vatRate: 20,
        unitMultiplier: it.unitMultiplier ?? 1,
        isSecondaryUnit: it.isSecondaryUnit ?? false,
      })),
    }
    navigate(invoiceFormRoute, { state: { prefillInvoice } })
  }

  const openDetail = (note: DeliveryNote) => setDetail(note)
  const onPrint = (note: DeliveryNote) => {
    setDetail(note)
    setPrintMode(true)
  }
  useEffect(() => {
    if (detail && printMode) {
      const timer = setTimeout(() => {
        window.print()
        setPrintMode(false)
      }, 200)
      return () => clearTimeout(timer)
    }
  }, [detail, printMode])

  const openNotes = notes.filter((n) => n.status === 'OPEN')
  const selectedNotes = openNotes.filter((n) => n.id != null && selectedIds.has(n.id))
  // bkz. yorum yukarida - coklu birlestirme yalnizca AYNI cariye ait secimlerde anlamlidir
  // (backend de bunu DeliveryNoteToInvoiceService'te tekrar dogrular).
  const canMerge = selectedNotes.length >= 2 && new Set(selectedNotes.map((n) => n.partyId)).size === 1

  const mergeSelected = () =>
    withError(async () => {
      await apiClient.post(convertEndpoint, {
        deliveryNoteIds: [...selectedIds],
        invoiceDate: todayLocalDate(),
      })
      setSelectedIds(new Set())
      navigate(invoiceListRoute)
    }, 'Secilen irsaliyeler birlestirilemedi')

  const columns: ColumnDef<DeliveryNote>[] = useMemo(
    () => [
      { key: 'deliveryNoteNumber', header: 'Irsaliye No', accessor: (n) => n.deliveryNoteNumber, filterType: 'text' },
      { key: 'party', header: 'Cari', accessor: (n) => partyName(n.partyId), filterType: 'text' },
      { key: 'deliveryDate', header: 'Tarih', accessor: (n) => n.deliveryDate, filterType: 'text' },
      { key: 'actualShipDate', header: 'Fiili Sevk', accessor: (n) => n.actualShipDate ?? '-', filterType: 'text' },
      { key: 'vehiclePlate', header: 'Arac Plakasi', accessor: (n) => n.vehiclePlate ?? '-', filterType: 'text' },
      {
        key: 'status',
        header: 'Durum',
        accessor: (n) => DESPATCH_STATE_LABELS[classifyDespatch(n)],
        filterType: 'enum',
        enumOptions: Object.values(DESPATCH_STATE_LABELS),
        render: (n) => <span className={`status-badge ${DESPATCH_STATE_BADGE_CLASS[classifyDespatch(n)]}`}>{DESPATCH_STATE_LABELS[classifyDespatch(n)]}</span>,
      },
    ],
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [parties],
  )

  // bkz. sınıf yorumu - "sent" modu yalnızca GİB'e fiilen gönderilmiş (edespatchStatus != NONE)
  // kayıtları gösterir (bkz. EInvoiceOutboxPage.tsx'teki AYNI `!= 'NONE'` filtresi).
  const sentNotes = notes.filter((n) => n.edespatchStatus && n.edespatchStatus !== 'NONE')
  const baseRows = mode === 'sent' ? sentNotes : notes
  // bkz. sınıf yorumu bölüm 4 - "Gelen İrsaliye Tablosu (Alıcı Onay Ekranı)" yalnızca
  // `mode='sent' && direction==='PURCHASE'` iken doğrudan Onayla/Reddet/Kısmi Onayla gösterir.
  const isInboundApprovalScreen = mode === 'sent' && direction === 'PURCHASE'
  const isOutboundReadOnlyScreen = mode === 'sent' && direction === 'SALES'

  return (
    <div>
      <PageHeader
        breadcrumb={
          mode === 'sent'
            ? ['E-Dönüşüm', 'e-İrsaliye', direction === 'SALES' ? 'Giden İrsaliyeler' : 'Gelen İrsaliyeler']
            : [direction === 'SALES' ? 'Satis Yonetimi' : 'Satin Alma Yonetimi', 'Islemler', 'Irsaliye Listesi']
        }
        title={mode === 'sent' ? (direction === 'SALES' ? 'Giden İrsaliyeler' : 'Gelen İrsaliyeler') : `Irsaliye Listesi ${direction === 'SALES' ? '(Satis)' : '(Satin Alma)'}`}
        badge={
          mode === 'sent'
            ? { icon: Truck, text: `${sentNotes.filter((n) => n.edespatchStatus === 'PARTIALLY_ACCEPTED').length} Kısmi Onaylı / ${sentNotes.length} Toplam` }
            : { icon: Truck, text: `${notes.filter((n) => n.status === 'OPEN').length} Acik / ${notes.length} Toplam` }
        }
        actions={
          mode === 'sent' ? undefined : (
            <div style={{ display: 'flex', gap: '0.5rem' }}>
              {canMerge && (
                <button type="button" className="btn btn-secondary" onClick={mergeSelected}>
                  Secilenleri Birlestirerek Faturalastir ({selectedNotes.length})
                </button>
              )}
              <button type="button" className="btn btn-primary" onClick={() => navigate(formRoute)}>
                + Irsaliye Olustur
              </button>
            </div>
          )
        }
      />
      {error && <p className="form-error">{error}</p>}
      {despatchNoFilter && (
        <p className="form-hint">
          "{despatchNoFilter}" ile filtreleniyor.{' '}
          <button
            type="button"
            className="btn btn-secondary btn-sm"
            onClick={() => {
              searchParams.delete('despatch_no')
              setSearchParams(searchParams)
            }}
          >
            Filtreyi Kaldır
          </button>
        </p>
      )}
      <DataTable
        rows={despatchNoFilter ? baseRows.filter((n) => n.deliveryNoteNumber === despatchNoFilter) : baseRows}
        columns={columns}
        getRowId={(n) => n.id!}
        searchPlaceholder="Irsaliye ara..."
        actionsWidth="230px"
        selectable={mode !== 'sent'}
        isRowSelectable={(n) => n.status === 'OPEN'}
        onSelectionChange={setSelectedIds}
        renderRowActions={(n) => {
          // bkz. GÖREV bölüm 3/5.B (madde 48) - dropdown ActionsMenu TAMAMEN kaldırıldı,
          // yerine icon+tooltip dogrudan butonlar geldi.
          // bkz. "SERP Yevmiye Fişi UI Revizyonu..." master prompt bölüm 3 - bu render artık
          // GÖREV'in 9 satırlık tablosunu BİREBİR kilitler: her durumda YALNIZCA o satırda
          // listelenen aksiyonlar görünür (+ Detay - tabloda hiç geçmeyen, veri değiştirmeyen
          // evrensel bir görüntüleme yardımcı aksiyonu, bilinçli olarak istisna tutulur).
          const state = classifyDespatch(n)
          const isOpen = n.status === 'OPEN'
          // bkz. sınıf yorumu bölüm 4 - "Gelen İrsaliye Tablosu"nda "Yolda/Alıcı Onayı Bekliyor"
          // satırı doğrudan Onayla/Reddet/Kısmi Onayla gösterir (Sorgula adımını ATLAR).
          const showDirectApprovalButtons = isInboundApprovalScreen && state === 'GIB_BEKLENIYOR'
          return (
            <div style={{ display: 'flex', gap: '0.15rem', justifyContent: 'flex-end', flexWrap: 'wrap' }}>
              <button type="button" title="Detay" onClick={() => openDetail(n)}>
                <Eye size={16} />
              </button>
              {/* 1. Taslak: Onaya Gönder, Düzenle, Sil (Yazdır/GİB'e Gönder/İptal Et YOK). */}
              {state === 'TASLAK' && (
                <button type="button" title="Onaya Gönder" onClick={() => onSubmitForApproval(n)}>
                  <Send size={16} />
                </button>
              )}
              {/* 2. Onay Bekliyor: Onayla/Kesinleştir, Reddet. */}
              {state === 'ONAY_BEKLIYOR' && (
                <>
                  <button type="button" title="Onayla / Kesinleştir" onClick={() => onApproveInternal(n)}>
                    <CheckCircle2 size={16} />
                  </button>
                  <button type="button" title="Reddet" onClick={() => onRejectApprovalInternal(n)}>
                    <XCircle size={16} />
                  </button>
                </>
              )}
              {/* 3. Gönderime Hazır: GİB'e Gönder (Yolu Başlat). */}
              {state === 'GONDERIME_HAZIR' && (
                <button type="button" title="GİB'e Gönder (Yolu Başlat)" onClick={() => onSendToGib(n)}>
                  <QrCode size={16} />
                </button>
              )}
              {/* 4. GİB'e Gönderiliyor: Sorgula (GİB şema/format kontrolü simülasyonu). */}
              {state === 'GIB_GONDERILIYOR' && (
                <button type="button" title="Sorgula (GİB Kontrolü)" onClick={() => openSubmittingQuery(n)}>
                  <Search size={16} />
                </button>
              )}
              {/* 5. Yolda/Alıcı Onayı Bekliyor. */}
              {state === 'GIB_BEKLENIYOR' && !showDirectApprovalButtons && !isOutboundReadOnlyScreen && (
                <button type="button" title="Sorgula" onClick={() => openRespond(n)}>
                  <Search size={16} />
                </button>
              )}
              {state === 'GIB_BEKLENIYOR' && isOutboundReadOnlyScreen && (
                <button type="button" title="Sorgula (Durumu Yenile - satıcı onay veremez)" onClick={() => load()}>
                  <Search size={16} />
                </button>
              )}
              {showDirectApprovalButtons && (
                <>
                  <button type="button" title="Onayla" onClick={() => respondAcceptedFor(n)}>
                    <CheckCircle2 size={16} />
                  </button>
                  <button type="button" title="Reddet" onClick={() => respondRejectedFor(n)}>
                    <XCircle size={16} />
                  </button>
                  <button type="button" title="Kısmi Onayla" onClick={() => openRespondPartial(n)}>
                    <SplitSquareHorizontal size={16} />
                  </button>
                </>
              )}
              {/* 6. Başarıyla Tamamlandı: Faturalaştır, Karekod/PDF İndir. */}
              {state === 'TAMAMLANDI' && (
                <>
                  <button type="button" title="Faturalaştır" onClick={() => onFaturalastir(n)}>
                    <FileOutput size={16} />
                  </button>
                  <button type="button" title="Karekod / PDF İndir" onClick={() => onPrint(n)}>
                    <QrCode size={16} />
                  </button>
                </>
              )}
              {/* 7. Kısmi Kabul Edildi: Hatalı/Eksik Listesini Gör, Faturalaştır (Kabul Edilenler). */}
              {state === 'KISMI_KABUL' && (
                <>
                  <button type="button" title="Hatalı/Eksik Listesini Gör" onClick={() => setDiscrepancyNote(n)}>
                    <ListChecks size={16} />
                  </button>
                  <button type="button" title="Faturalaştır (Kabul Edilenler)" onClick={() => onFaturalastir(n)}>
                    <FileOutput size={16} />
                  </button>
                </>
              )}
              {/* 8. Reddedildi/Mal Geri Dönüyor: Yeni İrsaliye Oluştur. */}
              {state === 'REDDEDILDI' && (
                <button type="button" title="Yeni İrsaliye Oluştur" onClick={onNewFromRejected}>
                  <Plus size={16} />
                </button>
              )}
              {/* 9. Hata Aldı: Hata Detayı, Kopyala/Yeni Taslak. */}
              {state === 'HATA_ALDI' && (
                <>
                  <button type="button" title="Hata Detayı" onClick={() => setErrorDetailNote(n)}>
                    <AlertOctagon size={16} />
                  </button>
                  <button type="button" title="Kopyala / Yeni Taslak" onClick={onCopyFromError}>
                    <Copy size={16} />
                  </button>
                </>
              )}
              {/* Baseline (Taslak DIŞINDA tüm durumlarda): Yazdır. */}
              {canPrint(state) && (
                <button type="button" title="Yazdır / PDF" onClick={() => onPrint(n)}>
                  <Printer size={16} />
                </button>
              )}
              {/* Baseline: İptal Et (yalnızca sonuçlanmamış - 2/3/4/5 - durumlarda). */}
              {canCancelDespatch(state) && (
                <button type="button" title="İptal Et" onClick={() => cancel(n)}>
                  <XCircle size={16} />
                </button>
              )}
              {isOpen && state === 'TASLAK' && (
                <button type="button" title="Düzenle" onClick={() => navigate(`${formRoute}?editId=${n.id}`)}>
                  <Pencil size={16} />
                </button>
              )}
              {isOpen && state === 'TASLAK' && (
                <button type="button" title="Sil" onClick={() => onDelete(n)}>
                  <Trash2 size={16} />
                </button>
              )}
            </div>
          )
        }}
      />
      {detail && (
        <Modal title={`Irsaliye Detayi - ${detail.deliveryNoteNumber}`} onClose={() => setDetail(null)} wide>
          <div>
            <div className="form-grid-2">
              <div>
                <strong>Cari:</strong> {partyName(detail.partyId)}
              </div>
              <div>
                <strong>Duzenleme Tarihi:</strong> {detail.deliveryDate}
              </div>
              <div>
                <strong>Fiili Sevk Tarihi/Saati:</strong> {detail.actualShipDate ?? '-'}
              </div>
              <div>
                <strong>Çıkış Deposu:</strong> {detail.warehouseName ?? '-'}
              </div>
              <div>
                <strong>Şoför Adı Soyadı:</strong> {detail.driverName ?? '-'}
              </div>
              <div>
                <strong>Arac Plakasi:</strong> {detail.vehiclePlate ?? '-'}
              </div>
              <div>
                <strong>Tasiyici VKN/TCKN:</strong> {detail.carrierTaxNumber ?? '-'}
              </div>
              <div style={{ gridColumn: '1 / -1' }}>
                <strong>Sevk / Teslimat Adresi:</strong> {detail.shippingAddressText ?? '-'}
              </div>
              <div>
                <strong>Durum:</strong> {detail.status === 'INVOICED' ? 'Faturalastirildi' : detail.status === 'CANCELLED' ? 'Iptal' : 'Acik'}
              </div>
              {detail.status === 'INVOICED' && detail.linkedInvoiceNumber && (
                <div>
                  <strong>Fatura No:</strong>{' '}
                  <a
                    href={invoiceListRoute}
                    onClick={(e) => {
                      e.preventDefault()
                      navigate(invoiceListRoute)
                    }}
                  >
                    {detail.linkedInvoiceNumber}
                  </a>{' '}
                  <button type="button" className="btn btn-secondary btn-sm" onClick={() => navigate(invoiceListRoute)}>
                    Faturaya Git
                  </button>
                </div>
              )}
            </div>
            <table className="items-table" style={{ marginTop: '1rem' }}>
              <thead>
                <tr>
                  <th>Stok Kodu</th>
                  <th>Urun Adi</th>
                  <th>Miktar</th>
                  <th>Birim</th>
                  <th>Birim Fiyat</th>
                  <th>Aciklama</th>
                </tr>
              </thead>
              <tbody>
                {detail.items.map((item, idx) => (
                  <tr key={idx}>
                    <td>{item.stockCode ?? '-'}</td>
                    <td>{item.productName ?? `#${item.productId}`}</td>
                    <td>{item.quantity}</td>
                    <td>{item.unit ?? '-'}</td>
                    <td>{item.unitPrice ?? '-'}</td>
                    <td>{item.notes ?? '-'}</td>
                  </tr>
                ))}
              </tbody>
              <tfoot>
                <tr>
                  <td colSpan={2} style={{ fontWeight: 700, textAlign: 'right' }}>
                    Genel Miktar Toplamı
                  </td>
                  <td style={{ fontWeight: 700 }}>{detail.items.reduce((sum, it) => sum + (it.quantity ?? 0), 0)}</td>
                  <td colSpan={3}></td>
                </tr>
              </tfoot>
            </table>
          </div>
        </Modal>
      )}

      {/* bkz. GÖREV bölüm 12 - "Sorgula": Alıcı Onayı yanıtı simülasyonu. */}
      {respondingNote && (
        <Modal title={`Alıcı Onayı - ${respondingNote.deliveryNoteNumber}`} onClose={() => setRespondingNote(null)}>
          {!partialMode ? (
            <div>
              <p className="form-hint">Alıcının bu irsaliyeye verdiği yanıtı simüle edin.</p>
              <div className="card-actions" style={{ flexWrap: 'wrap' }}>
                <button type="button" className="btn btn-primary" onClick={respondAccepted}>
                  <CheckCircle2 size={14} /> Tam Kabul
                </button>
                <button type="button" className="btn btn-secondary" onClick={() => setPartialMode(true)}>
                  <SplitSquareHorizontal size={14} /> Kısmi Kabul
                </button>
                <button type="button" className="btn btn-danger" onClick={respondRejected}>
                  <XCircle size={14} /> Red (Mal Geri Dönüyor)
                </button>
              </div>
            </div>
          ) : (
            <div>
              <p className="form-hint">Her satır için alıcının GERÇEKTEN kabul ettiği miktarı girin; kalan otomatik olarak eksik/hasarlı sayılır.</p>
              <table className="items-table">
                <thead>
                  <tr>
                    <th>Ürün</th>
                    <th>Giden Miktar</th>
                    <th>Kabul Edilen Miktar</th>
                    <th>Eksik Gerekçesi</th>
                  </tr>
                </thead>
                <tbody>
                  {respondingNote.items.map((it) => {
                    if (it.id == null) return null
                    const invalid = partialLineInvalid(it)
                    return (
                      <tr key={it.id}>
                        <td>{it.productName ?? `#${it.productId}`}</td>
                        <td>{it.quantity}</td>
                        <td>
                          {/* bkz. GÖREV bölüm 4 - "Miktar Sınır Guard'ı": Giden Miktar'ı aşan
                              girişler KIRMIZI çerçeveyle işaretlenir VE gönderim engellenir. */}
                          <input
                            type="number"
                            min={0}
                            max={it.quantity}
                            step="0.001"
                            value={partialLines[it.id]?.acceptedQuantity ?? String(it.quantity)}
                            onChange={(e) => setPartialLines((prev) => ({ ...prev, [it.id!]: { ...prev[it.id!], acceptedQuantity: e.target.value } }))}
                            style={invalid ? { borderColor: 'var(--color-danger)', boxShadow: '0 0 0 2px var(--color-danger-bg-soft)' } : undefined}
                            title={invalid ? 'Kabul edilen miktar giden miktarı aşamaz' : undefined}
                          />
                          {invalid && <div className="form-error" style={{ fontSize: '0.75rem' }}>Giden miktarı aşamaz</div>}
                        </td>
                        <td>
                          <input
                            value={partialLines[it.id]?.reason ?? ''}
                            placeholder="örn. kırık/eksik"
                            onChange={(e) => setPartialLines((prev) => ({ ...prev, [it.id!]: { ...prev[it.id!], reason: e.target.value } }))}
                          />
                        </td>
                      </tr>
                    )
                  })}
                </tbody>
              </table>
              <div className="card-actions">
                <button type="button" className="btn btn-primary" disabled={hasInvalidPartialLine} onClick={respondPartiallyAccepted}>
                  Kısmi Kabulü Onayla
                </button>
                <button type="button" className="btn btn-secondary" onClick={() => setPartialMode(false)}>
                  Geri
                </button>
              </div>
            </div>
          )}
        </Modal>
      )}

      {/* bkz. GÖREV bölüm 13 - "Hatalı/Eksik Listesi" - sağdan açılan 700px Drawer. */}
      {discrepancyNote && (
        <Drawer width="700px" title={`Hatalı/Eksik Listesi - ${discrepancyNote.deliveryNoteNumber}`} onClose={() => setDiscrepancyNote(null)}>
          <p className="form-hint">
            <AlertTriangle size={14} style={{ verticalAlign: 'text-bottom' }} /> Teslim alınmayan, kırık veya eksik ürünler ve alıcının girdiği açıklama nedenleri.
          </p>
          <div className="table-scroll-x">
            <table className="items-table">
              <thead>
                <tr>
                  <th>Stok Kodu</th>
                  <th>Ürün Adı</th>
                  <th>Giden Miktar</th>
                  <th>Kabul Edilen</th>
                  <th>Eksik/Kırık Miktar</th>
                  <th>Açıklama / Neden</th>
                </tr>
              </thead>
              <tbody>
                {discrepancyNote.items
                  .filter((it) => (it.rejectedQuantity ?? 0) > 0)
                  .map((it, idx) => (
                    <tr key={idx}>
                      <td>{it.stockCode ?? '-'}</td>
                      <td>{it.productName ?? `#${it.productId}`}</td>
                      <td>{it.quantity}</td>
                      <td>{it.acceptedQuantity ?? '-'}</td>
                      <td style={{ color: 'var(--color-danger)', fontWeight: 700 }}>{it.rejectedQuantity}</td>
                      <td>{it.rejectionReason ?? '-'}</td>
                    </tr>
                  ))}
              </tbody>
            </table>
          </div>
        </Drawer>
      )}

      {/* bkz. "SERP Yevmiye Fişi UI Revizyonu..." master prompt bölüm 3 (satır 4) - "GİB'e
          Gönderiliyor" durumunda [Sorgula]: GİB'in şema/format kontrolü simülasyonu. */}
      {submittingNote && (
        <Modal title={`GİB Gönderim Sorgusu - ${submittingNote.deliveryNoteNumber}`} onClose={() => setSubmittingNote(null)}>
          <p className="form-hint">GİB'in bu irsaliyenin şema/format kontrolüne verdiği yanıtı simüle edin.</p>
          <div className="card-actions" style={{ flexWrap: 'wrap' }}>
            <button type="button" className="btn btn-primary" onClick={confirmGibSubmission}>
              <CheckCircle2 size={14} /> GİB Kabul Etti (Alıcıya İletiliyor)
            </button>
            <button type="button" className="btn btn-danger" onClick={rejectGibSubmission}>
              <XCircle size={14} /> GİB Reddetti (Şema Hatası)
            </button>
          </div>
        </Modal>
      )}

      {/* bkz. aynı bölüm (satır 9) - "Hata Aldı" durumunda [Hata Detayı]. */}
      {errorDetailNote && (
        <Modal title={`Hata Detayı - ${errorDetailNote.deliveryNoteNumber}`} onClose={() => setErrorDetailNote(null)}>
          <p>
            <AlertOctagon size={16} style={{ verticalAlign: 'text-bottom', color: 'var(--color-danger)' }} /> GİB bu irsaliyeyi bir şema/format hatasıyla
            reddetti:
          </p>
          <p className="form-error">{errorDetailNote.gibErrorMessage ?? 'GİB şema/format hatası (detay yok)'}</p>
          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={() => setErrorDetailNote(null)}>
              Kapat
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}
