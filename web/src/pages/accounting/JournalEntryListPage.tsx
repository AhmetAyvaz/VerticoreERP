import { BookOpen, Link2 } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { JournalEntry } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'
import { JournalEntryAccountsCell } from '../../components/JournalEntryAccountsCell'
import { PortalMenu } from '../../components/PortalMenu'
import { RelatedDocumentsDrawer } from '../../components/RelatedDocumentsDrawer'
import { IfPageAction } from '../../components/PermissionGuard'

// bkz. PROGRESS madde 139 - eskiden MUHASEBE > İŞLEMLER altında 4 ayrı sidebar sayfası olan
// dönem sonu operasyonları, tek "İşlemler ▾" dropdown'ında toplandı (sidebar sadeleştirmesi).
// İkon YOK - sade metin (GÖREV bölüm 4).
const PERIOD_END_OPERATIONS = [
  { label: 'Dönem Sonu Kur Değerleme (VUK 280)', route: '/accounting/operations/fx-revaluation' },
  { label: 'Duran Varlık & Amortisman Hesaplama', route: '/accounting/operations/fixed-assets' },
  { label: 'Senet Reeskontu Hesaplama', route: '/accounting/operations/note-rediscount' },
  { label: 'Dönem Sonu Hesap Kapama (Yansıtma Fişleri)', route: '/accounting/operations/period-end-close' },
]

/** bkz. GÖREV bölüm 1 (madde 48) - Fiş Tipi kolonu YALNIZCA yasal türleri gösterir; OTOMATIK
 * (faturadan üretilmiş) fişler kendi "türü" yerine en yakın yasal karşılığıyla (Mahsup Fişi -
 * çift taraflı otomatik postalamalar mahiyeti gereği mahsup niteliğindedir) gösterilir.
 * bkz. "SERP Yevmiye Fişi UI Revizyonu..." master prompt bölüm 2 - eskiden bu satırın yanında
 * küçük bir "[Sistem]" rozeti de gösteriliyordu; GÖREV'in açık isteğiyle TAMAMEN kaldırıldı
 * (uyarı metni artık yalnızca `title` tooltip'inde kalır, satırda görsel gürültü üretmez). */
const LEGAL_TYPE_LABELS: Record<string, string> = {
  ACILIS: 'Açılış Fişi',
  TAHSIL: 'Tahsil Fişi',
  TEDIYE: 'Tediye Fişi',
  MAHSUP: 'Mahsup Fişi',
  KAPANIS: 'Kapanış Fişi',
}
/** bkz. PROGRESS madde 114 bölüm 5 - VUK 225 Smart Routing: artık `voucherType` (100 KASA
 * hesabının Borç/Alacak konumuna göre backend'in belirlediği TAHSIL/TEDIYE/MAHSUP) okunur.
 * `voucherType` yoksa (çok eski kayıt) eski davranışa (OTOMATIK -> Mahsup) düşülür. */
function fisTipiLabel(entry: { voucherType?: string; entryType?: string }): string {
  const t = entry.voucherType ?? entry.entryType
  if (!t || t === 'OTOMATIK') return LEGAL_TYPE_LABELS.MAHSUP
  return LEGAL_TYPE_LABELS[t] ?? t
}

/** bkz. PROGRESS madde 124 bölüm 3 - Fiş Tipi rozetleri artık tipe göre farklı soft renk taşır
 * (Fatura Listesi rozet temasıyla tutarlı). */
const FIS_TIPI_BADGE_CLASS: Record<string, string> = {
  'Mahsup Fişi': 'status-badge-purple',
  'Tahsil Fişi': 'status-badge-green',
  'Tediye Fişi': 'status-badge-red',
  'Açılış Fişi': 'status-badge-blue',
  'Kapanış Fişi': 'status-badge-orange',
}

const REQUIRED_OTOMATIK_WARNING =
  'Bu yevmiye fişi resmi bir faturadan otomatik üretilmiştir; üzerinde manuel değişiklik yapılamaz. ' +
  'Hata durumunda Fatura İptal/Storno süreci işletilmelidir.'

/** PHASE 1 (Muhasebe Altyapısı) - bkz. JournalStatus.java. */
const STATUS_LABELS: Record<string, string> = { DRAFT: 'Taslak', POSTED: 'Kesinleşti', CANCELLED: 'İptal' }
const STATUS_BADGE_CLASS: Record<string, string> = { DRAFT: 'status-draft', POSTED: 'status-approved', CANCELLED: 'status-cancelled' }

