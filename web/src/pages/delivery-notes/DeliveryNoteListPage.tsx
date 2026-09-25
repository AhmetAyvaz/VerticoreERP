import { confirmDialog, alertDialog, promptDialog } from '../../components/ConfirmDialog'
import { useEffect, useMemo, useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import { useNotification } from '../../layout/NotificationContext'
import type { Customer, DeliveryNote, Invoice, PurchaseInvoice, Supplier } from '../../api/types'
import { AlertTriangle, CalendarRange, CheckCircle2, ChevronDown, FileOutput, FileScan, Link2, ListChecks, Loader2, Pencil, Plus, Search, Send, Trash2, Truck, XCircle } from 'lucide-react'
import type { CompanyProfile, Product } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Drawer } from '../../components/Drawer'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { ProgressBadge } from '../../components/ProgressBadge'
import { RelatedDocsCell, RelatedDocumentsDrawer } from '../../components/RelatedDocumentsDrawer'
import { todayLocalDate } from '../../utils/date'
import { BulkDeliveryNoteActionsBar } from './BulkDeliveryNoteActionsBar'
import { EDespatchOfficialTemplate } from './EDespatchOfficialTemplate'
import { EDocumentViewerModal } from '../../components/EDocumentViewerModal'
import { PeriodEndBulkInvoiceDrawer } from '../sales/PeriodEndBulkInvoiceDrawer'
import { IfPageAction } from '../../components/PermissionGuard'

/**
 * bkz. "e-İRSALİYE KESİN STATE MACHINE VE DURUM BAZLI İŞ AKIŞI REFACTORING" master prompt
 * bölüm 1/2 - TEK ve MERKEZİ e-İrsaliye state machine'i. `status` (OPEN/INVOICED/CANCELLED,
 * "faturalaştırıldı mı/iptal mi" ekseni) İLE KARIŞTIRILMASIN; backend'in `state` alanı
 * (TASLAK/ONAY_BEKLIYOR/GONDERIME_HAZIR/YOLDA_ALICI_ONAYI_BEKLENIYOR/KABUL_EDILDI/
 * KISMI_KABUL/REDDEDILDI - AYNEN bu 7 değer) DOĞRUDAN kullanılır; eskiden bu iki ayrı alanla
 * (approvalStatus+edespatchStatus, bkz. madde 63/64) temsil ediliyordu, artık TEKTİR.
 *
 * <p><b>Kritik Mimari Kural (Satış/Satın Alma ayrımı YOK):</b> her iki yön de BİREBİR aynı
 * state machine'i takip eder; yön yalnızca GİB'e fiilen gönderilmiş kayıtların E-Dönüşüm
 * menüsünde Giden/Gelen e-İrsaliye olarak FİLTRELENMESİNİ belirler (bkz. `sentNotes`, mevcut
 * `mode='sent'` prop'u - DEĞİŞMEDİ).
 *
 * <p><b>Sorgula UX Kuralı (Strict Async &amp; Click Guard):</b> Modal/Popup/Navigate KESİNLİKLE
 * YOK; tıklanınca buton `sorgulaLoadingIds`e eklenip ANINDA (senkron, await'ten ÖNCE) disabled+
 * spinner olur - bu hem gerçek double-click'i hem de state machine guard'ının (backend'de
 * `sorgula()` yalnızca YOLDA_ALICI_ONAYI_BEKLENIYOR'dan çalışır) TETİKLENMESİNİ önler. Backend
 * TEK bir çağrıda rastgele ağırlıklı bir simülasyonla (bkz. DeliveryNoteService#sorgula)
 * sonucu (Kabul/Kısmi Kabul/Red) kendisi belirler - kullanıcı HİÇBİR seçim YAPMAZ.
 */
/** bkz. "FATURA & İRSALİYE STATÜ SADELEŞTİRMESİ, TABLO SÜTUN REFACTORING, CARİ DETAY VE İADE
 * EKRANLARI TEMİZLİĞİ" master prompt bölüm 1 - eski 7 değerli e-İrsaliye state machine'i
 * (bkz. DeliveryNoteState.java) ORTAK 5 statüye (TASLAK/GONDERIME_HAZIR/KESINLESTI/
 * HATA_ALINDI/REDDEDILDI) sadeleşti; bu tip, backend'in gerçek (DB'de saklanan) enum'uyla
 * BİREBİR eşleşir (eski 7-değerli sürümün AKSİNE - o yalnızca DERIVE edilmiş bir UI etiketiydi,
 * bu artık `note.state`in KENDİSİDİR). `FATURALASTIRILDI`/`IPTAL` backend'in AYRI, ortogonal
 * `status` (OPEN/INVOICED/CANCELLED) alanından türetilmeye devam eder - DEĞİŞMEDİ. */
// bkz. kullanıcının E-Dönüşüm master promptu bölüm 3 - İrsaliye Statü Haritası BİREBİR; bu tip
// backend'in gerçek (DB'de saklanan) DeliveryNoteState enum'uyla BİREBİR eşleşir.
// `FATURALASTIRILDI`/`IPTAL` backend'in AYRI, ortogonal `status` (OPEN/INVOICED/CANCELLED)
// alanından türetilmeye devam eder - DEĞİŞMEDİ.
type DespatchUiState = 'TASLAK' | 'KAYDEDILDI' | 'ONAYLANDI' | 'HATA_ALINDI' | 'GIB_ONAYLANDI' | 'KISMI_ONAYLANDI' | 'GIB_REDDEDILDI' | 'FATURALASTIRILDI' | 'IPTAL'

function classifyDespatch(note: DeliveryNote): DespatchUiState {
  if (note.status === 'CANCELLED') return 'IPTAL'
  if (note.status === 'INVOICED') return 'FATURALASTIRILDI'
  return (note.state as DespatchUiState) ?? 'TASLAK'
}

