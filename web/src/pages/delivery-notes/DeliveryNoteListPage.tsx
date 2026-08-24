import { useEffect, useMemo, useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Customer, DeliveryNote, Invoice, PurchaseInvoice, Supplier } from '../../api/types'
import { AlertTriangle, CheckCircle2, FileText, FileOutput, ListChecks, Loader2, Pencil, Plus, Printer, QrCode, Search, Send, Trash2, Truck, XCircle } from 'lucide-react'
import type { CompanyProfile, Product } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Drawer } from '../../components/Drawer'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { todayLocalDate } from '../../utils/date'
import { BulkDeliveryNoteActionsBar } from './BulkDeliveryNoteActionsBar'
import { EDespatchOfficialTemplate } from './EDespatchOfficialTemplate'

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
type DespatchUiState =
  | 'TASLAK'
  | 'ONAY_BEKLIYOR'
  | 'GONDERIME_HAZIR'
  | 'YOLDA_ALICI_ONAYI_BEKLENIYOR'
  | 'KABUL_EDILDI'
  | 'KISMI_KABUL'
  | 'REDDEDILDI'
  | 'FATURALASTIRILDI'
  | 'IPTAL'

function classifyDespatch(note: DeliveryNote): DespatchUiState {
  if (note.status === 'CANCELLED') return 'IPTAL'
  if (note.status === 'INVOICED') return 'FATURALASTIRILDI'
  return (note.state as DespatchUiState) ?? 'TASLAK'
}

const DESPATCH_STATE_LABELS: Record<DespatchUiState, string> = {
  TASLAK: 'Taslak',
  ONAY_BEKLIYOR: 'Onay Bekliyor',
  GONDERIME_HAZIR: 'Gönderime Hazır',
  YOLDA_ALICI_ONAYI_BEKLENIYOR: 'Yolda / Alıcı Onayı Bekleniyor',
  KABUL_EDILDI: 'Kabul Edildi',
  KISMI_KABUL: 'Kısmi Kabul',
  REDDEDILDI: 'Reddedildi',
  FATURALASTIRILDI: 'Faturalaştırıldı',
  IPTAL: 'İptal Edildi',
}
const DESPATCH_STATE_BADGE_CLASS: Record<DespatchUiState, string> = {
  TASLAK: 'status-draft',
  ONAY_BEKLIYOR: 'status-default',
  GONDERIME_HAZIR: 'status-default',
  YOLDA_ALICI_ONAYI_BEKLENIYOR: 'status-default',
  KABUL_EDILDI: 'status-approved',
  KISMI_KABUL: 'status-draft',
  REDDEDILDI: 'status-cancelled',
  FATURALASTIRILDI: 'status-approved',
  IPTAL: 'status-cancelled',
}

/** bkz. GÖREV bölüm 3 "Frontend Action Matrix" - Taslak'ta Yazdır/GİB'e Gönder/İptal Et YOKTUR
 * (yalnızca Kaydet/Onaya Gönder/Sil); Yazdır DİĞER tüm durumlarda (Kabul Edildi'nin "Karekod/
 * PDF İndir"i dahil, bkz. renderRowActions) baseline bir aksiyondur. İptal Et yalnızca HENÜZ
 * sonuçlanmamış (Onay Bekliyor/Gönderime Hazır/Yolda) durumlarda anlamlıdır - sonuçlanmış
 * (Kabul Edildi/Kısmi Kabul/Reddedildi) durumların KENDİ özel çözüm aksiyonları vardır. */