/**
 * bkz. GÖREV bölüm 1-2/5.C (madde 47-48) - "Yevmiye Fiş Listesi" entegre mimarisi:
 * eski bağımsız `/accounting/journal-entries/form` oluşturma sayfası KALDIRILDI
 * (bkz. App.tsx/MenuService.java), yerine bu liste + "+ Yeni Yevmiye Fişi"
 * butonuyla açılan Ultra Geniş Drawer (bkz. Drawer.tsx) kondu. e-Fatura GİB
 * onayında otomatik oluşan fişler (bkz. madde 46, `JournalPostingService`)
 * zaten AYNI `journal_entries` tablosuna yazıldığından, bu liste onları da
 * OTOMATİK olarak (küçük "[Sistem]" rozetiyle) gösterir.
 *
 * bkz. GÖREV bölüm 5.C (madde 48) + PHASE 1 (Muhasebe Altyapısı) - "Statü Kısıt Mimarisi"
 * artık İKİ katmanlı: `entryType==OTOMATIK` fişler DAİMA kilitlidir (yalnızca Ters Kayıt/
 * Storno) - madde 48'den DEĞİŞMEDİ. YENİ olarak, manuel fişler artık gerçek bir `status`
 * (DRAFT/POSTED/CANCELLED) taşır: DRAFT düzenlenebilir/silinebilir/postalanabilir (bkz.
 * onPost), POSTED yalnızca Ters Kayıt (Storno) ile düzeltilebilir - raporlara (Mizan/Bilanço/
 * Gelir Tablosu/Muavin) YALNIZCA POSTED fişler dahil edilir (bkz. AccountingReportController).
 *
 * bkz. "İRSALİYE / FATURA / YEVMİYE FİŞİ DÜZENLEME MODLARI..." master prompt bölüm 1 -
 * eskiden Fiş No linki YALNIZCA hafif, salt-okunur bir önizleme Modalı açardı (👁️ Detay
 * ikonu ayrı bir aksiyon olarak asıl düzenleme/inceleme sayfasına yönlendiriyordu). GÖREV'in
 * "FİŞ NO'ya tıklanınca detay/düzenleme ekranına yönlendirilecektir" isteğiyle bu İKİ aksiyon
 * BİRLEŞTİRİLDİ - Fiş No artık DOĞRUDAN `JournalEntryDetailPage.tsx`ye (zaten TASLAK/
 * POSTED-OTOMATIK ayrımını tam olarak uygulayan sayfa, bkz. o dosyanın `editable` mantığı)
 * gider; ayrı, dublicate bir önizleme Modalı (eski `quickView`) KALDIRILDI. 🔗 "Bağlı
 * Belgeler" ikonu (bkz. `traceEntry`) ayrı bir amaca hizmet ettiğinden KORUNDU.
 */