const DESPATCH_STATE_LABELS: Record<DespatchUiState, string> = {
  TASLAK: 'Taslak',
  KAYDEDILDI: 'Kaydedildi',
  ONAYLANDI: 'Onaylandı',
  HATA_ALINDI: 'Hata Alındı',
  GIB_ONAYLANDI: 'GİB Onayladı',
  KISMI_ONAYLANDI: 'Kısmi Onaylandı',
  GIB_REDDEDILDI: 'GİB Reddetti',
  FATURALASTIRILDI: 'Faturalaştırıldı',
  IPTAL: 'İptal Edildi',
}
const DESPATCH_STATE_BADGE_CLASS: Record<DespatchUiState, string> = {
  TASLAK: 'status-draft',
  KAYDEDILDI: 'status-default',
  // bkz. GÖREV bölüm 1 "Frontend Canlı Statü Animasyonu" - ONAYLANDI'dayken yumuşak bir
  // pulse/blink efekti (bkz. index.css `.status-pulse`).
  ONAYLANDI: 'status-default status-pulse',
  HATA_ALINDI: 'status-cancelled',
  GIB_ONAYLANDI: 'status-approved',
  KISMI_ONAYLANDI: 'status-approved',
  GIB_REDDEDILDI: 'status-cancelled',
  FATURALASTIRILDI: 'status-approved',
  IPTAL: 'status-cancelled',
}

/** bkz. GÖREV bölüm 3 "Frontend Action Matrix" - İptal Et yalnızca HENÜZ sonuçlanmamış
 * (Kaydedildi/Onaylandı/Hata Alındı) durumlarda anlamlıdır. */
function canCancelDespatch(state: DespatchUiState): boolean {
  return state === 'KAYDEDILDI' || state === 'ONAYLANDI' || state === 'HATA_ALINDI'
}

/**
 * bkz. serp-spec.md SS1.8 (Satis) / SS2.7 (Satin Alma) - Irsaliye Listesi, PROGRESS.md
 * madde 39 - Akilli Islemler menusu (3 kademeli) + coklu secim ile "Secilenleri
 * Birlestirerek Faturalastir". Coklu birlestirme HALEN eski (server-side, dogrudan
 * kaydeden) `POST /api/delivery-notes/convert-to-*-invoice` uc noktasini kullanir
 * (bkz. DeliveryNoteToInvoiceService) - GÖREV bölüm 3 (madde 48) yalnizca TEKIL
 * "📄 Faturalaştır" aksiyonunun davranışını DEĞİŞTİRDİ: artık sunucuda dogrudan
 * fatura oluşturmuyor, bunun yerine Fatura formuna ÖNCEDEN DOLDURULMUŞ (ama henüz
 * kaydedilmemiş) state ile yönlendiriyor.
 *
 * bkz. GÖREV bölüm 14 (madde 63) - "İrsaliye listesinden GİB'e gönderilen belgeler; Satış ise
 * Giden İrsaliyeler, Satın Alma ise Gelen İrsaliyeler listesinde de gösterilmeye devam
 * etmelidir" - `mode="sent"` bu AYNI bileşeni yalnızca GİB'e fiilen gönderilmiş kayıtlara
 * daraltılmış bir görünüm olarak sunar (bkz. EDespatchInboxPage.tsx/EDespatchOutboxPage.tsx).
 */
