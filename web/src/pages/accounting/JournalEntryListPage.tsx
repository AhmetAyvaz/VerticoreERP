import { BookOpen, Eye, Link2 } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { JournalEntry } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Drawer } from '../../components/Drawer'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { JournalEntryForm } from './JournalEntryForm'
import { JournalEntryTraceability } from './JournalEntryTraceability'

/** bkz. GÖREV bölüm 1 (madde 48) - Fiş Tipi kolonu YALNIZCA yasal türleri gösterir; OTOMATIK
 * (faturadan üretilmiş) fişler kendi "türü" yerine en yakın yasal karşılığıyla (Mahsup Fişi -
 * çift taraflı otomatik postalamalar mahiyeti gereği mahsup niteliğindedir) + küçük bir
 * "[Sistem]" rozetiyle gösterilir (bkz. render() - `isSystemGenerated`). */
const LEGAL_TYPE_LABELS: Record<string, string> = {
  ACILIS: 'Açılış Fişi',
  TAHSIL: 'Tahsil Fişi',
  TEDIYE: 'Tediye Fişi',
  MAHSUP: 'Mahsup Fişi',
  KAPANIS: 'Kapanış Fişi',
}
function fisTipiLabel(entryType?: string): string {
  if (!entryType || entryType === 'OTOMATIK') return LEGAL_TYPE_LABELS.MAHSUP
  return LEGAL_TYPE_LABELS[entryType] ?? entryType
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
 * bkz. "ERP Muhasebe, Fatura ve İade Yönetimi" master prompt (bölüm 1) - Aksiyon Rolü
 * Ayrımı: Fiş No linki (bkz. `quickView`) YALNIZCA hafif, salt-okunur bir önizleme açar
 * (üst bilgiler + Borç/Alacak tablosu - fatura/irsaliye/aksiyon YOK); 👁️ Detay ikonu artık
 * `JournalEntryDetailPage.tsx`nin (`/accounting/journal-entries/:id/edit`) ana düzenleme/
 * inceleme sayfasına YÖNLENDİRİR (eskiden bu sayfada inline bir modal açardı); YENİ 🔗
 * "Bağlı Belgeler" ikonu (bkz. `traceEntry`) İzlenebilirlik Drawer'ını (bkz.
 * `JournalEntryTraceability.tsx`) açar. Üç aksiyon üç FARKLI amaca hizmet eder, BİLİNÇLİ
 * olarak birbirine KARIŞTIRILMAZ.
 */
