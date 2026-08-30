import { BookOpen, Link2 } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { JournalEntry } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Drawer } from '../../components/Drawer'
import { PageHeader } from '../../components/PageHeader'
import { JournalEntryTraceability } from './JournalEntryTraceability'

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
  /** bkz. sınıf yorumu - 🔗 "Bağlı Belgeler" ikonunun açtığı İzlenebilirlik Drawer'ı. */
  const [traceEntry, setTraceEntry] = useState<JournalEntry | null>(null)

  const load = () => {
    apiClient.get<JournalEntry[]>('/api/accounting/journal-entries').then((res) => setEntries(res.data))
  }

  useEffect(load, [])

  const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

  const openTraceability = async (entry: JournalEntry) => {
    const full = (await apiClient.get<JournalEntry>(`/api/accounting/journal-entries/${entry.id}`)).data
    setTraceEntry(full)
  }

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
      render: (e) => (
        <a
          href="#"
          className="table-link"
          onClick={(ev) => {
            ev.preventDefault()
            navigate(`/accounting/journal-entries/view/${e.id}`)
          }}
        >
          {e.entryNumber ?? '-'}
        </a>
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
          <span className="status-badge status-approved">{fisTipiLabel(e)}</span>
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
          <a
            href={route}
            className="table-link"
            onClick={(ev) => {
              ev.preventDefault()
              navigate(route)
            }}
          >
            {e.sourceDocumentNumber}
          </a>
        )
      },
    },
    { key: 'description', header: 'Açıklama', accessor: (e) => e.description ?? '-', filterType: 'text' },
    {
      key: 'lineAccountCodes',
      header: 'Satır (Hesaplar)',
      accessor: (e) => (e.lineAccountCodes ?? []).join(', '),
      filterType: 'text',
      render: (e) => (
        <span style={{ display: 'flex', gap: '0.25rem', flexWrap: 'wrap' }}>
          {(e.lineAccountCodes ?? []).map((code, idx) => (
            <span key={idx} className="status-badge status-default" style={{ fontSize: '0.72rem' }}>
              {code}
            </span>
          ))}
        </span>
      ),
    },
    {
      key: 'total',
      header: 'Tutar',
      accessor: (e) => e.totalAmount ?? 0,
      filterType: 'numberRange',
      render: (e) => <strong>{money(e.totalAmount)}</strong>,
    },
    {
      key: 'status',
      header: 'Durum',
      accessor: (e) => e.status ?? '-',
      filterType: 'enum',
      enumOptions: ['DRAFT', 'POSTED', 'CANCELLED'],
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
          <button type="button" className="btn btn-primary" onClick={() => navigate('/accounting/journal-entries/create')}>
            + Yeni Yevmiye Fişi
          </button>
        }
      />
      <DataTable
        rows={entries}
        columns={columns}
        getRowId={(e) => e.id!}
        searchPlaceholder="Fiş ara..."
        actionsWidth="70px"
        storageKey="table_journal_entries_v2"
        renderRowActions={(entry) => (
          <div style={{ display: 'flex', gap: '0.15rem', justifyContent: 'flex-end' }}>
            <button type="button" title="Bağlı Belgeler" onClick={() => openTraceability(entry)}>
              <Link2 size={16} />
            </button>
          </div>
        )}
      />

      {/* bkz. sınıf yorumu - 🔗 "Bağlı Belgeler" ikonunun açtığı 700px İzlenebilirlik
          Drawer'ı (bkz. JournalEntryTraceability.tsx). */}
      {traceEntry && (
        <Drawer width="700px" title={`Bağlı Belgeler - ${traceEntry.entryNumber}`} onClose={() => setTraceEntry(null)}>
          <JournalEntryTraceability entry={traceEntry} />
        </Drawer>
      )}
    </div>
  )
}