export function DeliveryNoteListPage({ direction, mode = 'all' }: { direction: 'SALES' | 'PURCHASE'; mode?: 'all' | 'sent' }) {
  const navigate = useNavigate()
  const [searchParams, setSearchParams] = useSearchParams()
  const despatchNoFilter = searchParams.get('despatch_no')
  const [notes, setNotes] = useState<DeliveryNote[]>([])
  const [parties, setParties] = useState<(Customer | Supplier)[]>([])
  // bkz. "SERP UI Refactoring, IBAN Bypass, Multi-Despatch Invoicing, Driver Management &
  // e-İrsaliye Visual Template" master prompt bölüm 4 - resmi GİB e-İrsaliye şablonunun
  // Gönderen bloğu (Company) ve kalem KDV oranı türetimi (Product) için.
  const [companyProfile, setCompanyProfile] = useState<CompanyProfile | null>(null)
  const [products, setProducts] = useState<Product[]>([])
  const { showNotification } = useNotification()
  const [selectedIds, setSelectedIds] = useState<Set<string | number>>(new Set())
  const [opsMenuOpen, setOpsMenuOpen] = useState(false)
  const [bulkInvoiceDrawerOpen, setBulkInvoiceDrawerOpen] = useState(false)
  const [eBelgeNote, setEBelgeNote] = useState<DeliveryNote | null>(null)
  // bkz. sınıf yorumu - "Sorgula UX Kuralı": tıklanan satırın id'si burada tutulur, buton
  // ANINDA (senkron) disabled+spinner olur - double-click/mükerrer istek KESİN engellenir.
  const [sorgulaLoadingIds, setSorgulaLoadingIds] = useState<Set<number>>(new Set())
  // bkz. bölüm 13 - "Hatalı/Eksik Listesi" Drawer'ı (700px).
  const [discrepancyNote, setDiscrepancyNote] = useState<DeliveryNote | null>(null)
  const [receiptNote, setReceiptNote] = useState<DeliveryNote | null>(null)
  const [buyerMode, setBuyerMode] = useState(false)
  const [receiptAccepted, setReceiptAccepted] = useState<Record<number, string>>({})
  // bkz. PROGRESS madde 118 bölüm 4 - ortak "Bağlı Belgeler" zincir drawer'ı.
  const [chainDrawer, setChainDrawer] = useState<{ type: string; id: number } | null>(null)

  /** Gelen (alış) irsaliyede alıcı yanıtı: kabul edilen miktarlar kullanıcının girdiği gerçek değerlerdir. */
  const submitReceipt = async (decision: 'ACCEPT' | 'PARTIAL' | 'REJECT') => {
    if (!receiptNote?.id) return
    try {
      await apiClient.post(`/api/delivery-notes/${receiptNote.id}/${buyerMode ? 'buyer-quantities' : 'receipt-response'}`, {
        decision: buyerMode ? 'Alıcı eksik/hasarlı bildirdi' : decision,
        items: receiptNote.items.map((it) => ({ itemId: it.id, acceptedQuantity: Number(receiptAccepted[it.id ?? 0] ?? it.quantity) })),
      })
      showNotification({ type: 'success', title: 'Yanıt kaydedildi', message: `${receiptNote.deliveryNoteNumber} numaralı irsaliyeye alıcı yanıtı verildi.` })
      setReceiptNote(null)
      setBuyerMode(false)
      load()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Hata', message: err.response?.data?.message ?? 'Yanıt kaydedilemedi' })
    }
  }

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

  useEffect(() => {
    apiClient.get<CompanyProfile>('/api/company/profile').then((res) => setCompanyProfile(res.data))
    apiClient.get<Product[]>('/api/inventory/products', { params: { activeCategoryOnly: true } }).then((res) => setProducts(res.data))
  }, [])

  const partyName = (id: number) => parties.find((p) => p.id === id)?.companyName ?? `#${id}`

  const withError = async (action: () => Promise<void>, fallback: string, successMessage?: string) => {
    try {
      await action()
      load()
      if (successMessage) {
        showNotification({ type: 'success', title: 'Başarılı', message: successMessage })
      }
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Hata', message: err.response?.data?.message ?? fallback })
    }
  }

  const cancel = async (note: DeliveryNote) => {
    if (!await confirmDialog(`${note.deliveryNoteNumber} numaralı irsaliye iptal edilsin mi? Stok otomatik olarak geri alınacak.`)) return
    withError(async () => {
      await apiClient.post(`/api/delivery-notes/${note.id}/cancel`)
    }, 'İrsaliye iptal edilemedi', `${note.deliveryNoteNumber} numaralı irsaliye iptal edildi.`)
  }

  const onDelete = async (note: DeliveryNote) => {
    if (!await confirmDialog(`${note.deliveryNoteNumber} numaralı irsaliye silinsin mi?`)) return
    withError(async () => {
      await apiClient.delete(`/api/delivery-notes/${note.id}`)
    }, 'İrsaliye silinemedi', `${note.deliveryNoteNumber} numaralı irsaliye silindi.`)
  }

  /** bkz. kullanıcının E-Dönüşüm master promptu bölüm 3 - "TASLAK: [Kaydet]": stoğa DOKUNMAZ,
   * yalnızca TASLAK -&gt; KAYDEDILDI (onay bekliyor). */
  const onSubmitForApproval = (note: DeliveryNote) =>
    withError(async () => {
      await apiClient.post(`/api/delivery-notes/${note.id}/submit-for-approval`)
    }, 'İrsaliye kaydedilemedi', `${note.deliveryNoteNumber} numaralı irsaliye kaydedildi.`)

  /** bkz. kullanıcının E-Dönüşüm master promptu bölüm 3 - "KAYDEDILDI: [Onayla]": KAYDEDILDI
   * -&gt; ONAYLANDI, stok BURADA uygulanır. */
  const onApprove = (note: DeliveryNote) =>
    withError(async () => {
      await apiClient.post(`/api/delivery-notes/${note.id}/approve`)
    }, 'İrsaliye onaylanamadı', `${note.deliveryNoteNumber} numaralı irsaliye onaylandı.`)

  /** bkz. sınıf yorumu - "Taslağa Geri Al"/"Reddet": KAYDEDILDI'dan (stok YOK) ya da
   * ONAYLANDI/HATA_ALINDI'dan (stok VAR) TASLAK'a döner (backend "stockWasApplied" ilkesiyle
   * doğru dallanır, bkz. DeliveryNoteService#rejectApprovalInternal). */
  const onRevertToDraft = async (note: DeliveryNote) => {
    const reason = await promptDialog(`${note.deliveryNoteNumber} numaralı irsaliye taslağa geri alınıyor. Gerekçe giriniz:`)
    if (!reason) return
    withError(async () => {
      await apiClient.post(`/api/delivery-notes/${note.id}/reject-approval`, { reason })
    }, 'İrsaliye taslağa geri alınamadı', `${note.deliveryNoteNumber} numaralı irsaliye taslağa geri alındı.`)
  }

  /** bkz. kullanıcının "GİB'e Gönder... gerçek UBL-TR XML... entegratöre POST" talimatı -
   * backend artık burada GERÇEK bir HTTP çağrısı yapar (bkz. DeliveryNoteService#sendToGib):
   * başarılıysa GONDERIME_HAZIR'da kalır (integratorSentAt dolar - "gönderildi, sonuç
   * bekleniyor"), başarısızsa HATA_ALINDI'ya düşer (gibErrorMessage dolar). Alıcının kabul/red
   * kararının simülasyonu artık AYRI {@link onSorgula}'dadır - double-click guard deseni AYNEN
   * korundu (aynı `sorgulaLoadingIds` seti iki aksiyon arasında paylaşılır). */
  const onSendToGib = async (note: DeliveryNote) => {
    if (note.id == null || sorgulaLoadingIds.has(note.id)) return
    setSorgulaLoadingIds((prev) => new Set(prev).add(note.id!))
    try {
      // bkz. GIB_GONDERIM_DENETIM_RAPORU.md BUG-1 - backend entegratör reddinde exception
      // atmaz (HATA_ALINDI + gibErrorMessage ile HTTP 200 döner), bu yüzden response gövdesi
      // kontrol edilmeden "Başarılı" gösterilemez.
      const sendResp = await apiClient.post<DeliveryNote>(`/api/delivery-notes/${note.id}/send-to-gib`)
      const res = await apiClient.get<DeliveryNote[]>('/api/delivery-notes', { params: { direction } })
      setNotes(res.data)
      if (sendResp.data?.gibErrorMessage) {
        showNotification({ type: 'error', title: 'Uyumsoft Reddetti', message: `${note.deliveryNoteNumber}: ${sendResp.data.gibErrorMessage}` })
      } else {
        showNotification({ type: 'success', title: "GİB'e Gönderildi", message: `${note.deliveryNoteNumber} numaralı irsaliye entegratöre gönderildi.` })
      }
    } catch (err: any) {
      showNotification({ type: 'error', title: "GİB'e Gönderilemedi", message: err.response?.data?.message ?? "İrsaliye GİB'e gönderilemedi" })
    } finally {
      setSorgulaLoadingIds((prev) => {
        const next = new Set(prev)
        next.delete(note.id!)
        return next
      })
    }
  }

  /** bkz. DeliveryNoteService#simulateBuyerResponse - eski rastgele Kabul/Kısmi Kabul/Red
   * simülasyonu (DAVRANIŞ DEĞİŞMEDEN) buraya taşındı; artık sayfa DEĞİŞTİRMEZ (Invoice
   * listelerindeki eski /efatura/outbox|inbox yönlendirmesiyle AYNI kaldırma ilkesi). */
  const onSorgula = async (note: DeliveryNote) => {
    if (note.id == null || sorgulaLoadingIds.has(note.id)) return
    setSorgulaLoadingIds((prev) => new Set(prev).add(note.id!))
    try {
      await apiClient.post(`/api/delivery-notes/${note.id}/sorgula`)
      const res = await apiClient.get<DeliveryNote[]>('/api/delivery-notes', { params: { direction } })
      setNotes(res.data)
      showNotification({ type: 'success', title: 'Sorgulandı', message: `${note.deliveryNoteNumber} numaralı irsaliyenin durumu güncellendi.` })
    } catch (err: any) {
      // bkz. GIB_GONDERIM_DENETIM_RAPORU.md "kozmetik" öneri - Uyumsoft test ortamı gönderimden
      // hemen sonra sorgulanınca indeksleme gecikmesi nedeniyle kısa süre hata dönebilir (bu bir
      // sistem hatası değil); gönderimden 90 saniyeden az süre geçmişse daha yumuşak bir mesaj.
      const sentAt = note.integratorSentAt ? new Date(note.integratorSentAt).getTime() : null
      const justSent = sentAt != null && Date.now() - sentAt < 90_000
      showNotification({
        type: 'error',
        title: 'Sorgulanamadı',
        message: justSent
          ? `${note.deliveryNoteNumber} az önce gönderildi, Uyumsoft'un kaydı işlemesi birkaç dakika sürebilir - lütfen kısa süre sonra tekrar deneyin.`
          : err.response?.data?.message ?? 'İrsaliye sorgulanamadı',
      })
    } finally {
      setSorgulaLoadingIds((prev) => {
        const next = new Set(prev)
        next.delete(note.id!)
        return next
      })
    }
  }

  /** bkz. GÖREV bölüm 3 "REDDEDILDI (Yeni İrsaliye Oluştur)" - eski belge DEĞİŞTİRİLMEDEN
   * backend'de kopyalanır (`originalDeliveryNoteId` ilişkisiyle), sonra kullanıcı YENİ taslağı
   * gözden geçirip düzenleyebilsin diye doğrudan Düzenle formuna yönlendirilir. */
  const onCreateFromRejected = (note: DeliveryNote) =>
    withError(async () => {
      const res = await apiClient.post<DeliveryNote>(`/api/delivery-notes/${note.id}/copy-as-new-draft`)
      navigate(`${formRoute}?editId=${res.data.id}`)
    }, 'Yeni irsaliye oluşturulamadı')

  /** bkz. GÖREV bölüm 3 (madde 48) - "📄 Faturalaştır": client-side pre-fill akışı - AYNI cari/
   * depo/kalemlerle önceden doldurulmuş bir Fatura formuna yönlendirir. */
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

  // bkz. kullanıcı talebi - Salt Okunur form sayfasındaki "[e-Belge]" butonu (yalnızca
  // GİB_ONAYLANDI'da görünür, bkz. DeliveryNoteFormPage.tsx) buraya `?despatch_no=...&
  // open_ebelge=1` ile döner; eşleşen kayıt yüklenince GERÇEK (Uyumsoft kaynaklı)
  // e-Belge modalı açılır - eskiden yerel/sahte şablonu (her durumda, TASLAK'ta bile
  // görünen "e-İrsaliye" önizlemesi) açan AYRI bir modal vardı, o TAMAMEN kaldırıldı.
  useEffect(() => {
    if (searchParams.get('open_ebelge') !== '1' || !despatchNoFilter || notes.length === 0) return
    const match = notes.find((n) => n.deliveryNoteNumber === despatchNoFilter)
    if (match) setEBelgeNote(match)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [notes, despatchNoFilter])

  const openNotes = notes.filter((n) => n.status === 'OPEN')
  const selectedOpenNotes = openNotes.filter((n) => n.id != null && selectedIds.has(n.id))
  const canInvoiceSelection = selectedOpenNotes.length >= 1

  // bkz. "SERP ERP SYSTEM FEATURE ENHANCEMENT & MODULE REFACTORING" master prompt bölüm 8 -
  // "Toplu Faturalaştırma": seçilen irsaliyeleri Tek Faturada Birleştir/Ayrı Ayrı
  // Faturalandır seçeneği sunan Modal + Strict Combination Guard.
  const [invoicingModalOpen, setInvoicingModalOpen] = useState(false)

  // bkz. "SERP UI Refactoring, IBAN Bypass & Multi-Despatch Invoicing Architecture" master
  // prompt bölüm 4.1 - Strict Invoice Validation Guard: customer_id VE warehouse_id birebir
  // aynı olmalı (backend'deki AYNI kontrolün - bkz. DeliveryNoteToInvoiceService#
  // loadOpenDeliveryNotes - istemci tarafı ön-kontrolü, kullanıcı hatayı sunucu round-trip'i
  // beklemeden görür). `currency_code` ekseni BİLİNÇLİ OLARAK atlanır - irsaliye şemasında hiç
  // bir döviz alanı YOK (bkz. serp-spec.md, döviz kavramı yalnızca faturada var), bu eksen
  // yapısal olarak DAİMA tektir; GÖREV'in istediği birebir hata mesajı yine de KORUNUR.
  const combinationGuardError = (() => {
    if (selectedOpenNotes.length < 2) return null
    const distinctParties = new Set(selectedOpenNotes.map((n) => n.partyId)).size
    const distinctWarehouses = new Set(selectedOpenNotes.map((n) => n.warehouseId)).size
    if (distinctParties > 1 || distinctWarehouses > 1) {
      return '❌ Seçilen irsaliyelerin müşterileri, para birimleri veya depoları uyuşmamaktadır!'
    }
    return null
  })()

  const mergeSelected = () =>
    withError(async () => {
      if (combinationGuardError) {
        showNotification({ type: 'error', title: 'Doğrulama Hatası', message: combinationGuardError })
        return
      }
      await apiClient.post(convertEndpoint, {
        deliveryNoteIds: [...selectedIds],
        invoiceDate: todayLocalDate(),
      })
      setSelectedIds(new Set())
      setInvoicingModalOpen(false)
      navigate(invoiceListRoute)
    }, 'Seçilen irsaliyeler birleştirilemedi')

  // "Her Birini Ayrı Faturalandır" - her seçili irsaliye için convertEndpoint'i AYRI AYRI,
  // tek elemanlı bir dizi ile çağırır (mevcut backend endpoint'i zaten bunu destekliyor -
  // yeni bir uç nokta GEREKMEDİ).
  const invoiceSeparately = () =>
    withError(async () => {
      for (const note of selectedOpenNotes) {
        await apiClient.post(convertEndpoint, { deliveryNoteIds: [note.id], invoiceDate: todayLocalDate() })
      }
      setSelectedIds(new Set())
      setInvoicingModalOpen(false)
      navigate(invoiceListRoute)
    }, 'Seçilen irsaliyeler ayrı ayrı faturalandirilamadi')

  const columns: ColumnDef<DeliveryNote>[] = useMemo(
    () => [
      {
        key: 'deliveryNoteNumber',
        header: 'İrsaliye No',
        accessor: (n) => n.deliveryNoteNumber,
        filterType: 'text',
        // bkz. "İRSALİYE / FATURA / YEVMİYE FİŞİ DÜZENLEME MODLARI..." master prompt bölüm 1 -
        // eskiden (madde 73) Taslak ise Düzenleme sayfasına, aksi halde AYRI bir Salt Okunur
        // Detay modalına gidilirdi. Artık HER durumda AYNI forma (`?editId=`) gidilir - form
        // sayfası kendisi TASLAK/Salt Okunur ayrımını yapar (bkz. DeliveryNoteFormPage.tsx
        // `isReadOnly`), JournalEntryDetailPage.tsx'teki desenle TUTARLI hale getirildi.
        // bkz. PROGRESS madde 118 bölüm 2 - belge numarası hücreleri ORTAK `.doc-number-badge`.
        render: (n) => (
          <button type="button" className="doc-number-badge" onClick={() => navigate(`${formRoute}?editId=${n.id}`)}>
            {n.deliveryNoteNumber}
          </button>
        ),
      },
      {
        // bkz. "TABLO, LİNK STİLLERİ VE SIDEBAR HİYERARŞİSİ DÜZELTMELERİ" master promptu
        // bölüm 3 - unvan/isim linki KALDIRILDI, düz metin.
        key: 'party',
        header: 'Cari',
        accessor: (n) => partyName(n.partyId),
        filterType: 'text',
      },
      { key: 'deliveryDate', header: 'Tarih', accessor: (n) => n.deliveryDate, filterType: 'text' },
      { key: 'actualShipDate', header: 'Fiili Sevk', accessor: (n) => n.actualShipDate ?? '-', filterType: 'text' },
      { key: 'vehiclePlate', header: 'Araç Plakası', accessor: (n) => n.vehiclePlate ?? '-', filterType: 'text' },
      {
        key: 'status',
        header: 'Durum',
        accessor: (n) => DESPATCH_STATE_LABELS[classifyDespatch(n)],
        filterType: 'enum',
        enumOptions: Object.values(DESPATCH_STATE_LABELS),
        render: (n) => <span className={`status-badge ${DESPATCH_STATE_BADGE_CLASS[classifyDespatch(n)]}`}>{DESPATCH_STATE_LABELS[classifyDespatch(n)]}</span>,
      },
      // bkz. PROGRESS madde 155 FAZ 6 - FATURA DURUMU süreç izleme (GİB evrak durumuna dokunmadan)
      {
        key: 'invoiceStatus',
        header: 'Fatura Durumu',
        accessor: (n) =>
          (n.invoiceableQuantityTotal ?? 0) > 0
            ? Math.round(((n.invoicedQuantityTotal ?? 0) / (n.invoiceableQuantityTotal ?? 1)) * 100)
            : 0,
        width: '150px',
        render: (n) =>
          (n.invoiceableQuantityTotal ?? 0) === 0 ? '-' : (
            <ProgressBadge done={n.invoicedQuantityTotal} total={n.invoiceableQuantityTotal} />
          ),
      },
      // bkz. PROGRESS madde 153 - kullanıcı isteği: ETTN + GİB Belge No sütunları (e-İrsaliye
      // Uyumsoft entegrasyonu tamamlanınca otomatik dolar; şimdilik çoğu satırda "-").
      {
        key: 'gibDocumentNumber',
        header: 'GİB Belge No',
        accessor: (n) => n.gibDocumentNumber ?? '-',
        filterType: 'text',
      },
      {
        key: 'ettn',
        header: 'ETTN',
        accessor: (n) => n.ettn ?? '-',
        filterType: 'text',
        render: (n) => <span style={{ fontFamily: 'monospace', fontSize: '0.8em' }}>{n.ettn ?? '-'}</span>,
      },
      {
        // bkz. PROGRESS madde 118 bölüm 3/4 - TÜM listelerde ortak tek "Bağlı Belgeler" kolonu
        // (eski ayrı "Bağlı Sipariş" vb. kolonlar yerine). Tıklayınca ortak zincir drawer'ı.
        key: 'relatedDocuments',
        header: 'Bağlı Belgeler',
        accessor: (n) => (n.relatedDocuments ?? []).map((d) => d.number).join(', '),
        filterType: 'text',
        width: 'minmax(160px, 1.3fr)',
        render: (n) => (
          <RelatedDocsCell docs={n.relatedDocuments} onOpen={() => setChainDrawer({ type: 'DELIVERY_NOTE', id: n.id! })} />
        ),
      },
    ],
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [parties],
  )

  // bkz. sınıf yorumu - "sent" modu yalnızca GİB'e fiilen gönderilmiş (state artık TASLAK/
  // GONDERIME_HAZIR DEĞİL - bkz. "FATURA & İRSALİYE STATÜ SADELEŞTİRMESİ..." master prompt
  // bölüm 1) kayıtları gösterir.
  const sentNotes = notes.filter((n) => n.state && !['TASLAK', 'KAYDEDILDI', 'ONAYLANDI'].includes(n.state))
  const baseRows = mode === 'sent' ? sentNotes : notes

  return (
    <div>
      <PageHeader
        breadcrumb={
          mode === 'sent'
            ? ['E-Dönüşüm', 'e-İrsaliye', direction === 'SALES' ? 'Giden İrsaliyeler' : 'Gelen İrsaliyeler']
            : [
                direction === 'SALES' ? 'Satış Yönetimi' : 'Satın Alma Yönetimi',
                'İşlemler',
                direction === 'SALES' ? 'Giden İrsaliyeler' : 'Gelen İrsaliyeler',
              ]
        }
        title={
          mode === 'sent'
            ? direction === 'SALES'
              ? 'Giden İrsaliyeler'
              : 'Gelen İrsaliyeler'
            : direction === 'SALES'
              ? 'Giden İrsaliyeler'
              : 'Gelen İrsaliyeler'
        }
        badge={
          mode === 'sent'
            ? {
                icon: Truck,
                text: `${sentNotes.filter((n) => n.items.some((it) => (it.rejectedQuantity ?? 0) > 0)).length} Kısmi Kabul / ${sentNotes.length} Toplam`,
              }
            : { icon: Truck, text: `${notes.filter((n) => n.status === 'OPEN').length} Açık / ${notes.length} Toplam` }
        }
        actions={
          mode === 'sent' ? undefined : (
            <div style={{ display: 'flex', gap: '0.5rem' }}>
              {direction === 'SALES' && (
                <div className="no-print" style={{ position: 'relative', display: 'inline-block' }}>
                  <button type="button" className="btn btn-secondary" onClick={() => setOpsMenuOpen((v) => !v)}>
                    İşlemler <ChevronDown size={14} />
                  </button>
                  {opsMenuOpen && (
                    <>
                      <div style={{ position: 'fixed', inset: 0, zIndex: 40 }} onClick={() => setOpsMenuOpen(false)} />
                      <div className="dropdown-menu" style={{ position: 'absolute', right: 0, top: '100%', zIndex: 41, minWidth: 260 }}>
                        <button
                          type="button"
                          className="dropdown-item"
                          onClick={() => { setOpsMenuOpen(false); setBulkInvoiceDrawerOpen(true) }}
                        >
                          <CalendarRange size={14} /> Dönem Sonu Toplu Faturalama
                        </button>
                      </div>
                    </>
                  )}
                </div>
              )}
              <BulkDeliveryNoteActionsBar selectedIds={selectedIds} onDone={load} />
              {canInvoiceSelection && (
                <button type="button" className="btn btn-secondary" onClick={() => setInvoicingModalOpen(true)}>
                  Toplu Faturalaştır ({selectedOpenNotes.length})
                </button>
              )}
              <IfPageAction action="CREATE">
                <button type="button" className="btn btn-primary" onClick={() => navigate(formRoute)}>
                  + İrsaliye Oluştur
                </button>
              </IfPageAction>
            </div>
          )
        }
      />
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
        searchPlaceholder="İrsaliye ara..."
        actionsWidth="230px"
        // bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP VE FİNANS MODÜLÜ SYSTEM REFACTORING" bölüm 2 -
        // "İrsaliye Seçim Kutucukları: TÜM satırların en soluna (statüye bakılmaksızın) checkbox
        // ekle." - eski `isRowSelectable={(n) => n.status === 'OPEN'}` kısıtı KALDIRILDI; Toplu
        // İşlemler zaten sunucu tarafında uygun olmayan satırları `failed` listesinde reddeder
        // (bkz. BulkActionResult), bu yüzden istemci tarafında ÖNCEDEN kısıtlamak GEREKMEZ.
        selectable={mode !== 'sent'}
        onSelectionChange={setSelectedIds}
        renderRowActions={(n) => {
          // bkz. GÖREV bölüm 3 "Frontend Action Matrix" - bu render GÖREV'in tablosunu BİREBİR
          // kilitler: her durumda YALNIZCA o satırda listelenen aksiyonlar görünür (+ Detay -
          // tabloda hiç geçmeyen, veri değiştirmeyen evrensel bir görüntüleme aksiyonu).
          const state = classifyDespatch(n)
          const isOpen = n.status === 'OPEN'
          const sorgulaLoading = n.id != null && sorgulaLoadingIds.has(n.id)
          return (
            <div style={{ display: 'flex', gap: '0.15rem', justifyContent: 'flex-end', flexWrap: 'wrap' }}>
              {/* TASLAK: Kaydet (TASLAK -&gt; KAYDEDILDI, stoğa DOKUNMAZ), Düzenle, Sil. */}
              {state === 'TASLAK' && (
                <button type="button" title="Kaydet" onClick={() => onSubmitForApproval(n)}>
                  <Send size={16} />
                </button>
              )}
              {/* KAYDEDILDI: Onayla (stok BURADA uygulanır) / Reddet (stok YOK, doğrudan TASLAK). */}
              {state === 'KAYDEDILDI' && (
                <>
                  <button type="button" title="Onayla" onClick={() => onApprove(n)}>
                    <CheckCircle2 size={16} />
                  </button>
                  <button type="button" title="Reddet" onClick={() => onRevertToDraft(n)}>
                    <XCircle size={16} />
                  </button>
                </>
              )}
              {/* ONAYLANDI: henüz gerçek entegratöre gönderilmemişse (integratorSentAt boş)
               * "GİB'e Gönder" (gerçek UBL-TR XML + entegratör HTTP çağrısı); GERÇEKTEN
               * gönderilmişse (integratorSentAt dolu - "gönderildi, alıcı sonucu bekleniyor")
               * "Sorgula" (alıcının kabul/kısmi kabul/red durumunu entegratörden GERÇEKTEN
               * çeker, bkz. DeliveryNoteService#sorgula); her iki alt-durumda da Taslağa
               * Geri Al. */}
              {state === 'ONAYLANDI' && direction === 'PURCHASE' && (
                <>
                  <button type="button" title="Alıcı Yanıtı (Kabul / Kısmi Kabul / Red)" onClick={() => { setReceiptAccepted({}); setReceiptNote(n) }}>
                    <ListChecks size={16} />
                  </button>
                  <button type="button" title="Taslağa Geri Al" onClick={() => onRevertToDraft(n)}>
                    <XCircle size={16} />
                  </button>
                </>
              )}
              {state === 'ONAYLANDI' && direction === 'SALES' && (
                <>
                  {n.integratorSentAt ? (
                    <button type="button" title="Sorgula" disabled={sorgulaLoading} onClick={() => onSorgula(n)}>
                      {sorgulaLoading ? <Loader2 size={16} className="spin" /> : <Search size={16} />}
                    </button>
                  ) : (
                    <button type="button" title="GİB'e Gönder" disabled={sorgulaLoading} onClick={() => onSendToGib(n)}>
                      {sorgulaLoading ? <Loader2 size={16} className="spin" /> : <Send size={16} />}
                    </button>
                  )}
                  <button type="button" title="Taslağa Geri Al" onClick={() => onRevertToDraft(n)}>
                    <XCircle size={16} />
                  </button>
                </>
              )}
              {/* HATA_ALINDI: gerçek entegratör HTTP çağrısı başarısız oldu (bkz.
               * DeliveryNoteService#sendToGib) - hata metnini göster, stok TEKRAR
               * uygulanmadan Tekrar Gönder, ya da Taslağa Geri Al (stok geri alınır). */}
              {state === 'HATA_ALINDI' && direction === 'SALES' && (
                <>
                  {n.gibErrorMessage && (
                    <button type="button" title={`Gönderim Hatası: ${n.gibErrorMessage}`} onClick={() => void alertDialog(n.gibErrorMessage ?? "")}>
                      <AlertTriangle size={16} />
                    </button>
                  )}
                  <button type="button" title="Tekrar Gönder" disabled={sorgulaLoading} onClick={() => onSendToGib(n)}>
                    {sorgulaLoading ? <Loader2 size={16} className="spin" /> : <Send size={16} />}
                  </button>
                  <button type="button" title="Taslağa Geri Al" onClick={() => onRevertToDraft(n)}>
                    <XCircle size={16} />
                  </button>
                </>
              )}
              {/* GIB_ONAYLANDI (Tam Kabul): Faturalaştır + E-Belge Gör. */}
              {state === 'GIB_ONAYLANDI' && (
                <>
                  <button type="button" title="Faturalaştır" onClick={() => onFaturalastir(n)}>
                    <FileOutput size={16} />
                  </button>
                  <button type="button" title="e-Belge Gör" onClick={() => setEBelgeNote(n)}>
                    <FileScan size={16} />
                  </button>
                </>
              )}
              {/* KISMI_ONAYLANDI: Kabul Edileni Faturalaştır (aynı /convert-to-*-invoice akışı -
               * bkz. DeliveryNoteToInvoiceService#effectiveQuantity, yalnızca acceptedQuantity
               * kadarını faturalar) + Eksik/Hata Listesini Gör. */}
              {state === 'KISMI_ONAYLANDI' && (
                <>
                  {direction === 'SALES' && n.items.every((it) => !(it.rejectedQuantity ?? 0)) && (
                    <button type="button" title="Alıcının Kabul Ettiği Miktarları Gir" onClick={() => { setReceiptAccepted({}); setBuyerMode(true); setReceiptNote(n) }}>
                      <ListChecks size={16} />
                    </button>
                  )}
                  <button type="button" title="Eksik/Hata Listesini Gör" onClick={() => setDiscrepancyNote(n)}>
                    <ListChecks size={16} />
                  </button>
                  <button type="button" title="Kabul Edileni Faturalaştır" onClick={() => onFaturalastir(n)}>
                    <FileOutput size={16} />
                  </button>
                </>
              )}
              {/* GIB_REDDEDILDI: Hata Mesajı Gör + Kopyala/Yenile (Yeni İrsaliye Oluştur). */}
              {state === 'GIB_REDDEDILDI' && (
                <>
                  {n.items.some((it) => it.rejectionReason) && (
                    <button
                      type="button"
                      title={`Hata Mesajı Gör: ${n.items.find((it) => it.rejectionReason)?.rejectionReason ?? ''}`}
                      onClick={() => setDiscrepancyNote(n)}
                    >
                      <AlertTriangle size={16} />
                    </button>
                  )}
                  <button type="button" title="Kopyala / Yenile" onClick={() => onCreateFromRejected(n)}>
                    <Plus size={16} />
                  </button>
                </>
              )}
              {/* Baseline: İptal Et (yalnızca sonuçlanmamış durumlarda). */}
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
              {/* bkz. PROGRESS madde 118 bölüm 4 - "Bağlı Belgeler" zincir ikonu (ortak drawer). */}
              <button type="button" title="Bağlı Belgeler" onClick={() => setChainDrawer({ type: 'DELIVERY_NOTE', id: n.id! })}>
                <Link2 size={16} />
              </button>
            </div>
          )
        }}
      />
      {chainDrawer && (
        <RelatedDocumentsDrawer type={chainDrawer.type} id={chainDrawer.id} onClose={() => setChainDrawer(null)} />
      )}
      {eBelgeNote && eBelgeNote.id != null && (
        <EDocumentViewerModal
          documentType="DESPATCH_ADVICE"
          documentId={eBelgeNote.id}
          title={`e-İrsaliye ${eBelgeNote.deliveryNoteNumber}`}
          onClose={() => setEBelgeNote(null)}
          fallback={
            <EDespatchOfficialTemplate
              note={eBelgeNote}
              direction={direction}
              company={companyProfile}
              party={parties.find((p) => p.id === eBelgeNote.partyId)}
              products={products}
            />
          }
        />
      )}

      {/* bkz. "SERP ERP SYSTEM FEATURE ENHANCEMENT & MODULE REFACTORING" master prompt bölüm
       * 8 - "Toplu Faturalaştırma": Tek Faturada Birleştir / Ayrı Ayrı Faturalandır seçimi +
       * Strict Combination Guard uyarısı. */}
      {invoicingModalOpen && (
        <Modal title={`Toplu Faturalaştır (${selectedOpenNotes.length} irsaliye)`} onClose={() => setInvoicingModalOpen(false)}>
          {combinationGuardError && <p className="form-error">{combinationGuardError}</p>}
          <p className="form-hint">
            Seçilen irsaliyeleri tek bir faturada mı birleştirmek, yoksa her birini ayrı bir fatura olarak mı kesmek istiyorsunuz?
          </p>
          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.5rem', marginTop: 'var(--space-4)' }}>
            <button type="button" className="btn btn-secondary" onClick={() => setInvoicingModalOpen(false)}>
              Vazgeç
            </button>
            <button type="button" className="btn btn-secondary" onClick={invoiceSeparately} disabled={selectedOpenNotes.length === 0}>
              Her Birini Ayrı Faturalandır
            </button>
            <button
              type="button"
              className="btn btn-primary"
              onClick={mergeSelected}
              disabled={selectedOpenNotes.length < 2 || !!combinationGuardError}
              title={combinationGuardError ?? undefined}
            >
              Tek Faturada Birleştir
            </button>
          </div>
        </Modal>
      )}

      {/* bkz. GÖREV bölüm 3 - "Hatalı/Eksik Listesi" - sağdan açılan 700px Drawer (Modal/Popup DEĞİL). */}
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
      {receiptNote && (
        <Drawer width="700px" title={`Alıcı Yanıtı - ${receiptNote.deliveryNoteNumber}`} onClose={() => { setReceiptNote(null); setBuyerMode(false) }}>
          <div className="table-scroll-x">
            <table className="items-table">
              <thead>
                <tr>
                  <th>Stok Kodu</th>
                  <th>Ürün Adı</th>
                  <th>Gelen Miktar</th>
                  <th>Kabul Edilen</th>
                </tr>
              </thead>
              <tbody>
                {receiptNote.items.map((it) => (
                  <tr key={it.id}>
                    <td>{it.stockCode ?? '-'}</td>
                    <td>{it.productName ?? `#${it.productId}`}</td>
                    <td>{it.quantity}</td>
                    <td>
                      <input type="number" min={0} max={it.quantity} step="any" value={receiptAccepted[it.id ?? 0] ?? String(it.quantity)}
                        onChange={(e) => setReceiptAccepted((prev) => ({ ...prev, [it.id ?? 0]: e.target.value }))} />
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <div style={{ display: 'flex', gap: 'var(--space-2)', marginTop: 'var(--space-3)' }}>
            {buyerMode ? (
              <button type="button" className="btn btn-primary" onClick={() => submitReceipt('PARTIAL')}>Miktarları Kaydet</button>
            ) : (
              <>
            <button type="button" className="btn btn-primary" onClick={() => submitReceipt('ACCEPT')}>Tam Kabul</button>
            <button type="button" className="btn btn-secondary" onClick={() => submitReceipt('PARTIAL')}>Girilen Miktarlarla Kısmi Kabul</button>
            <button type="button" className="btn btn-danger" onClick={() => submitReceipt('REJECT')}>Tamamını Reddet</button>
              </>
            )}
          </div>
        </Drawer>
      )}
      {bulkInvoiceDrawerOpen && (
        <PeriodEndBulkInvoiceDrawer onClose={() => setBulkInvoiceDrawerOpen(false)} onDone={load} />
      )}
    </div>
  )
}