export function JournalEntryListPage() {
  const navigate = useNavigate()
  const [entries, setEntries] = useState<JournalEntry[]>([])
  const [drawerOpen, setDrawerOpen] = useState(false)
  const [editEntry, setEditEntry] = useState<JournalEntry | null>(null)
  /** bkz. sınıf yorumu - Fiş No linkinin açtığı hafif, salt-okunur önizleme (Modal). */
  const [quickView, setQuickView] = useState<JournalEntry | null>(null)
  /** bkz. sınıf yorumu - 🔗 "Bağlı Belgeler" ikonunun açtığı İzlenebilirlik Drawer'ı. */
  const [traceEntry, setTraceEntry] = useState<JournalEntry | null>(null)
  const [error, setError] = useState<string | null>(null)

  const load = () => {
    apiClient.get<JournalEntry[]>('/api/accounting/journal-entries').then((res) => setEntries(res.data))
  }

  useEffect(load, [])

  const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

  const onSaved = () => {
    setDrawerOpen(false)
    setEditEntry(null)
    load()
  }

  const openQuickView = async (entry: JournalEntry) => {
    const full = (await apiClient.get<JournalEntry>(`/api/accounting/journal-entries/${entry.id}`)).data
    setQuickView(full)
  }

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
          style={{ color: 'var(--color-primary)' }}
          onClick={(ev) => {
            ev.preventDefault()
            openQuickView(e)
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
      accessor: (e) => fisTipiLabel(e.entryType),
      filterType: 'enum',
      enumOptions: Object.values(LEGAL_TYPE_LABELS),
      render: (e) => (
        <span>
          <span className="status-badge status-approved">{fisTipiLabel(e.entryType)}</span>
          {e.entryType === 'OTOMATIK' && (
            <span className="status-badge status-default" style={{ marginLeft: '0.3rem', fontSize: '0.7rem' }} title={REQUIRED_OTOMATIK_WARNING}>
              [Sistem]
            </span>
          )}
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
            style={{ color: 'var(--color-primary)' }}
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
          <button
            type="button"
            className="btn btn-primary"
            onClick={() => {
              setEditEntry(null)
              setDrawerOpen(true)
            }}
          >
            + Yeni Yevmiye Fişi
          </button>
        }
      />
      {error && <p className="form-error">{error}</p>}
      <DataTable
        rows={entries}
        columns={columns}
        getRowId={(e) => e.id!}
        searchPlaceholder="Fiş ara..."
        actionsWidth="70px"
        storageKey="table_journal_entries_v2"
        renderRowActions={(entry) => (
          <div style={{ display: 'flex', gap: '0.15rem', justifyContent: 'flex-end' }}>
            <button type="button" title="Detay / Düzenle" onClick={() => navigate(`/accounting/journal-entries/${entry.id}/edit`)}>
              <Eye size={16} />
            </button>
            <button type="button" title="Bağlı Belgeler" onClick={() => openTraceability(entry)}>
              <Link2 size={16} />
            </button>
          </div>
        )}
      />
      {drawerOpen && (
        <Drawer title={editEntry ? `Yevmiye Fişini Düzenle - ${editEntry.entryNumber}` : 'Yeni Yevmiye Fişi'} onClose={() => setDrawerOpen(false)}>
          <JournalEntryForm onSaved={onSaved} editEntry={editEntry ?? undefined} />
        </Drawer>
      )}

      {/* bkz. sınıf yorumu - Fiş No linkinin açtığı HAFİF, SALT-OKUNUR önizleme: yalnızca
          üst bilgiler + Borç/Alacak tablosu. Fatura/İrsaliye gibi harici ticari doküman
          bilgileri BİLİNÇLİ olarak buraya GÖMÜLMEZ (bkz. 🔗 Bağlı Belgeler), aksiyon YOKTUR. */}
      {quickView && (
        <Modal title={`Yevmiye Fişi Detayı - ${quickView.entryNumber}`} onClose={() => setQuickView(null)} wide>
          <div>
            <div className="form-grid-2">
              <div>
                <strong>Fiş No:</strong> {quickView.entryNumber}
              </div>
              <div>
                <strong>Tarih:</strong> {quickView.entryDate}
              </div>
              <div>
                <strong>Tür:</strong> {fisTipiLabel(quickView.entryType)}
                {quickView.entryType === 'OTOMATIK' && (
                  <span className="status-badge status-default" style={{ marginLeft: '0.3rem', fontSize: '0.7rem' }}>
                    [Sistem]
                  </span>
                )}
              </div>
              <div>
                <strong>Durum:</strong>{' '}
                <span className={`status-badge ${STATUS_BADGE_CLASS[quickView.status ?? ''] ?? 'status-default'}`}>
                  {STATUS_LABELS[quickView.status ?? ''] ?? quickView.status}
                </span>
              </div>
              <div className="form-col-span-2">
                <strong>Genel Açıklama:</strong> {quickView.description ?? '-'}
              </div>
            </div>
            <div className="table-scroll-x" style={{ marginTop: '1rem' }}>
              <table className="items-table">
                <thead>
                  <tr>
                    <th>#</th>
                    <th>Hesap Kodu</th>
                    <th>Hesap Adı</th>
                    <th>Satır Açıklaması</th>
                    <th>Borç</th>
                    <th>Alacak</th>
                  </tr>
                </thead>
                <tbody>
                  {quickView.lines.map((line, idx) => (
                    <tr key={idx}>
                      <td>{idx + 1}</td>
                      <td>{line.accountCode}</td>
                      <td>{line.accountName ?? '-'}</td>
                      <td>{line.description ?? '-'}</td>
                      <td>{money(Number(line.debit) || 0)}</td>
                      <td>{money(Number(line.credit) || 0)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            {(() => {
              const totalDebit = quickView.lines.reduce((s, l) => s + (Number(l.debit) || 0), 0)
              const totalCredit = quickView.lines.reduce((s, l) => s + (Number(l.credit) || 0), 0)
              const balanced = Math.round((totalDebit - totalCredit) * 100) / 100 === 0
              return (
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginTop: '0.75rem' }}>
                  <div>
                    <div>Toplam Borç: {money(totalDebit)}</div>
                    <div>Toplam Alacak: {money(totalCredit)}</div>
                  </div>
                  <span className={`status-badge ${balanced ? 'status-approved' : 'status-cancelled'}`}>
                    {balanced ? '✓ BORÇ / ALACAK EŞİT (DENGELİ)' : '✗ DENGESİZ'}
                  </span>
                </div>
              )
            })()}
            <div className="card-actions" style={{ marginTop: '1rem' }}>
              <button type="button" className="btn btn-secondary" onClick={() => setQuickView(null)}>
                ✖ Kapat
              </button>
            </div>
          </div>
        </Modal>
      )}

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
