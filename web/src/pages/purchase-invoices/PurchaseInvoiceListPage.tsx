import { confirmDialog } from '../../components/ConfirmDialog'
import { useEffect, useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { CompanyProfile, CreditNote, Invoice, PurchaseInvoice, Supplier } from '../../api/types'
import { AlertTriangle, Ban, CheckCircle2, Copy, FileScan, FileText, Link2, Loader2, Mail, Pencil, Printer, RotateCcw, Save, Search, Send, Trash2, Wallet, XCircle } from 'lucide-react'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { BalanceOffsetModal } from '../../components/BalanceOffsetModal'
import { EDocumentViewerModal } from '../../components/EDocumentViewerModal'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { RelatedDocsCell, RelatedDocumentsDrawer } from '../../components/RelatedDocumentsDrawer'
import { EInvoiceOfficialTemplate } from '../sales-invoices/EInvoiceOfficialTemplate'
import { useMasterData } from '../../hooks/useMasterData'
import { usePermissions } from '../../hooks/usePermissions'
import { useNotification } from '../../layout/NotificationContext'
import { IfPageAction } from '../../components/PermissionGuard'

/** bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP VE FİNANS MODÜLÜ SYSTEM REFACTORING" bölüm 2 -
 * EInvoiceOfficialTemplate.tsx (Satış Fatura Listesi'nin resmi e-Belge şablonu) burada da
 * "aynısı" olarak kullanılır; bileşen `Invoice` tipine göre yazıldığından (bkz. o dosyanın sınıf
 * yorumu), `PurchaseInvoice`nin YAPISAL OLARAK BENZER ama ayrı alan adlarına sahip (`supplierId`
 * vs `customerId`, iskonto alanları YOK vb.) şekli, `creditNoteToInvoiceRow` ile AYNI ilkeyle
 * (bu dosyanın kendi adaptör deseni) minimal bir `Invoice`-uyumlu nesneye çevrilir. */
function purchaseInvoiceToEBelgeShape(pi: PurchaseInvoice): Invoice {
  return {
    ...pi,
    customerId: pi.supplierId,
    customerTaxNumber: pi.supplierTaxNumber,
    customerTaxOffice: pi.supplierTaxOffice,
    items: pi.items.map((it) => ({ ...it, discount1: 0, discount2: 0 })),
  }
}

/** bkz. "FATURA & İRSALİYE STATÜ SADELEŞTİRMESİ, TABLO SÜTUN REFACTORING, CARİ DETAY VE İADE
 * EKRANLARI TEMİZLİĞİ" master prompt bölüm 1 - InvoiceListPage.tsx (Satış) ile SİMETRİK
 * sadeleşme (bkz. o dosyanın sınıf yorumu - `status`/`efaturaStatus` BİLİNÇLİ olarak
 * DEĞİŞTİRİLMEDİ, yalnızca DERIVE edilen UI durumu 5 değere indirildi). */
// bkz. kullanıcının E-Dönüşüm master promptu bölüm 3 - Fatura Statü Haritası BİREBİR
// (InvoiceListPage.tsx / EInvoiceStateResolver ile AYNI 7 değer).
type InvoiceUiState = 'TASLAK' | 'KAYDEDILDI' | 'ONAYLANDI' | 'CEVAP_BEKLENIYOR' | 'GIB_ONAYLANDI' | 'GIB_REDDEDILDI' | 'IPTAL_EDILDI'

function classify(invoice: PurchaseInvoice): InvoiceUiState {
  // bkz. PROGRESS madde 153 / InvoiceListPage.tsx classify() - yalnızca İADE SATIRLARI (adapte
  // CreditNote, id<0) 2 durumludur; gerçek İADE tipli Invoice e-Fatura yaşam döngüsü taşır.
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
  CEVAP_BEKLENIYOR: 'status-default status-pulse',
  GIB_ONAYLANDI: 'status-approved',
  GIB_REDDEDILDI: 'status-cancelled',
  IPTAL_EDILDI: 'status-cancelled',
}

const INVOICE_TYPE_LABELS: Record<string, string> = {
  SATIS: 'Satın Alma',
  IADE: 'İade',
  TEVKIFAT: 'Tevkifat',
}

/** bkz. InvoiceListPage.tsx'teki AYNI adaptasyon (isReturnRow/realCreditNoteId/
 * creditNoteToInvoiceRow) - SATIN ALMA tarafı simetriği. */
function isReturnRow(invoice: PurchaseInvoice): boolean {
  return (invoice.id ?? 0) < 0
}
function realCreditNoteId(invoice: PurchaseInvoice): number {
  return -(invoice.id ?? 0)
}
function creditNoteToInvoiceRow(cn: CreditNote): PurchaseInvoice {
  return {
    id: cn.id ? -cn.id : undefined,
    companyId: cn.companyId,
    invoiceNumber: cn.creditNoteNumber,
    supplierId: cn.partyType === 'SUPPLIER' ? cn.partyId : undefined,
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

export function PurchaseInvoiceListPage() {
  const navigate = useNavigate()
  const [searchParams, setSearchParams] = useSearchParams()
  const invoiceNoFilter = searchParams.get('invoice_no')
  const [invoices, setInvoices] = useState<PurchaseInvoice[]>([])
  const [suppliers, setSuppliers] = useState<Supplier[]>([])
  // bkz. PROGRESS madde 114 bölüm 3 - "Ödeme Ekle"de cari alacaklıysa Mahsup/Manuel modalı.
  const [offsetInvoice, setOffsetInvoice] = useState<PurchaseInvoice | null>(null)
  const [companyProfile, setCompanyProfile] = useState<CompanyProfile | null>(null)
  const { showNotification } = useNotification()
  const [detail, setDetail] = useState<PurchaseInvoice | null>(null)
  const [printMode, setPrintMode] = useState(false)
  // bkz. InvoiceListPage.tsx'teki AYNI GÖREV bölüm 2 çözümü.
  const [eBelgeInvoice, setEBelgeInvoice] = useState<PurchaseInvoice | null>(null)
  const openEBelge = (invoice: PurchaseInvoice) => setEBelgeInvoice(invoice)
  // bkz. PROGRESS madde 118 bölüm 4 - ortak "Bağlı Belgeler" zincir drawer'ı.
  const [chainDrawer, setChainDrawer] = useState<{ type: string; id: number } | null>(null)
  const { hasPermission } = usePermissions()

  // bkz. InvoiceListPage.tsx'teki AYNI GÖREV bölüm 2 çözümü (master-data tabanlı senaryo
  // etiketi).
  const { items: invoiceProfileItems } = useMasterData('INVOICE_PROFILE')
  const invoiceProfileLabel = (code?: string) => {
    if (!code) return '-'
    const match = invoiceProfileItems.find((it) => it.code === code)
    return match ? match.name : code
  }

  /** bkz. InvoiceListPage.tsx'teki AYNI "Ortak Fatura Listesi ve Akış Mantığı" (master prompt
   * bölüm 4) - İade Listesi (ReturnListPage.tsx) KALDIRILDI, iadeler burada `Fatura Tipi=İADE`
   * etiketiyle görünür. */
  const load = () => {
    Promise.all([
      apiClient.get<PurchaseInvoice[]>('/api/purchases/invoices').then((res) => res.data),
      apiClient.get<CreditNote[]>('/api/returns', { params: { direction: 'PURCHASE' } }).then((res) => res.data),
    ]).then(([realInvoices, returns]) => {
      setInvoices([...realInvoices, ...returns.map(creditNoteToInvoiceRow)])
    })
  }

  useEffect(() => {
    load()
    apiClient.get<Supplier[]>('/api/purchases/suppliers').then((res) => setSuppliers(res.data))
    apiClient.get<CompanyProfile>('/api/company/profile').then((res) => setCompanyProfile(res.data))
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  const supplierName = (id?: number) => suppliers.find((s) => s.id === id)?.companyName ?? (id ? `#${id}` : '-')

  const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

  const statusBadgeClass = (invoice: PurchaseInvoice) => UI_STATE_BADGE_CLASS[classify(invoice)]
  const statusLabel = (invoice: PurchaseInvoice) => UI_STATE_LABELS[classify(invoice)]

  const withError = async (action: () => Promise<void>, fallback: string, successMessage?: string) => {
    try {
      await action()
      if (successMessage) showNotification({ type: 'success', title: 'Başarılı', message: successMessage })
      load()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Hata', message: err.response?.data?.message ?? fallback })
    }
  }

  const onSubmitForApproval = (invoice: PurchaseInvoice) =>
    withError(async () => {
      await apiClient.post(`/api/purchases/invoices/${invoice.id}/submit-for-approval`)
    }, 'Fatura onaya gönderilemedi', `${invoice.invoiceNumber} numaralı fatura onaya gönderildi.`)

  const onApprove = (invoice: PurchaseInvoice) =>
    withError(async () => {
      await apiClient.post(`/api/purchases/invoices/${invoice.id}/approve`)
    }, 'Fatura onaylanamadı', `${invoice.invoiceNumber} numaralı fatura onaylandı.`)

  const onRejectApproval = (invoice: PurchaseInvoice) => {
    const reason = window.prompt(`${invoice.invoiceNumber} numaralı fatura reddediliyor. Gerekçe giriniz:`)
    if (!reason) return
    withError(async () => {
      await apiClient.post(`/api/purchases/invoices/${invoice.id}/reject-approval`, { reason })
    }, 'Fatura reddedilemedi', `${invoice.invoiceNumber} numaralı fatura reddedildi.`)
  }

  /** bkz. InvoiceListPage.tsx onSendToGib ile AYNI - eski ayrı "Sorgula" -&gt;
   * /efatura/inbox yönlendirmesi KALDIRILDI, backend gerçek entegratör gönderimini SENKRON
   * yapar. bkz. GIB_GONDERIM_DENETIM_RAPORU.md BUG-1 - backend entegratör reddinde exception
   * atmaz (HTTP 200 + efaturaSendError), bu yüzden response gövdesi kontrol edilmeden
   * "Başarılı" gösterilemez. */
  const onSendToGib = async (invoice: PurchaseInvoice) => {
    try {
      const resp = await apiClient.post<PurchaseInvoice>(`/api/purchases/invoices/${invoice.id}/send-to-gib`)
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

  /** bkz. InvoiceListPage.tsx onSorgula ile AYNI (E-Dönüşüm master promptu bölüm 3/4). */
  const [sorgulaBusyId, setSorgulaBusyId] = useState<number | null>(null)
  const onSorgula = async (invoice: PurchaseInvoice) => {
    if (invoice.id == null || sorgulaBusyId === invoice.id) return
    setSorgulaBusyId(invoice.id)
    try {
      const resp = await apiClient.post<PurchaseInvoice>(`/api/purchases/invoices/${invoice.id}/sorgula`)
      showNotification({ type: 'success', title: 'Sorgulandı', message: `${invoice.invoiceNumber} numaralı faturanın durumu güncellendi.` })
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

  const onCancel = async (invoice: PurchaseInvoice) => {
    if (!await confirmDialog(`${invoice.invoiceNumber} numaralı fatura iptal edilsin mi? Stok ve cari bakiye otomatik ters kayıtla düzeltilecek.`)) return
    withError(async () => {
      await apiClient.post(`/api/purchases/invoices/${invoice.id}/cancel`)
    }, 'Fatura iptal edilemedi', `${invoice.invoiceNumber} numaralı fatura iptal edildi.`)
  }

  const onCancelBeforeGib = async (invoice: PurchaseInvoice) => {
    if (!await confirmDialog(`${invoice.invoiceNumber} numaralı fatura iptal edilsin mi?`)) return
    withError(async () => {
      await apiClient.post(`/api/purchases/invoices/${invoice.id}/cancel-before-gib`)
    }, 'Fatura iptal edilemedi', `${invoice.invoiceNumber} numaralı fatura iptal edildi.`)
  }

  const onMailSend = () => window.alert('E-posta gönderimi bu sürümde simüle edilmemiştir (gerçek e-posta entegrasyonu Faz 2 kapsamındadır).')

  const onDelete = async (invoice: PurchaseInvoice) => {
    if (!await confirmDialog(`${invoice.invoiceNumber} numaralı taslak fatura silinsin mi?`)) return
    withError(async () => {
      await apiClient.delete(`/api/purchases/invoices/${invoice.id}`)
    }, 'Fatura silinemedi', `${invoice.invoiceNumber} numaralı fatura silindi.`)
  }

  const onDuplicate = (invoice: PurchaseInvoice) =>
    withError(async () => {
      const full = (await apiClient.get<PurchaseInvoice>(`/api/purchases/invoices/${invoice.id}`)).data
      await apiClient.post('/api/purchases/invoices', {
        supplierId: full.supplierId,
        invoiceDate: new Date().toISOString().slice(0, 10),
        invoiceProfile: full.invoiceProfile,
        invoiceType: full.invoiceType,
        currency: full.currency,
        notes: full.notes,
        items: full.items.map((it) => ({ ...it, lineTotal: undefined })),
      })
    }, 'Fatura kopyalanamadi', `${invoice.invoiceNumber} numaralı fatura kopyalandı.`)

  const openDetail = async (invoice: PurchaseInvoice) => {
    if (isReturnRow(invoice)) {
      const cn = (await apiClient.get<CreditNote>(`/api/returns/${realCreditNoteId(invoice)}`)).data
      setDetail(creditNoteToInvoiceRow(cn))
      return
    }
    const full = (await apiClient.get<PurchaseInvoice>(`/api/purchases/invoices/${invoice.id}`)).data
    setDetail(full)
  }

  const onPrint = async (invoice: PurchaseInvoice) => {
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

  const columns: ColumnDef<PurchaseInvoice>[] = [
    {
      key: 'invoiceNumber',
      header: 'Fatura No',
      accessor: (i) => i.invoiceNumber,
      filterType: 'text',
      // bkz. "İRSALİYE / FATURA / YEVMİYE FİŞİ DÜZENLEME MODLARI..." master prompt bölüm 1 -
      // eskiden (madde 73) Taslak ise Düzenleme sayfasına, aksi halde AYRI bir Salt Okunur
      // Detay modalına gidilirdi. Artık HER durumda AYNI forma gidilir - form sayfası
      // kendisi TASLAK/Salt Okunur ayrımını yapar (bkz. PurchaseInvoiceFormPage.tsx `isReadOnly`).
      // bkz. PROGRESS madde 118 bölüm 2 - belge numarası hücreleri ORTAK `.doc-number-badge`.
      render: (i) => (
        <button
          type="button"
          className="doc-number-badge"
          onClick={() => {
            if (isReturnRow(i)) {
              openDetail(i)
              return
            }
            navigate(`/purchases/invoices/form?editId=${i.id}`)
          }}
        >
          {i.invoiceNumber}
        </button>
      ),
    },
    {
      // bkz. "TABLO, LİNK STİLLERİ VE SIDEBAR HİYERARŞİSİ DÜZELTMELERİ" master promptu
      // bölüm 3 - unvan/isim linki KALDIRILDI, düz metin.
      key: 'supplier',
      header: 'Cari',
      accessor: (i) => supplierName(i.supplierId),
      filterType: 'text',
    },
    { key: 'invoiceDate', header: 'Tarih', accessor: (i) => i.invoiceDate, filterType: 'text' },
    {
      key: 'invoiceProfile',
      header: 'Fatura Senaryosu',
      accessor: (i) => invoiceProfileLabel(i.invoiceProfile),
      filterType: 'text',
      render: (i) => (i.invoiceProfile ? <span className="status-badge status-default">{invoiceProfileLabel(i.invoiceProfile)}</span> : '-'),
    },
    {
      key: 'invoiceType',
      header: 'Fatura Tipi',
      accessor: (i) => INVOICE_TYPE_LABELS[i.invoiceType ?? ''] ?? i.invoiceType ?? '-',
      filterType: 'enum',
      enumOptions: Object.values(INVOICE_TYPE_LABELS),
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
      render: (i) => `${money(i.grandTotal)} ${i.currency ?? 'TRY'}`,
    },
    // bkz. PROGRESS madde 153 - kullanıcı isteği: fatura tablolarına GİB Fatura No + ETTN sütunları.
    {
      key: 'gibInvoiceNumber',
      header: 'GİB Fatura No',
      accessor: (i) => i.gibInvoiceNumber ?? '-',
    },
    {
      key: 'gibEttn',
      header: 'ETTN',
      accessor: (i) => i.gibEttn ?? '-',
      render: (i) => <span style={{ fontFamily: 'monospace', fontSize: '0.8em' }}>{i.gibEttn ?? '-'}</span>,
    },
    {
      key: 'status',
      header: 'Durum',
      accessor: (i) => statusLabel(i),
      filterType: 'enum',
      enumOptions: Object.values(UI_STATE_LABELS),
      // bkz. InvoiceListPage.tsx'teki AYNI açıklama - PROGRESS madde 163.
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
      // bkz. InvoiceListPage.tsx'teki AYNI GÖREV bölüm 3.A (V48) çözümü - Ödeme Statüsü.
      key: 'paymentStatus',
      header: 'Ödeme Statüsü',
      accessor: (i) => (i.paymentStatus === 'KAPALI' ? 'Kapalı' : i.paymentStatus === 'ACIK' ? 'Açık' : '-'),
      filterType: 'enum',
      enumOptions: ['Açık', 'Kapalı'],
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
      // TÜM listelerde ortak tek "Bağlı Belgeler" kolonu (zincir drawer'ı açar).
      key: 'relatedDocuments',
      header: 'Bağlı Belgeler',
      accessor: (i) => (i.relatedDocuments ?? []).map((d) => d.number).join(', '),
      filterType: 'text',
      render: (i) =>
        isReturnRow(i) ? (
          <span>-</span>
        ) : (
          <RelatedDocsCell docs={i.relatedDocuments} onOpen={() => setChainDrawer({ type: 'PURCHASE_INVOICE', id: i.id! })} />
        ),
    },
  ]

  // bkz. InvoiceListPage.tsx'teki AYNI Strict Directional Filtering açıklaması.
  const visibleInvoices = invoiceNoFilter ? invoices.filter((i) => i.invoiceNumber === invoiceNoFilter) : invoices

  return (
    <div>
      <PageHeader
        breadcrumb={['Satın Alma Yönetimi', 'İşlemler', 'Gelen Faturalar']}
        title="Gelen Faturalar"
        badge={{
          icon: FileText,
          text: `${invoices.filter((i) => classify(i) === 'TASLAK').length} Taslak / ${invoices.filter((i) => classify(i) === 'GIB_ONAYLANDI').length} GİB Onayladı`,
        }}
        actions={
          <IfPageAction action="CREATE">
            <button type="button" className="btn btn-primary" onClick={() => navigate('/purchases/invoices/form')}>
              + Fatura Oluştur
            </button>
          </IfPageAction>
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
        actionsWidth="240px"
        selectable
        renderRowActions={(invoice) => {
          // bkz. GÖREV bölüm 11 (madde 63) - bkz. InvoiceListPage.tsx'teki AYNI state machine.
          const state = classify(invoice)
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
          // bkz. InvoiceListPage.tsx'teki AYNI açıklama - eInvoiceState (backend
          // EInvoiceStateResolver'dan) TEK kaynak.
          const eState = invoice.eInvoiceState
          // bkz. PROGRESS madde 114 bölüm 3 - tedarikçi içeride alacaklıysa (balance < 0, biz
          // fazla ödeme yaptık) önce Mahsup/Manuel seçenek modalı.
          const suppBalance = suppliers.find((s) => s.id === invoice.supplierId)?.balance ?? 0
          const odemeEkleButton = (
            <button
              type="button"
              title="Ödeme Ekle"
              onClick={() => {
                if (suppBalance < 0 && (invoice.remainingBalance ?? invoice.grandTotal ?? 0) > 0) {
                  setOffsetInvoice(invoice)
                } else {
                  navigate(`/finance/transactions/form?partyType=SUPPLIER&partyId=${invoice.supplierId}&invoiceId=${invoice.id}&amount=${invoice.grandTotal}`)
                }
              }}
            >
              <Wallet size={16} />
            </button>
          )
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
                  <button type="button" title="Düzenle" onClick={() => navigate(`/purchases/invoices/form?editId=${invoice.id}`)}>
                    <Pencil size={16} />
                  </button>
                  {hasPermission('PURCHASE.INVOICES.DELETE') && (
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
                  {hasPermission('PURCHASE.INVOICES.SEND_GIB') && (
                    <button type="button" title={invoice.efaturaSendError ? 'Tekrar Gönder' : "GİB'e Gönder"} onClick={() => onSendToGib(invoice)}>
                      <Send size={16} />
                    </button>
                  )}
                  {odemeEkleButton}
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
                  {odemeEkleButton}
                </>
              )}
              {eState === 'GIB_ONAYLANDI' && (
                <>
                  {/* bkz. kullanıcı talebi - ayrı "PDF İndir / Yazdır" butonu kaldırıldı; e-Belge
                      modalının kendi içinde zaten bir Yazdır/PDF butonu var, ikinci bir "otomatik
                      yazdırarak aç" kısayoluna gerek yoktu (Giden İrsaliye ile AYNI temizlik). */}
                  <button type="button" title="E-Belge" onClick={() => openEBelge(invoice)}>
                    <FileScan size={16} />
                  </button>
                  <button type="button" title="E-Posta Gönder" onClick={onMailSend}>
                    <Mail size={16} />
                  </button>
                  {odemeEkleButton}
                  <button type="button" title="İade Et" onClick={() => navigate(`/purchases/returns/form?originalInvoiceId=${invoice.id}`)}>
                    <RotateCcw size={16} />
                  </button>
                  <button type="button" title="İptal Et" onClick={() => onCancel(invoice)}>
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
              <button type="button" title="Bağlı Belgeler" onClick={() => setChainDrawer({ type: 'PURCHASE_INVOICE', id: invoice.id! })}>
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
              <button type="button" className="btn btn-secondary btn-sm" onClick={() => onPrint(detail)}>
                <Printer size={14} /> Yazdır / PDF
              </button>
            </div>
            <div className="form-grid-2">
              <div>
                <strong>Cari:</strong> {supplierName(detail.supplierId)}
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
                <strong>Tedarikçi VKN/TCKN:</strong> {detail.supplierTaxNumber ?? '-'}
              </div>
              <div>
                <strong>Vergi Dairesi:</strong> {detail.supplierTaxOffice ?? '-'}
              </div>
              <div>
                <strong>Para Birimi:</strong> {detail.currency ?? 'TRY'}
              </div>
              {/* bkz. "SERP UI Refactoring, IBAN Bypass & Multi-Despatch Invoicing
               * Architecture" master prompt bölüm 4.3 - "Bağlı İrsaliyeler" (TÜMÜ). */}
              {detail.linkedDeliveryNoteNumbers && detail.linkedDeliveryNoteNumbers.length > 0 && (
                <div style={{ gridColumn: '1 / -1' }}>
                  <strong>Bağlı İrsaliyeler:</strong>{' '}
                  {detail.linkedDeliveryNoteNumbers.map((number, idx) => (
                    <span key={idx}>
                      <a
                        href={`/purchases/delivery-notes?despatch_no=${encodeURIComponent(number)}`}
                        style={{ color: 'var(--color-primary)' }}
                        onClick={(e) => {
                          e.preventDefault()
                          navigate(`/purchases/delivery-notes?despatch_no=${encodeURIComponent(number)}`)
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
                          onClick={() => navigate(`/purchases/delivery-notes?despatch_no=${encodeURIComponent(item.sourceDespatchNumber!)}`)}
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
      {/* bkz. kullanıcı talebi - eskiden bu modal HER ZAMAN kendi ürettiğimiz yerel şablonu
          (EInvoiceOfficialTemplate) gösteriyordu; artık GERÇEK Uyumsoft kaynaklı belgeyi
          çeken EDocumentViewerModal kullanılıyor (InvoiceListPage.tsx/DeliveryNoteListPage.tsx
          ile AYNI desen) - yerel şablon SADECE resmi HTML henüz gelmediyse fallback olarak
          gösterilir. */}
      {eBelgeInvoice && eBelgeInvoice.id != null && (
        <EDocumentViewerModal
          documentType="PURCHASE_INVOICE"
          documentId={eBelgeInvoice.id}
          title={`E-Fatura ${eBelgeInvoice.invoiceNumber}`}
          onClose={() => setEBelgeInvoice(null)}
          fallback={
            <EInvoiceOfficialTemplate
              invoice={purchaseInvoiceToEBelgeShape(eBelgeInvoice)}
              direction="PURCHASE"
              company={companyProfile}
              party={suppliers.find((s) => s.id === eBelgeInvoice.supplierId)}
            />
          }
        />
      )}
      {offsetInvoice && offsetInvoice.supplierId != null && (
        <BalanceOffsetModal
          partyType="SUPPLIER"
          partyId={offsetInvoice.supplierId}
          partyName={supplierName(offsetInvoice.supplierId)}
          invoiceId={offsetInvoice.id!}
          invoiceNumber={offsetInvoice.invoiceNumber ?? '-'}
          invoiceRemaining={offsetInvoice.remainingBalance ?? offsetInvoice.grandTotal ?? 0}
          availableCredit={Math.abs(Math.min(0, suppliers.find((s) => s.id === offsetInvoice.supplierId)?.balance ?? 0))}
          onClose={() => setOffsetInvoice(null)}
          onManual={() => {
            const inv = offsetInvoice
            setOffsetInvoice(null)
            navigate(`/finance/transactions/form?partyType=SUPPLIER&partyId=${inv.supplierId}&invoiceId=${inv.id}&amount=${inv.grandTotal}`)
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