function canPrint(state: DespatchUiState): boolean {
  return state !== 'TASLAK' && state !== 'KABUL_EDILDI'
}
function canCancelDespatch(state: DespatchUiState): boolean {
  return state === 'ONAY_BEKLIYOR' || state === 'GONDERIME_HAZIR' || state === 'YOLDA_ALICI_ONAYI_BEKLENIYOR'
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
  const [error, setError] = useState<string | null>(null)
  const [selectedIds, setSelectedIds] = useState<Set<string | number>>(new Set())
  const [detail, setDetail] = useState<DeliveryNote | null>(null)
  const [printMode, setPrintMode] = useState(false)
  // bkz. sınıf yorumu - "Sorgula UX Kuralı": tıklanan satırın id'si burada tutulur, buton
  // ANINDA (senkron) disabled+spinner olur - double-click/mükerrer istek KESİN engellenir.
  const [sorgulaLoadingIds, setSorgulaLoadingIds] = useState<Set<number>>(new Set())
  // bkz. bölüm 13 - "Hatalı/Eksik Listesi" Drawer'ı (700px).
  const [discrepancyNote, setDiscrepancyNote] = useState<DeliveryNote | null>(null)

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

  /** bkz. sınıf yorumu "Sorgula UX Kuralı" - TEK async çağrı, Modal/seçim YOK. `note.id`
   * `sorgulaLoadingIds`e SENKRON olarak eklenir (bu fonksiyonun İLK satırı, herhangi bir
   * `await`ten ÖNCE) - böylece hızlı art arda tıklamalarda İKİNCİ tıklama daha React state
   * güncellemesi/re-render OLMADAN bile bu `if` kontrolüne takılıp HİÇBİR şey yapmaz. */
  const onSorgula = async (note: DeliveryNote) => {
    if (note.id == null || sorgulaLoadingIds.has(note.id)) return
    setSorgulaLoadingIds((prev) => new Set(prev).add(note.id!))
    setError(null)
    try {
      await apiClient.post(`/api/delivery-notes/${note.id}/sorgula`)
      const res = await apiClient.get<DeliveryNote[]>('/api/delivery-notes', { params: { direction } })
      setNotes(res.data)
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Sorgu işlenemedi')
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

  const openDetail = (note: DeliveryNote) => setDetail(note)

  // bkz. "İRSALİYE / FATURA / YEVMİYE FİŞİ DÜZENLEME MODLARI..." master prompt bölüm 1 -
  // Salt Okunur form sayfasındaki "[Yazdır / e-Belge]" butonu buraya `?despatch_no=...&
  // open_ebelge=1` ile döner; eşleşen kayıt yüklenince e-Belge modalı OTOMATİK açılır
  // (mevcut `despatch_no` cross-navigation filtresiyle AYNI parametre, yeni bir uç nokta/
  // state GEREKMEDİ).
  useEffect(() => {
    if (searchParams.get('open_ebelge') !== '1' || !despatchNoFilter || notes.length === 0) return
    const match = notes.find((n) => n.deliveryNoteNumber === despatchNoFilter)
    if (match) openDetail(match)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [notes, despatchNoFilter])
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
        setError(combinationGuardError)
        return
      }
      await apiClient.post(convertEndpoint, {
        deliveryNoteIds: [...selectedIds],
        invoiceDate: todayLocalDate(),
      })
      setSelectedIds(new Set())
      setInvoicingModalOpen(false)
      navigate(invoiceListRoute)
    }, 'Secilen irsaliyeler birlestirilemedi')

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
    }, 'Secilen irsaliyeler ayri ayri faturalandirilamadi')

  const columns: ColumnDef<DeliveryNote>[] = useMemo(
    () => [
      {
        key: 'deliveryNoteNumber',
        header: 'Irsaliye No',
        accessor: (n) => n.deliveryNoteNumber,
        filterType: 'text',
        // bkz. "İRSALİYE / FATURA / YEVMİYE FİŞİ DÜZENLEME MODLARI..." master prompt bölüm 1 -
        // eskiden (madde 73) Taslak ise Düzenleme sayfasına, aksi halde AYRI bir Salt Okunur
        // Detay modalına gidilirdi. Artık HER durumda AYNI forma (`?editId=`) gidilir - form
        // sayfası kendisi TASLAK/Salt Okunur ayrımını yapar (bkz. DeliveryNoteFormPage.tsx
        // `isReadOnly`), JournalEntryDetailPage.tsx'teki desenle TUTARLI hale getirildi.
        render: (n) => (
          <a
            href="#"
            className="table-link"
            onClick={(e) => {
              e.preventDefault()
              navigate(`${formRoute}?editId=${n.id}`)
            }}
          >
            {n.deliveryNoteNumber}
          </a>
        ),
      },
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

  // bkz. sınıf yorumu - "sent" modu yalnızca GİB'e fiilen gönderilmiş (state artık TASLAK/
  // ONAY_BEKLIYOR/GONDERIME_HAZIR DEĞİL) kayıtları gösterir.
  const sentNotes = notes.filter((n) => n.state && !['TASLAK', 'ONAY_BEKLIYOR', 'GONDERIME_HAZIR'].includes(n.state))
  const baseRows = mode === 'sent' ? sentNotes : notes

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
            ? { icon: Truck, text: `${sentNotes.filter((n) => n.state === 'KISMI_KABUL').length} Kısmi Kabul / ${sentNotes.length} Toplam` }
            : { icon: Truck, text: `${notes.filter((n) => n.status === 'OPEN').length} Acik / ${notes.length} Toplam` }
        }
        actions={
          mode === 'sent' ? undefined : (
            <div style={{ display: 'flex', gap: '0.5rem' }}>
              <BulkDeliveryNoteActionsBar selectedIds={selectedIds} onDone={load} />
              {canInvoiceSelection && (
                <button type="button" className="btn btn-secondary" onClick={() => setInvoicingModalOpen(true)}>
                  Toplu Faturalaştır ({selectedOpenNotes.length})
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
          // bkz. GÖREV bölüm 3 "Frontend Action Matrix" - bu render GÖREV'in tablosunu BİREBİR
          // kilitler: her durumda YALNIZCA o satırda listelenen aksiyonlar görünür (+ Detay -
          // tabloda hiç geçmeyen, veri değiştirmeyen evrensel bir görüntüleme aksiyonu).
          const state = classifyDespatch(n)
          const isOpen = n.status === 'OPEN'
          const sorgulaLoading = n.id != null && sorgulaLoadingIds.has(n.id)
          return (
            <div style={{ display: 'flex', gap: '0.15rem', justifyContent: 'flex-end', flexWrap: 'wrap' }}>
              {/* bkz. master prompt bölüm 4 - eski "Detay" (göz ikonu) aksiyonu, resmi GİB
               * e-İrsaliye şablonunu açan "e-Belge" (belge ikonu) aksiyonuyla DEĞİŞTİRİLDİ. */}
              <button type="button" title="e-Belge" onClick={() => openDetail(n)}>
                <FileText size={16} />
              </button>
              {/* TASLAK: Onaya Gönder, Düzenle, Sil. */}
              {state === 'TASLAK' && (
                <button type="button" title="Onaya Gönder" onClick={() => onSubmitForApproval(n)}>
                  <Send size={16} />
                </button>
              )}
              {/* ONAY_BEKLIYOR: Onayla, Reddet. */}
              {state === 'ONAY_BEKLIYOR' && (
                <>
                  <button type="button" title="Onayla" onClick={() => onApproveInternal(n)}>
                    <CheckCircle2 size={16} />
                  </button>
                  <button type="button" title="Reddet" onClick={() => onRejectApprovalInternal(n)}>
                    <XCircle size={16} />
                  </button>
                </>
              )}
              {/* GONDERIME_HAZIR: GİB'e Gönder. bkz. "SERP ERP SYSTEM FEATURE ENHANCEMENT..."
               * master prompt bölüm 5 - ikon Fatura Listesi'ndeki (InvoiceListPage.tsx)
               * "GİB'e Gönder" ile BİREBİR aynı (lucide `Send`) olacak şekilde değiştirildi
               * (eskiden `QrCode` idi - Karekod/PDF İndir aksiyonuyla karışıyordu). */}
              {state === 'GONDERIME_HAZIR' && (
                <button type="button" title="GİB'e Gönder" onClick={() => onSendToGib(n)}>
                  <Send size={16} />
                </button>
              )}
              {/* YOLDA_ALICI_ONAYI_BEKLENIYOR: Sorgula (Strict Async & Click Guard - disabled+spinner). */}
              {state === 'YOLDA_ALICI_ONAYI_BEKLENIYOR' && (
                <button type="button" title="Sorgula" disabled={sorgulaLoading} onClick={() => onSorgula(n)}>
                  {sorgulaLoading ? <Loader2 size={16} className="spin" /> : <Search size={16} />}
                </button>
              )}
              {/* KABUL_EDILDI: Faturalaştır, Karekod/PDF İndir. */}
              {state === 'KABUL_EDILDI' && (
                <>
                  <button type="button" title="Faturalaştır" onClick={() => onFaturalastir(n)}>
                    <FileOutput size={16} />
                  </button>
                  <button type="button" title="Karekod / PDF İndir" onClick={() => onPrint(n)}>
                    <QrCode size={16} />
                  </button>
                </>
              )}
              {/* KISMI_KABUL: Hatalı/Eksik Listesini Gör, Faturalaştır (Kabul Edilenler). */}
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
              {/* REDDEDILDI: Yeni İrsaliye Oluştur. */}
              {state === 'REDDEDILDI' && (
                <button type="button" title="Yeni İrsaliye Oluştur" onClick={() => onCreateFromRejected(n)}>
                  <Plus size={16} />
                </button>
              )}
              {/* Baseline (Taslak/Kabul Edildi DIŞINDaki tüm durumlarda): Yazdır. */}
              {canPrint(state) && (
                <button type="button" title="Yazdır / PDF" onClick={() => onPrint(n)}>
                  <Printer size={16} />
                </button>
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
            </div>
          )
        }}
      />
      {/* bkz. master prompt bölüm 4 - eski basit "Irsaliye Detayi" modalı, resmi GİB e-İrsaliye
       * görsel şablonuyla DEĞİŞTİRİLDİ (bkz. EDespatchOfficialTemplate.tsx). Bu modal AYNI
       * ZAMANDA "e-İRSALİYE..." master prompt bölüm 4.B'nin (madde 73) TASLAK-olmayan
       * kayıtlarda numaraya tıklayınca açtığı salt-okunur görünümdür - iki aksiyon artık AYNI,
       * daha zengin şablonu paylaşır. */}
      {detail && (
        <Modal title={`e-İrsaliye - ${detail.deliveryNoteNumber}`} onClose={() => setDetail(null)} wide>
          <div>
            {(detail.originalDeliveryNoteId || (detail.status === 'INVOICED' && detail.linkedInvoiceNumber)) && (
              <div className="no-print" style={{ marginBottom: 'var(--space-3)', fontSize: '0.85rem' }}>
                {detail.originalDeliveryNoteId && (
                  <div>
                    <strong>Kopyalandığı İrsaliye:</strong> #{detail.originalDeliveryNoteId}
                  </div>
                )}
                {detail.status === 'INVOICED' && detail.linkedInvoiceNumber && (
                  <div>
                    <strong>Fatura No:</strong> {detail.linkedInvoiceNumber}{' '}
                    <button type="button" className="btn btn-secondary btn-sm" onClick={() => navigate(invoiceListRoute)}>
                      Faturaya Git
                    </button>
                  </div>
                )}
              </div>
            )}
            <EDespatchOfficialTemplate
              note={detail}
              direction={direction}
              company={companyProfile}
              party={parties.find((p) => p.id === detail.partyId)}
              products={products}
            />
          </div>
        </Modal>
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
    </div>
  )
}