export function JournalEntryListPage() {
  const navigate = useNavigate()
  const [entries, setEntries] = useState<JournalEntry[]>([])
  // bkz. PROGRESS madde 139 - "İşlemler ▾" dropdown'ı (dönem sonu operasyonları).
  const [opsMenuOpen, setOpsMenuOpen] = useState(false)
  const opsTriggerRef = useRef<HTMLButtonElement>(null)
  // bkz. PROGRESS madde 131 (test.md BUG-03) - fetch sessizce başarısız olursa liste "0 Fiş"
  // görünüp kullanıcıyı yanıltıyordu; artık hata görünür kılınır ve yanıt dizi değilse boş sayılır.
  const [loadError, setLoadError] = useState<string | null>(null)
  // bkz. PROGRESS madde 122 bölüm 4 - "Bağlı Belgeler" artık ortak `RelatedDocumentsDrawer`
  // (madde 118 `DocumentChainService` BFS'i): zincir Yevmiye Fişi'nden GERİYE Fatura → Sipariş →
  // Teklif'e kadar eksiksiz. Eski `JournalEntryTraceability` (yalnız Fatura→Yevmiye) kaldırıldı.
  const [traceId, setTraceId] = useState<number | null>(null)

  const load = () => {
    setLoadError(null)
    apiClient
      .get<JournalEntry[]>('/api/accounting/journal-entries')
      .then((res) => {
        setEntries(Array.isArray(res.data) ? res.data : [])
        if (!Array.isArray(res.data)) setLoadError('Sunucu beklenmeyen bir yanıt döndürdü.')
      })
      .catch((err) => {
        setEntries([])
        setLoadError(
          (err?.response?.data as { message?: string })?.message ??
            'Yevmiye fişleri yüklenemedi. Lütfen sayfayı yenileyin.',
        )
      })
  }

  useEffect(load, [])

  const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })


  /** bkz. GÖREV bölüm 1 - "BELGE NO / KAYNAK": kaynak fatura numarasına tıklanınca ilgili
   * Fatura Listesi'ne yönlendirir (bkz. cross-navigation, madde 48 doğrulama maddesi 1). */
  const sourceRoute = (entry: JournalEntry) =>
    entry.sourceEvent?.startsWith('SALES_') ? '/sales/invoices' : entry.sourceEvent?.startsWith('PURCHASE_') ? '/purchases/invoices' : null

  const columns: ColumnDef<JournalEntry>[] = [
    {
      key: 'entryNumber',
      header: 'Fiş No',
      accessor: (e) => e.entryNumber ?? '-',
      filterType: 'text',
      // bkz. PROGRESS madde 119 bölüm 1 - belge numarası ortak MAVİ `.doc-number-badge`.
      render: (e) => (
        <button
          type="button"
          className="doc-number-badge"
          onClick={() => navigate(`/accounting/journal-entries/view/${e.id}`)}
        >
          {e.entryNumber ?? '-'}
        </button>
      ),
    },
    { key: 'entryDate', header: 'Tarih', accessor: (e) => e.entryDate, filterType: 'text' },
    {
      key: 'entryType',
      header: 'Fiş Tipi',
      accessor: (e) => fisTipiLabel(e),
      filterType: 'enum',
      enumOptions: Object.values(LEGAL_TYPE_LABELS),
      render: (e) => (
        <span title={e.entryType === 'OTOMATIK' ? REQUIRED_OTOMATIK_WARNING : undefined}>
          <span className={`status-badge ${FIS_TIPI_BADGE_CLASS[fisTipiLabel(e)] ?? 'status-badge-purple'}`}>
            {fisTipiLabel(e)}
          </span>
        </span>
      ),
    },
    {
      key: 'source',
      header: 'Belge No / Kaynak',
      accessor: (e) => e.sourceDocumentNumber ?? '-',
      filterType: 'text',
      render: (e) => {
        const route = sourceRoute(e)
        if (!e.sourceDocumentNumber || !route) return e.sourceDocumentNumber ?? '-'
        return (
          <button type="button" className="doc-number-badge" onClick={() => navigate(route)}>
            {e.sourceDocumentNumber}
          </button>
        )
      },
    },
    { key: 'description', header: 'Açıklama', accessor: (e) => e.description ?? '-', filterType: 'text' },
    {
      key: 'lineAccountCodes',
      header: 'Satır (Hesaplar)',
      accessor: (e) => (e.lineAccountCodes ?? []).join(', '),
      filterType: 'text',
      // bkz. PROGRESS madde 124 bölüm 4 - hesap kodu rozetleri + göz ikonu (hover özet popover /
      // tıklama ile geniş hesap detay modalı).
      render: (e) => <JournalEntryAccountsCell entry={e} />,
    },
    {
      key: 'total',
      header: 'Tutar',
      width: '140px',
      accessor: (e) => e.totalAmount ?? 0,
      filterType: 'numberRange',
      render: (e) => <strong>{money(e.totalAmount)}</strong>,
    },
    {
      key: 'status',
      header: 'Durum',
      width: '120px',
      accessor: (e) => e.status ?? '-',
      filterType: 'enum',
      enumOptions: ['DRAFT', 'POSTED', 'CANCELLED'],
      enumLabels: STATUS_LABELS,
      render: (e) => <span className={`status-badge ${STATUS_BADGE_CLASS[e.status ?? ''] ?? 'status-default'}`}>{STATUS_LABELS[e.status ?? ''] ?? e.status}</span>,
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe Yönetimi', 'İşlemler', 'Yevmiye Fiş Listesi']}
        title="Yevmiye Fiş Listesi"
        badge={{ icon: BookOpen, text: `Toplam: ${entries.length} Fiş` }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <button ref={opsTriggerRef} type="button" className="btn btn-secondary" onClick={() => setOpsMenuOpen((v) => !v)}>
              İşlemler ▾
            </button>
            <PortalMenu open={opsMenuOpen} anchorRef={opsTriggerRef} onClose={() => setOpsMenuOpen(false)} align="right" minWidth={280}>
              {PERIOD_END_OPERATIONS.map((op) => (
                <button
                  key={op.route}
                  type="button"
                  className="dropdown-item"
                  onClick={() => {
                    setOpsMenuOpen(false)
                    navigate(op.route)
                  }}
                >
                  {op.label}
                </button>
              ))}
            </PortalMenu>
            <IfPageAction action="CREATE">
              <button type="button" className="btn btn-primary" onClick={() => navigate('/accounting/journal-entries/create')}>
                + Yeni Yevmiye Fişi
              </button>
            </IfPageAction>
          </div>
        }
      />
      {loadError && (
        <div className="alert alert-error" style={{ margin: '0 0 1rem' }} role="alert">
          {loadError}{' '}
          <button type="button" className="btn btn-sm" onClick={load}>Yeniden Dene</button>
        </div>
      )}
      <DataTable
        rows={entries}
        columns={columns}
        getRowId={(e) => e.id!}
        searchPlaceholder="Fiş ara..."
        actionsWidth="70px"
        storageKey="table_journal_entries_v2"
        renderRowActions={(entry) => (
          <div style={{ display: 'flex', gap: '0.15rem', justifyContent: 'flex-end' }}>
            <button type="button" title="Bağlı Belgeler" onClick={() => setTraceId(entry.id!)}>
              <Link2 size={16} />
            </button>
          </div>
        )}
      />

      {traceId != null && (
        <RelatedDocumentsDrawer type="JOURNAL_ENTRY" id={traceId} onClose={() => setTraceId(null)} />
      )}
    </div>
  )
}
