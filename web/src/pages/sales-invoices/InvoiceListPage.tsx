import { confirmDialog } from '../../components/ConfirmDialog'
import { useEffect, useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { CompanyProfile, CreditNote, Customer, Invoice } from '../../api/types'
import { AlertTriangle, Ban, CheckCircle2, Copy, Download, FileScan, FileText, Link2, Loader2, Mail, Pencil, Printer, RotateCcw, Save, Search, Send, Trash2, Wallet, XCircle } from 'lucide-react'
import { BalanceOffsetModal } from '../../components/BalanceOffsetModal'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { RelatedDocsCell, RelatedDocumentsDrawer } from '../../components/RelatedDocumentsDrawer'
import { BulkInvoiceActionsBar } from './BulkInvoiceActionsBar'
import { EInvoiceOfficialTemplate } from './EInvoiceOfficialTemplate'
import { EDocumentViewerModal } from '../../components/EDocumentViewerModal'
import { useMasterData } from '../../hooks/useMasterData'
import { usePermissions } from '../../hooks/usePermissions'
import { useNotification } from '../../layout/NotificationContext'
import { IfPageAction } from '../../components/PermissionGuard'

/** bkz. "FATURA & İRSALİYE STATÜ SADELEŞTİRMESİ, TABLO SÜTUN REFACTORING, CARİ DETAY VE İADE
 * EKRANLARI TEMİZLİĞİ" master prompt bölüm 1 - Fatura/İrsaliye ORTAK 5 statüsüne sadeleşti.
 * `Invoice.status`/`efaturaStatus` alanları (DocumentStatus/EfaturaStatus) BİLİNÇLİ olarak
 * DEĞİŞTİRİLMEDİ - bu ikisi `CreditNote` (İade) ile PAYLAŞILAN, gerçek onay/stok/cari/muhasebe
 * yan etkilerini tetikleyen alanlardır (bkz. madde 76'da inşa edilen İade motoru) ve DB
 * seviyesinde YENİDEN yapılandırmak o motoru bozma riski taşırdı. Bunun yerine, DeliveryNote'un
 * (tek-kolonlu, PAYLAŞILMAYAN bir enum olduğundan DB seviyesinde GERÇEKTEN sadeleştirilen, bkz.
 * DeliveryNoteState.java) simetriği olarak, buradaki DERIVE edilmiş 7-değerli UI durumu 5
 * değere indirildi - kullanıcıya bu paylaşılan-enum bulgusu netleştikten sonra AÇIKÇA onaylatıldı. */
// bkz. kullanıcının E-Dönüşüm master promptu bölüm 3 - Fatura Statü Haritası BİREBİR (backend
// EInvoiceStateResolver ile AYNI 7 değer).
type InvoiceUiState = 'TASLAK' | 'KAYDEDILDI' | 'ONAYLANDI' | 'CEVAP_BEKLENIYOR' | 'GIB_ONAYLANDI' | 'GIB_REDDEDILDI' | 'IPTAL_EDILDI'

function classify(invoice: Invoice): InvoiceUiState {
  // bkz. sınıf yorumu (creditNoteToInvoiceRow) - İade SATIRLARININ (adapte edilmiş CreditNote,
  // id<0) kendi, çok daha basit 2 durumlu ömrü vardır (DRAFT/APPROVED, e-Fatura iletim fazı hiç
  // YOK); eInvoiceState bu adapte satırlar için backend'de HESAPLANMAZ.
  // bkz. PROGRESS madde 153 - GERÇEK bir Invoice (id>0) İADE tipli olsa bile e-Fatura yaşam
  // döngüsü taşır (sendToGib → PENDING → sorgula → CONFIRMED/REJECTED); eskiden `invoiceType===
  // 'IADE'` kontrolü bunları da yanlışlıkla "GİB ONAYLANDI" gösteriyordu (gönderim GİB'de
  // "Kuyrukta"/RED iken bile).
  if (isReturnRow(invoice)) {
    if (invoice.status === 'CANCELLED') return 'IPTAL_EDILDI'
    return invoice.status === 'APPROVED' ? 'GIB_ONAYLANDI' : 'TASLAK'
  }
  return (invoice.eInvoiceState as InvoiceUiState) ?? 'TASLAK'
}

const UI_STATE_LABELS: Record<InvoiceUiState, string> = {
  TASLAK: 'Taslak',
  KAYDEDILDI: 'Kaydedildi',
  ONAYLANDI: 'Onaylandı',
  CEVAP_BEKLENIYOR: 'Cevap Bekleniyor',
  GIB_ONAYLANDI: 'GİB Onayladı',
  GIB_REDDEDILDI: 'GİB Reddetti',
  IPTAL_EDILDI: 'İptal Edildi',
}
const UI_STATE_BADGE_CLASS: Record<InvoiceUiState, string> = {
  TASLAK: 'status-draft',
  KAYDEDILDI: 'status-default',
  ONAYLANDI: 'status-default',
  // bkz. GÖREV bölüm 1 "Frontend Canlı Statü Animasyonu".
  CEVAP_BEKLENIYOR: 'status-default status-pulse',
  GIB_ONAYLANDI: 'status-approved',
  GIB_REDDEDILDI: 'status-cancelled',
  IPTAL_EDILDI: 'status-cancelled',
}

const INVOICE_TYPE_LABELS: Record<string, string> = {
  SATIS: 'Satış',
  IADE: 'İade',
  TEVKIFAT: 'Tevkifat',
}

/** bkz. sınıf yorumu (load()) - bir satırın gerçek Invoice mi yoksa adapte edilmiş bir İade
 * (CreditNote) satırı mı olduğunu ayırt eder (negatif id kuralı). */
function isReturnRow(invoice: Invoice): boolean {
  return (invoice.id ?? 0) < 0
}
function realCreditNoteId(invoice: Invoice): number {
  return -(invoice.id ?? 0)
}

function creditNoteToInvoiceRow(cn: CreditNote): Invoice {
  return {
    id: cn.id ? -cn.id : undefined,
    companyId: cn.companyId,
    invoiceNumber: cn.creditNoteNumber,
    customerId: cn.partyType === 'CUSTOMER' ? cn.partyId : undefined,
    warehouseId: cn.warehouseId,
    invoiceDate: cn.creditNoteDate,
    status: cn.status,
    netTotal: cn.netTotal,
    vatTotal: cn.vatTotal,
    grandTotal: cn.grandTotal,
    invoiceType: 'IADE',
    notes: cn.reason,
    items: cn.items.map((it) => ({
      productId: it.productId,
      quantity: it.quantity,
      unitPrice: it.unitPrice,
      vatRate: it.vatRate,
      lineTotal: it.lineTotal,
    })),
  }
}

/**
 * bkz. PROGRESS.md madde 39 - "Fatura Listesi" (Sistem geneli Sidebar Menu
 * Temizligi kapsaminda `/sales/invoices/form` sidebar'dan kaldirildi, tum
 * olusturma islemleri buradaki "+ Fatura Olustur" butonu uzerinden yapilir).
 * `SalesTransactionsPage` (Satis Hareketleri, Fatura/Irsaliye/Iade KARISIK
 * tek dokum) ile KARISTIRILMASIN - o ekran BILINCLI olarak degistirilmedi
 * (capraz-belge tarihce/audit gorunumu), bu ekran ise SADECE faturaya ozel,
 * zengin Akilli Islemler menusune sahip YENI bir liste.
 *
 * bkz. GÖREV bölüm 4/5 (madde 48) - dropdown ActionsMenu kaldırıldı, DeliveryNoteListPage
 * ile AYNI dogrudan icon+tooltip aksiyon deseni getirildi; "Onayla &amp; GİB'e Gönder"
 * yerine ⚡ GİB'e Gönder ikonu; Düzenle/Sil yalnızca Taslak (DRAFT) durumda görünür
 * ("Statü Kısıt Mimarisi" - bkz. GÖREV bölüm 5.A) - Onaylı/GİB'e Gönderildi/Başarılı
 * fatura SİLİNEMEZ/DÜZENLENEMEZ, yalnızca resmi İptal/İade akışı geçerlidir.
 */
export function InvoiceListPage() {
  const navigate = useNavigate()
  const [searchParams, setSearchParams] = useSearchParams()
  const invoiceNoFilter = searchParams.get('invoice_no')
  const [invoices, setInvoices] = useState<Invoice[]>([])
  const [customers, setCustomers] = useState<Customer[]>([])
  const [companyProfile, setCompanyProfile] = useState<CompanyProfile | null>(null)
  const { showNotification } = useNotification()
  const [detail, setDetail] = useState<Invoice | null>(null)
  const [printMode, setPrintMode] = useState(false)
  // bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP VE FİNANS MODÜLÜ SYSTEM REFACTORING" bölüm 2 -
  // GIB_ONAYLANDI fatura satırındaki YENİ "E-Belge Gör" ikonu (bkz. EInvoiceOfficialTemplate.tsx)
  // - mevcut `detail`/`openDetail` (İade satırları/GIB_REDDEDILDI/IPTAL_EDILDI'nin salt-okunur
  // özet modalı) ile KASITLI olarak AYRI bir state: o modal İade satırları için hâlâ gerçek
  // fatura alanlarına birebir sahip olmayan, adapte edilmiş CreditNote nesneleri gösterebilir -
  // resmi UBL şablonu yalnızca GERÇEK fatura verisiyle çağrılır.
  const [eBelgeInvoice, setEBelgeInvoice] = useState<Invoice | null>(null)
  // bkz. PROGRESS madde 153 - "PDF İndir" e-Belge modalını açıp resmi fatura şemasını yazdırır.
  const [eBelgeAutoPrint, setEBelgeAutoPrint] = useState(false)
  const openEBelge = (invoice: Invoice, print: boolean) => {
    setEBelgeAutoPrint(print)
    setEBelgeInvoice(invoice)
  }
  // bkz. PROGRESS madde 114 bölüm 3 - "Tahsilat Ekle"de cari alacaklıysa açılan Mahsup/Manuel modalı.
  const [offsetInvoice, setOffsetInvoice] = useState<Invoice | null>(null)
  // bkz. PROGRESS madde 118 bölüm 4 - ortak "Bağlı Belgeler" drawer'ı (Teklif→Sipariş→İrsaliye→Fatura).
  const [chainDrawer, setChainDrawer] = useState<{ type: string; id: number } | null>(null)
  const [selectedIds, setSelectedIds] = useState<Set<string | number>>(new Set())
  // bkz. kullanıcının "Buton seviyesinde yetkilendirme (Retrofitting)" talimatı - Rol/İzin
  // ekranında tanımlanan BTN_INVOICE_DELETE/BTN_INVOICE_SEND_GIB anahtarları burada gerçekten
  // tüketilir (bkz. hooks/usePermissions.tsx).
  const { hasPermission } = usePermissions()

  // bkz. "PERSONEL FORMU VE FATURA YÖNETİMİ HATA DÜZELTME & REFACTORING" master prompt bölüm 2
  // (Fatura Senaryosu Enum Dönüşüm Düzeltmesi) - eskiden tabloda `invoiceProfile` ham enum
  // KODU (örn. "TEMEL_FATURA") gösteriliyordu; bu, sabit bir frontend `enumMap` yerine
  // SalesInvoiceFormPage.tsx'in ZATEN kullandığı `INVOICE_PROFILE` master verisinden (bkz.
  // useMasterData) türetilen code->name sözlüğüyle çözülür - şirket bu listeyi Sistem
  // Tanımlamaları'ndan değiştirirse (ör. yeni bir senaryo eklerse) etiket OTOMATİK güncel kalır.
  const { items: invoiceProfileItems } = useMasterData('INVOICE_PROFILE')
  const invoiceProfileLabel = (code?: string) => {
    if (!code) return '-'
    const match = invoiceProfileItems.find((it) => it.code === code)
    return match ? match.name : code
  }
  // bkz. kullanıcının referans görseli - "Fatura Senaryosu" rozetleri artık deger-bazli
  // renklendirilir (Ticari Fatura=mavi, Temel Fatura=mor, E-Arşiv=amber) - eskiden HEPSİ
  // tek, notr `.status-default` griydi. Kod (`i.invoiceProfile`, master-data'nin degismez
  // anahtari) uzerinden eslendi, kullanicinin Sistem Tanimlamalari'ndan degistirebildigi
  // GORUNEN ADA (`invoiceProfileLabel`) DEGIL - boylece admin ismi degistirse bile renk
  // eslemesi bozulmaz.
  const invoiceProfileBadgeClass = (code?: string) => {
    if (code === 'TICARI_FATURA') return 'status-badge-blue'
    if (code === 'TEMEL_FATURA') return 'status-badge-purple'
    if (code === 'EARSIV') return 'status-badge-amber'
    return 'status-default'
  }

  /** bkz. "FATURA & İRSALİYE STATÜ SADELEŞTİRMESİ, TABLO SÜTUN REFACTORING, CARİ DETAY VE İADE
   * EKRANLARI TEMİZLİĞİ" master prompt bölüm 4 - "Ortak Fatura Listesi ve Akış Mantığı": bağımsız
   * İade Listesi (ReturnListPage.tsx, madde 76'da eklenmişti) KALDIRILDI; iade belgeleri artık
   * BU listede, `Fatura Tipi = İADE` etiketiyle görünür. `credit_notes` HALEN AYRI bir tablo/
   * entity'dir (bkz. madde 76 - kullanıcı, JUST-VERIFIED stok/cari/STMM muhasebe motorunun
   * KORUNMASINI istedi) - bu yüzden burada GERÇEK bir veritabanı birleştirmesi DEĞİL, salt
   * GÖRÜNÜM katmanında bir adaptasyon yapılır: her CreditNote, DataTable'ın aynı `Invoice[]`
   * satır tipini paylaşacak şekilde ID'si NEGATİF (gerçek fatura id'leriyle KESİN çakışmasın
   * diye) bir "sahte Invoice" satırına çevrilir (bkz. `isReturnRow`/`realCreditNoteId`). */
  const load = () => {
    Promise.all([
      apiClient.get<Invoice[]>('/api/sales/invoices').then((res) => res.data),
      apiClient.get<CreditNote[]>('/api/returns', { params: { direction: 'SALES' } }).then((res) => res.data),
    ]).then(([realInvoices, returns]) => {
      setInvoices([...realInvoices, ...returns.map(creditNoteToInvoiceRow)])
    })
  }

  useEffect(() => {
    load()
    apiClient.get<Customer[]>('/api/sales/customers').then((res) => setCustomers(res.data))
    apiClient.get<CompanyProfile>('/api/company/profile').then((res) => setCompanyProfile(res.data))
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  const customerName = (id?: number) => customers.find((c) => c.id === id)?.companyName ?? (id ? `#${id}` : 'Nihai Tüketici')

  const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

  const statusBadgeClass = (invoice: Invoice) => UI_STATE_BADGE_CLASS[classify(invoice)]
  const statusLabel = (invoice: Invoice) => UI_STATE_LABELS[classify(invoice)]

  const withError = async (action: () => Promise<void>, fallback: string, successMessage?: string) => {
    try {
      await action()
      if (successMessage) showNotification({ type: 'success', title: 'Başarılı', message: successMessage })
      load()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Hata', message: err.response?.data?.message ?? fallback })
    }
  }

  // bkz. GÖREV bölüm 11 - "Taslak" -[Onaya Gönder]-> "Onay Bekliyor" -[Onayla]-> "Onaylandı" -[GİB'e
  // Gönder]-> "GİB Onayı Bekleniyor" (dört AYRI aksiyon, dördü de kendi statüsünde tek adımlık).
  const onSubmitForApproval = (invoice: Invoice) =>
    withError(async () => {
      await apiClient.post(`/api/sales/invoices/${invoice.id}/submit-for-approval`)
    }, 'Fatura onaya gönderilemedi', `${invoice.invoiceNumber} numaralı fatura onaya gönderildi.`)

  const onApprove = (invoice: Invoice) =>
    withError(async () => {
      await apiClient.post(`/api/sales/invoices/${invoice.id}/approve`)
    }, 'Fatura onaylanamadı', `${invoice.invoiceNumber} numaralı fatura onaylandı.`)

  const onRejectApproval = (invoice: Invoice) => {
    const reason = window.prompt(`${invoice.invoiceNumber} numaralı fatura reddediliyor. Gerekçe giriniz:`)
    if (!reason) return
    withError(async () => {
      await apiClient.post(`/api/sales/invoices/${invoice.id}/reject-approval`, { reason })
    }, 'Fatura reddedilemedi', `${invoice.invoiceNumber} numaralı fatura reddedildi.`)
  }

  /** bkz. kullanıcının "GİB'e Gönder butonuna basıldığında... yönlendirmeleri kaldır...
   * entegratöre POST" talimatı - artık sayfa değiştirmez (eski ayrı "Sorgula" -&gt;
   * /efatura/outbox yönlendirmesi KALDIRILDI), backend gerçek entegratör gönderimini
   * SENKRON yapar; sonuç (PENDING veya efaturaSendError'lı NONE) doğrudan bu listede görünür.
   * bkz. GIB_GONDERIM_DENETIM_RAPORU.md BUG-1 - backend entegratör reddinde ASLA exception
   * atmaz (HTTP 200 + efaturaSendError alanı, kullanıcı tekrar deneyebilsin diye); bu yüzden
   * HTTP çağrısının başarıyla dönmesi GİB'in belgeyi KABUL ETTİĞİ anlamına gelmez - response
   * gövdesindeki efaturaSendError kontrol edilmeden "Başarılı" gösterilemez. */
  const onSendToGib = async (invoice: Invoice) => {
    try {
      const resp = await apiClient.post<Invoice>(`/api/sales/invoices/${invoice.id}/send-to-gib`)
      if (resp.data?.efaturaSendError) {
        showNotification({
          type: 'error',
          title: 'Uyumsoft Reddetti',
          message: `${invoice.invoiceNumber}: ${resp.data.efaturaSendError}`,
        })
      } else {
        showNotification({ type: 'success', title: 'Başarılı', message: `${invoice.invoiceNumber} numaralı fatura GİB'e gönderildi.` })
      }
      load()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Hata', message: err.response?.data?.message ?? "Fatura GİB'e gönderilemedi" })
    }
  }

  /** bkz. kullanıcının E-Dönüşüm master promptu bölüm 3/4 - "CEVAP_BEKLENIYOR: [Sorgula]":
   * entegratörden GERÇEK son durumu çeker; sayfa DEĞİŞTİRMEZ (eski ayrı Outbox/Inbox
   * sayfalarındaki manuel Onaylandı/Reddedildi simülasyon butonları KALDIRILDI). */
  const [sorgulaBusyId, setSorgulaBusyId] = useState<number | null>(null)
  const onSorgula = async (invoice: Invoice) => {
    if (invoice.id == null || sorgulaBusyId === invoice.id) return
    setSorgulaBusyId(invoice.id)
    try {
      const resp = await apiClient.post<Invoice>(`/api/sales/invoices/${invoice.id}/sorgula`)
      showNotification({ type: 'success', title: 'Sorgulandı', message: `${invoice.invoiceNumber} numaralı faturanın durumu güncellendi.` })
      // bkz. PROGRESS madde 114 bölüm 4.3 - GİB onayında eşleşen yevmiye otomasyon kuralı yoksa
      // onay tamamlanır ama fiş üretilmez; kullanıcıya toast uyarısı.
      if (resp.data?.journalWarning) {
        showNotification({ type: 'warning', title: 'Yevmiye Fişi Oluşturulmadı', message: resp.data.journalWarning })
      }
      await load()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Sorgulanamadı', message: err.response?.data?.message ?? 'Fatura sorgulanamadı' })
    } finally {
      setSorgulaBusyId(null)
    }
  }

  const onCancel = async (invoice: Invoice) => {
    if (!await confirmDialog(`${invoice.invoiceNumber} numaralı fatura iptal edilsin mi? Stok ve cari bakiye otomatik ters kayıtla düzeltilecek.`)) return
    withError(async () => {
      await apiClient.post(`/api/sales/invoices/${invoice.id}/cancel`)
    }, 'Fatura iptal edilemedi', `${invoice.invoiceNumber} numaralı fatura iptal edildi.`)
  }

  const onCancelBeforeGib = async (invoice: Invoice) => {
    if (!await confirmDialog(`${invoice.invoiceNumber} numaralı fatura iptal edilsin mi? Stok ve cari bakiye otomatik ters kayıtla düzeltilecek.`)) return
    withError(async () => {
      await apiClient.post(`/api/sales/invoices/${invoice.id}/cancel-before-gib`)
    }, 'Fatura iptal edilemedi', `${invoice.invoiceNumber} numaralı fatura iptal edildi.`)
  }

  const onMailSend = () => window.alert('E-posta gönderimi bu sürümde simüle edilmemiştir (gerçek e-posta entegrasyonu Faz 2 kapsamındadır).')

  const onDelete = async (invoice: Invoice) => {
    if (!await confirmDialog(`${invoice.invoiceNumber} numaralı taslak fatura silinsin mi?`)) return
    withError(async () => {
      await apiClient.delete(`/api/sales/invoices/${invoice.id}`)
    }, 'Fatura silinemedi', `${invoice.invoiceNumber} numaralı fatura silindi.`)
  }

  const onDuplicate = (invoice: Invoice) =>
    withError(async () => {
      const full = (await apiClient.get<Invoice>(`/api/sales/invoices/${invoice.id}`)).data
      await apiClient.post('/api/sales/invoices', {
        customerId: full.customerId,
        billingAddressId: full.billingAddressId,
        invoiceDate: new Date().toISOString().slice(0, 10),
        paymentType: full.paymentType,
        source: 'STANDARD',
        invoiceProfile: full.invoiceProfile,
        invoiceType: full.invoiceType,
        currency: full.currency,
        notes: full.notes,
        items: full.items.map((it) => ({ ...it, lineTotal: undefined })),
      })
    }, 'Fatura kopyalanamadi', `${invoice.invoiceNumber} numaralı fatura kopyalandı.`)

  const openDetail = async (invoice: Invoice) => {
    // bkz. sınıf yorumu (creditNoteToInvoiceRow) - İade satırlarının GERÇEK bir `/api/sales/
    // invoices/{id}` karşılığı YOKTUR (negatif id sahte); güncel veri `/api/returns/{id}`den
    // çekilip AYNI adaptasyonla gösterilir.
    if (isReturnRow(invoice)) {
      const cn = (await apiClient.get<CreditNote>(`/api/returns/${realCreditNoteId(invoice)}`)).data
      setDetail(creditNoteToInvoiceRow(cn))
      return
    }
    const full = (await apiClient.get<Invoice>(`/api/sales/invoices/${invoice.id}`)).data
    setDetail(full)
  }

  const onPrint = async (invoice: Invoice) => {
    await openDetail(invoice)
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

  // bkz. "İRSALİYE / FATURA / YEVMİYE FİŞİ DÜZENLEME MODLARI..." master prompt bölüm 1 -
  // Salt Okunur fatura formundaki "[Yazdır / e-Belge]" butonu buraya `?invoice_no=...&
  // open_print=1` ile döner; eşleşen fatura yüklenince mevcut Yazdır akışı OTOMATİK tetiklenir.
  useEffect(() => {
    if (searchParams.get('open_print') !== '1' || !invoiceNoFilter || invoices.length === 0) return
    const match = invoices.find((i) => i.invoiceNumber === invoiceNoFilter)
    if (match) onPrint(match)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [invoices, invoiceNoFilter])

  const columns: ColumnDef<Invoice>[] = [
    {
      key: 'invoiceNumber',
      header: 'Fatura No',
      accessor: (i) => i.invoiceNumber,
      filterType: 'text',
      // bkz. kullanıcı geri bildirimi ("tablolarda kolon isimlerinin görünebilmesi için
      // tabloların genişliğini profesyonel bir şekilde ayarla") - eskiden HİÇBİR sütun
      // `width` belirtmiyordu, hepsi eşit `1fr` paylaşıyordu; bu yüzden "Cari" gibi uzun
      // içerikli sütunlar "Tarih"/"Durum" gibi kısa içerikli sütunlarla AYNI genişlikte
      // kalip kırpılıyordu. Aşağıdaki `fr` ağırlıkları gerçek içerik uzunluğuna göre
      // ORANTILI dağıtılır (bkz. DataTable.tsx'teki genel minmax tabanı da ayrıca
      // sütun başlıklarının HİÇBİR ZAMAN kırpılmamasını garanti eder).
      width: 'minmax(140px, 1.1fr)',
      // bkz. "İRSALİYE / FATURA / YEVMİYE FİŞİ DÜZENLEME MODLARI..." master prompt bölüm 1 -
      // eskiden (madde 73) Taslak ise Düzenleme sayfasına, aksi halde AYRI bir Salt Okunur
      // Detay modalına gidilirdi. Artık HER durumda AYNI forma (`?editId=`) gidilir - form
      // sayfası kendisi TASLAK/Salt Okunur ayrımını yapar (bkz. SalesInvoiceFormPage.tsx
      // `isReadOnly`), JournalEntryDetailPage.tsx'teki desenle TUTARLI hale getirildi.
      // bkz. PROGRESS madde 118 bölüm 2 - belge numarası hücreleri TÜM listelerde AYNI
      // `.doc-number-badge` (mor/gri, hafif yuvarlatılmış, tıklanabilir) bileşeni.
      render: (i) => (
        <button
          type="button"
          className="doc-number-badge"
          onClick={() => {
            // bkz. GÖREV bölüm 4 - İade satırları (adapte edilmiş CreditNote) gerçek Fatura
            // Formu'nda düzenlenemez (BAŞKA bir entity/uç nokta) - numaraya tıklama bunlar için
            // mevcut Salt Okunur Detay Modalı'nı açar.
            if (isReturnRow(i)) {
              openDetail(i)
              return
            }
            navigate(`/sales/invoices/form?editId=${i.id}`)
          }}
        >
          {i.invoiceNumber}
        </button>
      ),
    },
    {
      key: 'customer',
      header: 'Cari',
      accessor: (i) => customerName(i.customerId),
      filterType: 'text',
      width: 'minmax(200px, 1.8fr)',
      // bkz. "TABLO, LİNK STİLLERİ VE SIDEBAR HİYERARŞİSİ DÜZELTMELERİ" master promptu
      // bölüm 3 - "Unvan/İsim üzerindeki linkler TAMAMEN KALDIRILACAK, tıklanabilir
      // yönlendirme SADECE Belge/Kayıt Numaralarında (Fatura No vb.) kalacak". Eskiden
      // Cari ismine tıklayınca Salt Okunur cari detayına gidiliyordu (`?readOnly=true`) -
      // bu YÖNLENDİRME KALDIRILDI, `render` de bu yüzden GEREKSİZLEŞTİ - `accessor`ın
      // döndürdüğü düz metin (`customerName`) artık DataTable'ın varsayılan hücre
      // render'ıyla gösteriliyor.
    },
    { key: 'invoiceDate', header: 'Tarih', accessor: (i) => i.invoiceDate, filterType: 'dateRange', width: 'minmax(100px, 0.7fr)' },
    {
      // bkz. "FATURA & İRSALİYE STATÜ SADELEŞTİRMESİ, TABLO SÜTUN REFACTORING, CARİ DETAY VE
      // İADE EKRANLARI TEMİZLİĞİ" master prompt bölüm 2 - eski "Vade" sütunu KALDIRILDI,
      // yerine "Fatura Senaryosu" (gri modern badge) geldi.
      key: 'invoiceProfile',
      header: 'Fatura Senaryosu',
      accessor: (i) => invoiceProfileLabel(i.invoiceProfile),
      filterType: 'text',
      width: 'minmax(170px, 1fr)',
      render: (i) =>
        i.invoiceProfile ? (
          <span className={`status-badge ${invoiceProfileBadgeClass(i.invoiceProfile)}`}>{invoiceProfileLabel(i.invoiceProfile)}</span>
        ) : (
          '-'
        ),
    },
    {
      // bkz. GÖREV bölüm 2 - YENİ "Fatura Tipi" sütunu (renklendirilmiş badge). Gerçek fatura
      // satırlarında `invoiceType` (SATIŞ/TEVKİFAT vb.), İade satırlarında (bkz. `returnRows`
      // ile birleştirilen sentetik satırlar) her zaman "İADE".
      key: 'invoiceType',
      header: 'Fatura Tipi',
      accessor: (i) => INVOICE_TYPE_LABELS[i.invoiceType ?? ''] ?? i.invoiceType ?? '-',
      filterType: 'enum',
      enumOptions: Object.values(INVOICE_TYPE_LABELS),
      width: 'minmax(140px, 0.9fr)',
      render: (i) => (
        <span className={`status-badge ${i.invoiceType === 'IADE' ? 'status-cancelled' : 'status-approved'}`}>
          {INVOICE_TYPE_LABELS[i.invoiceType ?? ''] ?? i.invoiceType ?? '-'}
        </span>
      ),
    },
    {
      key: 'grandTotal',
      header: 'Tutar',
      accessor: (i) => i.grandTotal ?? 0,
      filterType: 'numberRange',
      width: 'minmax(110px, 0.8fr)',
      render: (i) => `${money(i.grandTotal)} ${i.currency ?? 'TRY'}`,
    },
    // bkz. PROGRESS madde 153 - kullanıcı isteği: fatura tablolarına GİB Fatura No + ETTN sütunları.
    {
      key: 'gibInvoiceNumber',
      header: 'GİB Fatura No',
      accessor: (i) => i.gibInvoiceNumber ?? '-',
      width: 'minmax(150px, 1fr)',
    },
    {
      key: 'gibEttn',
      header: 'ETTN',
      accessor: (i) => i.gibEttn ?? '-',
      width: 'minmax(240px, 1.4fr)',
      render: (i) => <span style={{ fontFamily: 'monospace', fontSize: '0.8em' }}>{i.gibEttn ?? '-'}</span>,
    },
    {
      key: 'status',
      header: 'Durum',
      accessor: (i) => statusLabel(i),
      filterType: 'enum',
      enumOptions: Object.values(UI_STATE_LABELS),
      width: 'minmax(150px, 1fr)',
      // bkz. PROGRESS madde 163 - "Cevap Bekleniyor" (henüz GİB'in kesin kararı yok) belgede
      // gerçekte ne olduğu (Kuyrukta / GİB'e İletildi / İşleniyor vb.) kullanıcı GİB REDDETTİ
      // sanıp yanlış anlamasın diye badge'in altında soluk bir alt metinle gösterilir.
      render: (i) => (
        <span>
          <span className={`status-badge ${statusBadgeClass(i)}`}>{statusLabel(i)}</span>
          {i.eInvoiceState === 'CEVAP_BEKLENIYOR' && i.gibStatusMessage && (
            <span className="payment-remaining-hint">{i.gibStatusMessage}</span>
          )}
        </span>
      ),
    },
    {
      // bkz. GÖREV bölüm 3.A (V48) - evrak durumundan (yukarıdaki `status` sütunu) TAMAMEN
      // BAĞIMSIZ, ikinci bir "Ödeme Statüsü" sütunu: AÇIK (kırmızı, kalan borç tutarı badge'in
      // altında soluk bir alt metinle) / KAPALI (yeşil). Salt-okunur - bu sütunda hiçbir
      // manuel değiştirme aksiyonu YOKTUR (bkz. sınıf yorumu InvoicePaymentStatusService).
      key: 'paymentStatus',
      header: 'Ödeme Statüsü',
      accessor: (i) => (i.paymentStatus === 'KAPALI' ? 'Kapalı' : i.paymentStatus === 'ACIK' ? 'Açık' : '-'),
      filterType: 'enum',
      enumOptions: ['Açık', 'Kapalı'],
      width: 'minmax(170px, 1.2fr)',
      render: (i) =>
        i.paymentStatus ? (
          <span>
            <span className={`status-badge ${i.paymentStatus === 'KAPALI' ? 'status-payment-closed' : 'status-payment-open'}`}>
              {i.paymentStatus === 'KAPALI' ? 'Kapalı' : 'Açık'}
            </span>
            {i.paymentStatus === 'ACIK' && <span className="payment-remaining-hint">Kalan: {money(i.remainingBalance)} {i.currency ?? 'TRY'}</span>}
          </span>
        ) : (
          '-'
        ),
    },
    {
      // bkz. PROGRESS madde 118 bölüm 3/4 - eski ayrı "Bağlı İrsaliye" kolonu KALDIRILDI;
      // yerine TÜM listelerde ortak tek "Bağlı Belgeler" kolonu. İlişki yoksa "-", 1 belge →
      // mor tıklanabilir rozet, N belge → "<ilk> +N Belge"; tıklayınca ortak zincir drawer'ı.
      key: 'relatedDocuments',
      header: 'Bağlı Belgeler',
      accessor: (i) => (i.relatedDocuments ?? []).map((d) => d.number).join(', '),
      filterType: 'text',
      width: 'minmax(160px, 1.3fr)',
      render: (i) =>
        isReturnRow(i) ? (
          <span>-</span>
        ) : (
          <RelatedDocsCell docs={i.relatedDocuments} onOpen={() => setChainDrawer({ type: 'SALES_INVOICE', id: i.id! })} />
        ),
    },
  ]

  // bkz. "ERP Muhasebe, Fatura ve İade Yönetimi" master prompt (bölüm 3) - Strict Directional
  // Filtering: URL'deki `invoice_no` parametresi varsa liste SADECE o tekil kayda daraltılır
  // (DataTable'ın kendi genel arama kutusuna GÜVENİLMEZ - tam eşleşme garantisi için burada,
  // ebeveyn seviyesinde filtrelenir).
  const visibleInvoices = invoiceNoFilter ? invoices.filter((i) => i.invoiceNumber === invoiceNoFilter) : invoices

  return (
    <div>
      <PageHeader
        breadcrumb={['Satış Yönetimi', 'İşlemler', 'Giden Faturalar']}
        title="Giden Faturalar"
        badge={{
          icon: FileText,
          text: `${invoices.filter((i) => classify(i) === 'TASLAK').length} Taslak / ${invoices.filter((i) => classify(i) === 'GIB_ONAYLANDI').length} GİB Onayladı`,
        }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem' }}>
            <BulkInvoiceActionsBar selectedIds={selectedIds} invoices={invoices} onDone={load} />
            <IfPageAction action="CREATE">
              <button type="button" className="btn btn-primary" onClick={() => navigate('/sales/invoices/form')}>
                + Fatura Oluştur
              </button>
            </IfPageAction>
          </div>
        }
      />
      {invoiceNoFilter && (
        <p className="form-hint">
          "{invoiceNoFilter}" ile filtreleniyor.{' '}
          <button
            type="button"
            className="btn btn-secondary btn-sm"
            onClick={() => {
              searchParams.delete('invoice_no')
              setSearchParams(searchParams)
            }}
          >
            Filtreyi Kaldır
          </button>
        </p>
      )}
      <DataTable
        rows={visibleInvoices}
        columns={columns}
        getRowId={(i) => i.id!}
        searchPlaceholder="Fatura ara..."
        actionsWidth="260px"
        selectable
        onSelectionChange={setSelectedIds}
        renderRowActions={(invoice) => {
          // bkz. GÖREV bölüm 11 (madde 63) - "Fatura Statü ve Buton Yönetimi State Machine":
          // her durumda görünecek buton kümesi TABLODAKİ gibi KESİN olarak kilitlenir.
          const state = classify(invoice)
          // bkz. GÖREV bölüm 4 - İade satırları (adapte edilmiş CreditNote) gerçek Fatura
          // aksiyon setini (GİB Gönder/İptal/Kopyala vb.) TAŞIMAZ - yalnızca Detay + (Taslaksa)
          // Onayla (madde 76'da inşa edilen `/api/returns/{id}/approve` akışı).
          if (isReturnRow(invoice)) {
            return (
              <div style={{ display: 'flex', gap: '0.15rem', justifyContent: 'flex-end' }}>
                {state === 'TASLAK' && (
                  <button
                    type="button"
                    title="Onayla (Muhasebe Kaydı Oluştur)"
                    onClick={() =>
                      withError(async () => {
                        await apiClient.post(`/api/returns/${realCreditNoteId(invoice)}/approve`)
                      }, 'İade onaylanamadı')
                    }
                  >
                    <CheckCircle2 size={16} />
                  </button>
                )}
              </div>
            )
          }
          const goManualPayment = () =>
            navigate(`/finance/transactions/form?partyType=CUSTOMER&partyId=${invoice.customerId}&invoiceId=${invoice.id}&amount=${invoice.grandTotal}`)
          // bkz. PROGRESS madde 114 bölüm 3 - cari içeride alacaklıysa (balance < 0) önce
          // Mahsup/Manuel seçenek modalı; borçluysa doğrudan manuel tahsilat.
          const custBalance = customers.find((c) => c.id === invoice.customerId)?.balance ?? 0
          const tahsilatEkleButton = (
            <button
              type="button"
              title="Tahsilat Ekle"
              onClick={() => {
                if (custBalance < 0 && (invoice.remainingBalance ?? invoice.grandTotal ?? 0) > 0) {
                  setOffsetInvoice(invoice)
                } else {
                  goManualPayment()
                }
              }}
            >
              <Wallet size={16} />
            </button>
          )
          // bkz. kullanıcının E-Dönüşüm master promptu bölüm 3 - Fatura Statü & Buton Haritası
          // BİREBİR: backend'in türettiği tek, 7 değerli `eInvoiceState`
          // (TASLAK/KAYDEDILDI/ONAYLANDI/CEVAP_BEKLENIYOR/GIB_ONAYLANDI/GIB_REDDEDILDI/
          // IPTAL_EDILDI - bkz. EInvoiceStateResolver.java) okunur; eski `status`/`efaturaStatus`
          // ikilisine dağıtılmış ad-hoc mantık YERİNE tek bir kaynak.
          const eState = invoice.eInvoiceState
          return (
            <div style={{ display: 'flex', gap: '0.15rem', justifyContent: 'flex-end' }}>
              {eState === 'TASLAK' && (
                <>
                  <button type="button" title="Kaydet" onClick={() => onSubmitForApproval(invoice)}>
                    <Save size={16} />
                  </button>
                  <button type="button" title="Kopyala / Yenile" onClick={() => onDuplicate(invoice)}>
                    <Copy size={16} />
                  </button>
                  <button type="button" title="Düzenle" onClick={() => navigate(`/sales/invoices/form?editId=${invoice.id}`)}>
                    <Pencil size={16} />
                  </button>
                  {hasPermission('SALES.INVOICES.DELETE') && (
                    <button type="button" title="Sil" onClick={() => onDelete(invoice)}>
                      <Trash2 size={16} />
                    </button>
                  )}
                </>
              )}
              {eState === 'KAYDEDILDI' && (
                <>
                  <button type="button" title="Onayla" onClick={() => onApprove(invoice)}>
                    <CheckCircle2 size={16} />
                  </button>
                  <button type="button" title="Reddet" onClick={() => onRejectApproval(invoice)}>
                    <XCircle size={16} />
                  </button>
                </>
              )}
              {eState === 'ONAYLANDI' && (
                <>
                  {invoice.efaturaSendError && (
                    <button type="button" title={`Gönderim Hatası: ${invoice.efaturaSendError}`} onClick={() => window.alert(invoice.efaturaSendError)}>
                      <AlertTriangle size={16} />
                    </button>
                  )}
                  {hasPermission('SALES.INVOICES.SEND_GIB') && (
                    <button type="button" title={invoice.efaturaSendError ? 'Tekrar Gönder' : "GİB'e Gönder"} onClick={() => onSendToGib(invoice)}>
                      <Send size={16} />
                    </button>
                  )}
                  {tahsilatEkleButton}
                  <button type="button" title="İptal Et" onClick={() => onCancelBeforeGib(invoice)}>
                    <Ban size={16} />
                  </button>
                </>
              )}
              {eState === 'CEVAP_BEKLENIYOR' && (
                <>
                  <button type="button" title="Sorgula" disabled={sorgulaBusyId === invoice.id} onClick={() => onSorgula(invoice)}>
                    {sorgulaBusyId === invoice.id ? <Loader2 size={16} className="spin" /> : <Search size={16} />}
                  </button>
                  {tahsilatEkleButton}
                </>
              )}
              {eState === 'GIB_ONAYLANDI' && (
                <>
                  <button type="button" title="E-Belge Gör" onClick={() => openEBelge(invoice, false)}>
                    <FileScan size={16} />
                  </button>
                  <button type="button" title="PDF İndir / Yazdır" onClick={() => openEBelge(invoice, true)}>
                    <Download size={16} />
                  </button>
                  <button type="button" title="E-Posta Gönder" onClick={onMailSend}>
                    <Mail size={16} />
                  </button>
                  {tahsilatEkleButton}
                  {/* bkz. madde 61 - İade Et bu tablonun literal listesinde YOK ama önceki
                      görevde inşa edilmiş, çalışan bir özellik; kaldırmak bilinçsiz bir
                      regresyon olurdu - yalnızca gerçekten KESİNLEŞMİŞ (resmi, GİB onaylı)
                      faturalarda anlamlı olduğundan burada KORUNDU (bkz. PROGRESS.md). */}
                  <button type="button" title="İade Et" onClick={() => navigate(`/sales/returns/form?originalInvoiceId=${invoice.id}`)}>
                    <RotateCcw size={16} />
                  </button>
                  <button type="button" title="GiB İptal / İtiraz İşle" onClick={() => onCancel(invoice)}>
                    <XCircle size={16} />
                  </button>
                </>
              )}
              {eState === 'GIB_REDDEDILDI' && (
                <>
                  <button type="button" title={`Hata Mesajı Gör${invoice.efaturaSendError ? ': ' + invoice.efaturaSendError : ''}`} onClick={() => openDetail(invoice)}>
                    <AlertTriangle size={16} />
                  </button>
                  <button type="button" title="Kopyala / Yenile" onClick={() => onDuplicate(invoice)}>
                    <Copy size={16} />
                  </button>
                </>
              )}
              {eState === 'IPTAL_EDILDI' && (
                <button type="button" title="Kopyala / Yenile" onClick={() => onDuplicate(invoice)}>
                  <Copy size={16} />
                </button>
              )}
              {/* bkz. PROGRESS madde 118 bölüm 4 - "Bağlı Belgeler" zincir ikonu (ortak drawer). */}
              <button type="button" title="Bağlı Belgeler" onClick={() => setChainDrawer({ type: 'SALES_INVOICE', id: invoice.id! })}>
                <Link2 size={16} />
              </button>
            </div>
          )
        }}
      />
      {chainDrawer && (
        <RelatedDocumentsDrawer type={chainDrawer.type} id={chainDrawer.id} onClose={() => setChainDrawer(null)} />
      )}
      {detail && (
        <Modal title={`Fatura Detayı - ${detail.invoiceNumber}`} onClose={() => setDetail(null)} wide>
          <div>
            <div style={{ display: 'flex', justifyContent: 'flex-end', marginBottom: '0.5rem' }}>
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                onClick={() => {
                  const inv = detail
                  setDetail(null)
                  // bkz. madde 153 - GİB onaylıysa resmi e-Belge şemasını, değilse iç detay yazdırma.
                  if (inv && classify(inv) === 'GIB_ONAYLANDI') openEBelge(inv, true)
                  else if (inv) onPrint(inv)
                }}
              >
                <Printer size={14} /> Yazdır / PDF (e-Fatura Görüntüle)
              </button>
            </div>
            <div className="form-grid-2">
              <div>
                <strong>Cari:</strong> {customerName(detail.customerId)}
              </div>
              <div>
                <strong>Fatura Tarihi:</strong> {detail.invoiceDate}
              </div>
              <div>
                <strong>Vade Tarihi:</strong> {detail.dueDate ?? '-'}
              </div>
              <div>
                <strong>Fatura Senaryosu / Tipi:</strong> {detail.invoiceProfile ?? '-'} / {detail.invoiceType ?? '-'}
              </div>
              <div>
                <strong>Durum:</strong> <span className={`status-badge ${statusBadgeClass(detail)}`}>{statusLabel(detail)}</span>
                {detail.eInvoiceState === 'CEVAP_BEKLENIYOR' && detail.gibStatusMessage && (
                  <span style={{ marginLeft: '0.4rem', fontSize: '0.8rem', color: 'var(--color-text-muted)' }}>
                    ({detail.gibStatusMessage})
                  </span>
                )}
              </div>
              {detail.approvalRejectionReason && (
                <div style={{ gridColumn: '1 / -1' }}>
                  <strong>Red Gerekçesi:</strong> {detail.approvalRejectionReason}
                </div>
              )}
              <div>
                <strong>GİB ETTN:</strong> {detail.gibEttn ?? '-'}
              </div>
              <div>
                <strong>Müşteri VKN/TCKN:</strong> {detail.customerTaxNumber ?? '-'}
              </div>
              <div>
                <strong>Vergi Dairesi:</strong> {detail.customerTaxOffice ?? '-'}
              </div>
              <div style={{ gridColumn: '1 / -1' }}>
                <strong>Adres:</strong> {detail.billingAddressText ?? '-'}
              </div>
              <div>
                <strong>Para Birimi:</strong> {detail.currency ?? 'TRY'}
              </div>
              {/* bkz. "SERP UI Refactoring, IBAN Bypass & Multi-Despatch Invoicing
               * Architecture" master prompt bölüm 4.3 - "Bağlı İrsaliyeler": eskiden tekil
               * `linkedDeliveryNoteNumber` gösterilirdi; artık TÜMÜ tıklanabilir mavi
               * cross-navigation linkleri olarak listelenir. */}
              {detail.linkedDeliveryNoteNumbers && detail.linkedDeliveryNoteNumbers.length > 0 && (
                <div style={{ gridColumn: '1 / -1' }}>
                  <strong>Bağlı İrsaliyeler:</strong>{' '}
                  {detail.linkedDeliveryNoteNumbers.map((number, idx) => (
                    <span key={idx}>
                      <a
                        href={`/sales/delivery-notes?despatch_no=${encodeURIComponent(number)}`}
                        style={{ color: 'var(--color-primary)' }}
                        onClick={(e) => {
                          e.preventDefault()
                          navigate(`/sales/delivery-notes?despatch_no=${encodeURIComponent(number)}`)
                        }}
                      >
                        {number}
                      </a>
                      {idx < detail.linkedDeliveryNoteNumbers!.length - 1 && ', '}
                    </span>
                  ))}
                </div>
              )}
            </div>
            <table className="items-table" style={{ marginTop: '1rem' }}>
              <thead>
                <tr>
                  <th>Stok Kodu</th>
                  <th>Ürün Adı</th>
                  <th>Miktar</th>
                  <th>Birim</th>
                  <th>Birim Fiyat</th>
                  <th>KDV %</th>
                  <th>KDV Tutarı</th>
                  <th>Tutar</th>
                  {/* bkz. master prompt bölüm 4.2/4.3 - "GELDİĞİ İRSALİYE" sütunu: her satırın
                   * hangi kaynak irsaliyeden geldiği (çoklu irsaliye birleştirmesinde). */}
                  <th>Geldiği İrsaliye</th>
                </tr>
              </thead>
              <tbody>
                {detail.items.map((item, idx) => (
                  <tr key={idx}>
                    <td>{item.stockCode ?? '-'}</td>
                    <td>{item.productName ?? `#${item.productId}`}</td>
                    <td>{item.quantity}</td>
                    <td>{item.unit ?? '-'}</td>
                    <td>{money(item.unitPrice)}</td>
                    <td>{item.vatRate}</td>
                    <td>{money(item.vatAmount)}</td>
                    <td>{money(item.lineTotal)}</td>
                    <td>
                      {item.sourceDespatchNumber ? (
                        <span
                          className="status-badge status-default"
                          style={{ cursor: 'pointer' }}
                          onClick={() => navigate(`/sales/delivery-notes?despatch_no=${encodeURIComponent(item.sourceDespatchNumber!)}`)}
                        >
                          {item.sourceDespatchNumber}
                        </span>
                      ) : (
                        '-'
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
            <div style={{ textAlign: 'right', marginTop: '0.75rem' }}>
              <div>Ara Toplam: {money(detail.netTotal)}</div>
              <div>KDV: {money(detail.vatTotal)}</div>
              <div style={{ fontWeight: 700 }}>Genel Toplam: {money(detail.grandTotal)} {detail.currency ?? 'TRY'}</div>
            </div>
            {detail.notes && (
              <div style={{ marginTop: '0.75rem' }}>
                <strong>Not / Açıklama:</strong> {detail.notes}
              </div>
            )}
          </div>
        </Modal>
      )}
      {eBelgeInvoice && eBelgeInvoice.id != null && (
        <EDocumentViewerModal
          documentType="SALES_INVOICE"
          documentId={eBelgeInvoice.id}
          title={`E-Fatura ${eBelgeInvoice.invoiceNumber}`}
          autoPrint={eBelgeAutoPrint}
          onClose={() => {
            setEBelgeInvoice(null)
            setEBelgeAutoPrint(false)
          }}
          fallback={
            <EInvoiceOfficialTemplate
              invoice={eBelgeInvoice}
              direction="SALES"
              company={companyProfile}
              party={customers.find((c) => c.id === eBelgeInvoice.customerId)}
            />
          }
        />
      )}
      {offsetInvoice && offsetInvoice.customerId != null && (
        <BalanceOffsetModal
          partyType="CUSTOMER"
          partyId={offsetInvoice.customerId}
          partyName={customerName(offsetInvoice.customerId)}
          invoiceId={offsetInvoice.id!}
          invoiceNumber={offsetInvoice.invoiceNumber ?? '-'}
          invoiceRemaining={offsetInvoice.remainingBalance ?? offsetInvoice.grandTotal ?? 0}
          availableCredit={Math.abs(Math.min(0, customers.find((c) => c.id === offsetInvoice.customerId)?.balance ?? 0))}
          onClose={() => setOffsetInvoice(null)}
          onManual={() => {
            const inv = offsetInvoice
            setOffsetInvoice(null)
            navigate(`/finance/transactions/form?partyType=CUSTOMER&partyId=${inv.customerId}&invoiceId=${inv.id}&amount=${inv.grandTotal}`)
          }}
          onDone={() => {
            setOffsetInvoice(null)
            load()
          }}
        />
      )}
    </div>
  )
}
