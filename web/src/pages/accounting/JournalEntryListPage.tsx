import { BookOpen, CheckCircle2, Eye, Pencil, Printer, RotateCcw, Trash2 } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { JournalEntry } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Drawer } from '../../components/Drawer'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { JournalEntryForm } from './JournalEntryForm'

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
 */
export function JournalEntryListPage() {
  const navigate = useNavigate()
  const [entries, setEntries] = useState<JournalEntry[]>([])
  const [drawerOpen, setDrawerOpen] = useState(false)
  const [editEntry, setEditEntry] = useState<JournalEntry | null>(null)
  const [detail, setDetail] = useState<JournalEntry | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [printMode, setPrintMode] = useState(false)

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

  const openDetail = async (entry: JournalEntry) => {
    const full = (await apiClient.get<JournalEntry>(`/api/accounting/journal-entries/${entry.id}`)).data
    setDetail(full)
  }

  const onPrint = async (entry: JournalEntry) => {
    await openDetail(entry)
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

  const onEdit = (entry: JournalEntry) => {
    setDetail(null)
    setEditEntry(entry)
    setDrawerOpen(true)
  }

  const onDelete = (entry: JournalEntry) => {
    if (!window.confirm(`${entry.entryNumber} numaralı yevmiye fişi silinsin mi?`)) return
    setError(null)
    apiClient
      .delete(`/api/accounting/journal-entries/${entry.id}`)
      .then(() => {
        setDetail(null)
        load()
      })
      .catch((err) => setError(err.response?.data?.message ?? 'Yevmiye fişi silinemedi'))
  }

  const onPost = (entry: JournalEntry) => {
    if (!window.confirm(`${entry.entryNumber} numaralı fiş POSTALANSIN mı? Postalandıktan sonra doğrudan düzenlenemez/silinemez, yalnızca Ters Kayıt (Storno) ile düzeltilebilir.`)) return
    setError(null)
    apiClient
      .post(`/api/accounting/journal-entries/${entry.id}/post`)
      .then(() => {
        setDetail(null)
        load()
      })
      .catch((err) => setError(err.response?.data?.message ?? 'Fiş postalanamadı'))
  }

  const onReverse = (entry: JournalEntry) => {
    if (!window.confirm(`${entry.entryNumber} numaralı fişin Ters Kaydı (Storno) oluşturulsun mu?`)) return
    setError(null)
    apiClient
      .post(`/api/accounting/journal-entries/${entry.id}/reverse`)
      .then(() => {
        setDetail(null)
        load()
      })
      .catch((err) => setError(err.response?.data?.message ?? 'Ters kayıt (Storno) oluşturulamadı'))
  }

  /** bkz. GÖREV bölüm 1 - "BELGE NO / KAYNAK": kaynak fatura numarasına tıklanınca ilgili
   * Fatura Listesi'ne yönlendirir (bkz. cross-navigation, madde 48 doğrulama maddesi 1). */
  const sourceRoute = (entry: JournalEntry) =>
    entry.sourceEvent?.startsWith('SALES_') ? '/sales/invoices' : entry.sourceEvent?.startsWith('PURCHASE_') ? '/purchases/invoices' : null

  const columns: ColumnDef<JournalEntry>[] = [
    { key: 'entryNumber', header: 'Fiş No', accessor: (e) => e.entryNumber ?? '-', filterType: 'text' },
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
          <button type="button" title="Detay" onClick={() => openDetail(entry)}>
            <Eye size={16} />
          </button>
        )}
      />
      {drawerOpen && (
        <Drawer title={editEntry ? `Yevmiye Fişini Düzenle - ${editEntry.entryNumber}` : 'Yeni Yevmiye Fişi'} onClose={() => setDrawerOpen(false)}>
          <JournalEntryForm onSaved={onSaved} editEntry={editEntry ?? undefined} />
        </Drawer>
      )}
      {detail && (
        <Modal title={`Yevmiye Fişi Detayı - ${detail.entryNumber}`} onClose={() => setDetail(null)} wide>
          <div>
            {/* (a) Başlık / Meta Bilgi */}
            <div className="form-grid-2">
              <div>
                <strong>Fiş No:</strong> {detail.entryNumber}
              </div>
              <div>
                <strong>Tarih:</strong> {detail.entryDate}
              </div>
              <div>
                <strong>Tür:</strong> {fisTipiLabel(detail.entryType)}
                {detail.entryType === 'OTOMATIK' && (
                  <span className="status-badge status-default" style={{ marginLeft: '0.3rem', fontSize: '0.7rem' }}>
                    [Sistem]
                  </span>
                )}
              </div>
              <div>
                <strong>Durum:</strong>{' '}
                <span className={`status-badge ${STATUS_BADGE_CLASS[detail.status ?? ''] ?? 'status-default'}`}>
                  {STATUS_LABELS[detail.status ?? ''] ?? detail.status}
                </span>
              </div>
              <div>
                <strong>Kaynak Belge:</strong>{' '}
                {detail.sourceDocumentNumber ? (
                  <a
                    href={sourceRoute(detail) ?? '#'}
                    style={{ color: 'var(--color-primary)' }}
                    onClick={(e) => {
                      e.preventDefault()
                      const route = sourceRoute(detail)
                      if (route) {
                        setDetail(null)
                        navigate(route)
                      }
                    }}
                  >
                    {detail.sourceDocumentNumber}
                  </a>
                ) : (
                  '-'
                )}
              </div>
              <div className="form-col-span-2">
                <strong>Genel Açıklama:</strong> {detail.description ?? '-'}
              </div>
              {detail.reversalOfEntryNumber && (
                <div className="form-col-span-2">
                  <strong>Ters Kaydı Olduğu Fiş:</strong> {detail.reversalOfEntryNumber}
                </div>
              )}
              {detail.isReversed && (
                <div className="form-col-span-2">
                  <span className="status-badge status-cancelled">Bu fişin Ters Kaydı (Storno) oluşturulmuştur</span>
                </div>
              )}
            </div>

            {/* (b) Kalemler Grid */}
            <table className="items-table" style={{ marginTop: '1rem' }}>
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
                {detail.lines.map((line, idx) => (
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

            {/* (c) Toplamlar / Bakiye Kartı */}
            {(() => {
              const totalDebit = detail.lines.reduce((s, l) => s + (Number(l.debit) || 0), 0)
              const totalCredit = detail.lines.reduce((s, l) => s + (Number(l.credit) || 0), 0)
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

            {/* (d) Denetim İzi */}
            <div style={{ marginTop: '1rem', fontSize: '0.8rem', color: 'var(--color-text-secondary)' }}>
              <div>Oluşturan: {detail.createdByName ?? '-'}</div>
              <div>Oluşturma Tarihi/Saati: {detail.createdAt ? new Date(detail.createdAt).toLocaleString('tr-TR') : '-'}</div>
              {/* bkz. GÖREV bölüm 2.4 - bilinçli kapsam sınırı: bu şemada ayrı bir
                  updated_by/updated_at alanı yok (yalnızca created_by/created_at izlenir,
                  manuel fişler zaten serbestçe düzenlenebildiği için PRD'nin istediği "Son
                  Güncelleyen" alanı gösterilecek veri kaynağına sahip değil - bkz.
                  PROGRESS.md madde 48 "Bilinçli Kapsam Sınırları"). */}
              <div>Son Güncelleyen: -</div>
            </div>

            {/* (e) Aksiyonlar - PHASE 1: OTOMATIK guard (madde 48) KORUNDU, YENİ olarak
                Düzenle/Sil artık status==DRAFT da şart koşar; POSTED manuel fişler yalnızca
                Ters Kayıt (Storno) ile düzeltilebilir; DRAFT fişler için yeni "Postala" aksiyonu. */}
            {(() => {
              const isOtomatik = detail.entryType === 'OTOMATIK'
              const isDraft = detail.status === 'DRAFT'
              const isPosted = detail.status === 'POSTED'
              const editableOrDeletable = !isOtomatik && isDraft
              return (
                <div className="card-actions" style={{ marginTop: '1rem' }}>
                  <button type="button" className="btn btn-secondary" onClick={() => onPrint(detail)}>
                    <Printer size={14} /> Yazdır / PDF
                  </button>
                  {!isOtomatik && isDraft && (
                    <button type="button" className="btn btn-primary" onClick={() => onPost(detail)}>
                      <CheckCircle2 size={14} /> Postala
                    </button>
                  )}
                  {editableOrDeletable ? (
                    <button type="button" className="btn btn-secondary" onClick={() => onEdit(detail)}>
                      <Pencil size={14} /> Düzenle
                    </button>
                  ) : (
                    <button
                      type="button"
                      className="btn btn-secondary"
                      disabled
                      title={
                        isOtomatik
                          ? REQUIRED_OTOMATIK_WARNING
                          : 'Yalnızca Taslak (DRAFT) durumundaki fişler düzenlenebilir; kesinleşmiş (POSTED) bir fişi düzeltmek için Ters Kayıt (Storno) kullanın.'
                      }
                    >
                      <Pencil size={14} /> Düzenle
                    </button>
                  )}
                  {editableOrDeletable && (
                    <button type="button" className="btn btn-danger" onClick={() => onDelete(detail)}>
                      <Trash2 size={14} /> Sil
                    </button>
                  )}
                  {!isOtomatik && isDraft ? null : (
                    <button
                      type="button"
                      className="btn btn-secondary"
                      disabled={isOtomatik || !isPosted || !!detail.isReversed}
                      title={
                        isOtomatik
                          ? REQUIRED_OTOMATIK_WARNING
                          : detail.isReversed
                            ? 'Bu fişin ters kaydı (storno) zaten oluşturulmuş.'
                            : !isPosted
                              ? 'Ters Kayıt (Storno) yalnızca kesinleşmiş (POSTED) fişler için yapılabilir.'
                              : undefined
                      }
                      onClick={() => onReverse(detail)}
                    >
                      <RotateCcw size={14} /> Ters Kayıt (Storno)
                    </button>
                  )}
                  <button type="button" className="btn btn-secondary" onClick={() => setDetail(null)}>
                    ✖ Kapat
                  </button>
                </div>
              )
            })()}
          </div>
        </Modal>
      )}
    </div>
  )
}
