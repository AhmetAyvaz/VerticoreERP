import { confirmDialog } from '../../components/ConfirmDialog'
import { ArrowLeft, CheckCircle2, Lock, Printer, RotateCcw, Trash2 } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { JournalEntry } from '../../api/types'
import { usePermissions } from '../../hooks/usePermissions'
import { useNotification } from '../../layout/NotificationContext'
import { JournalEntryForm } from './JournalEntryForm'

const LEGAL_TYPE_LABELS: Record<string, string> = {
  ACILIS: 'Açılış Fişi',
  TAHSIL: 'Tahsil Fişi',
  TEDIYE: 'Tediye Fişi',
  MAHSUP: 'Mahsup Fişi',
  KAPANIS: 'Kapanış Fişi',
}
/** bkz. PROGRESS madde 114 bölüm 5 - VUK 225 Fiş Tipi: `voucherType` (backend smart-routing)
 * öncelikli; yoksa eski `entryType`'a düşülür (OTOMATIK -> Mahsup). */
function fisTipiLabel(entry: { voucherType?: string; entryType?: string }): string {
  const t = entry.voucherType ?? entry.entryType
  if (!t || t === 'OTOMATIK') return LEGAL_TYPE_LABELS.MAHSUP
  return LEGAL_TYPE_LABELS[t] ?? t
}
const STATUS_LABELS: Record<string, string> = { DRAFT: 'Taslak', POSTED: 'Kesinleşti', CANCELLED: 'İptal' }
const STATUS_BADGE_CLASS: Record<string, string> = { DRAFT: 'status-draft', POSTED: 'status-approved', CANCELLED: 'status-cancelled' }

/**
 * bkz. "ERP Muhasebe, Fatura ve İade Yönetimi" master prompt (bölüm 1) - Yevmiye Fiş
 * Listesi'ndeki 👁️ Detay/Göz ikonunun yönlendirdiği "ana düzenleme/inceleme sayfası"
 * (`/accounting/journal-entries/:id/edit`). Düzenlenebilir bir fiş için (DRAFT + OTOMATIK
 * DEĞİL) mevcut `JournalEntryForm.tsx`yi (eskiden yalnızca Drawer içinde kullanılıyordu)
 * TAM SAYFA bağlamında render eder; düzenlenemeyen (POSTED/OTOMATIK) bir fiş için salt-okunur
 * bir görünüm + ilgili aksiyonları (Postala/Ters Kayıt/Yazdır) gösterir. Fiş No linkinin
 * açtığı hafif salt-okunur Modal (bkz. JournalEntryListPage.tsx) İLE KARIŞTIRILMASIN - o
 * yalnızca hızlı bir önizlemedir, DÜZENLEME/aksiyon içermez.
 */
export function JournalEntryDetailPage() {
  const { id } = useParams()
  const navigate = useNavigate()
  const [entry, setEntry] = useState<JournalEntry | null>(null)
  const { showNotification } = useNotification()
  const { hasPermission } = usePermissions()

  const load = () => {
    apiClient.get<JournalEntry>(`/api/accounting/journal-entries/${id}`).then((res) => setEntry(res.data))
  }
  useEffect(load, [id])

  const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

  const onSaved = () => navigate('/accounting/journal-entries')

  const onPost = async () => {
    if (!entry || !await confirmDialog(`${entry.entryNumber} numaralı fiş POSTALANSIN mı? Postalandıktan sonra doğrudan düzenlenemez/silinemez, yalnızca Ters Kayıt (Storno) ile düzeltilebilir.`)) return
    apiClient
      .post(`/api/accounting/journal-entries/${entry.id}/post`)
      .then(() => {
        load()
        showNotification({ type: 'success', title: 'Fiş Postalandı', message: `${entry.entryNumber} numaralı fiş başarıyla postalandı.` })
      })
      .catch((err) => showNotification({ type: 'error', title: 'Fiş Postalanamadı', message: err.response?.data?.message ?? 'Fiş postalanamadı' }))
  }

  const onReverse = async () => {
    if (!entry || !await confirmDialog(`${entry.entryNumber} numaralı fişin Ters Kaydı (Storno) oluşturulsun mu?`)) return
    apiClient
      .post(`/api/accounting/journal-entries/${entry.id}/reverse`)
      .then(() => {
        showNotification({ type: 'success', title: 'Ters Kayıt Oluşturuldu', message: `${entry.entryNumber} numaralı fişin storno kaydı oluşturuldu.` })
        navigate('/accounting/journal-entries')
      })
      .catch((err) => showNotification({ type: 'error', title: 'Ters Kayıt Oluşturulamadı', message: err.response?.data?.message ?? 'Ters kayıt (Storno) oluşturulamadı' }))
  }

  const onDelete = async () => {
    if (!entry || !await confirmDialog(`${entry.entryNumber} numaralı yevmiye fişi silinsin mi?`)) return
    apiClient
      .delete(`/api/accounting/journal-entries/${entry.id}`)
      .then(() => {
        showNotification({ type: 'success', title: 'Fiş Silindi', message: `${entry.entryNumber} numaralı yevmiye fişi silindi.` })
        navigate('/accounting/journal-entries')
      })
      .catch((err) => showNotification({ type: 'error', title: 'Yevmiye Fişi Silinemedi', message: err.response?.data?.message ?? 'Yevmiye fişi silinemedi' }))
  }

  const onPrint = () => window.print()

  if (!entry) {
    return <p className="form-hint">Yükleniyor...</p>
  }

  const isOtomatik = entry.entryType === 'OTOMATIK'
  const isDraft = entry.status === 'DRAFT'
  const isPosted = entry.status === 'POSTED'
  const editable = !isOtomatik && isDraft

  // bkz. PROGRESS madde 115 QA bulgusu (BUG-13): DÜZENLEME modu da (salt-okunur gibi) TAM
  // GENİŞLİK kullanır. `.form-page`'in 960px max-width'inde 9 sütunlu `table-layout:fixed`
  // yevmiye grid'i sıkışıp BORÇ/ALACAK input'larını ~40px'e indiriyor, tutarları kırpıyordu
  // ("500" → görünen "5"). Oluşturma sayfası zaten tam genişlik kullanıyordu.
  return (
    <div className="form-page" style={{ maxWidth: 'none' }}>
      <div className="form-page-header">
        <div className="form-page-header-left">
          <button type="button" className="form-page-back" onClick={() => navigate('/accounting/journal-entries')}>
            <ArrowLeft size={16} /> Listeye Dön
          </button>
          <h2 className="form-page-title">
            {editable ? `Yevmiye Fişi Düzenle - ${entry.entryNumber}` : `Yevmiye Fişi İncele (Salt Okunur) - ${entry.entryNumber}`}
          </h2>
        </div>
        <div className="form-page-actions">
          <button type="button" className="btn btn-secondary" onClick={onPrint}>
            <Printer size={14} /> Yazdır / PDF
          </button>
          {editable && (
            <button type="button" className="btn btn-danger" onClick={onDelete}>
              <Trash2 size={14} /> Sil
            </button>
          )}
          {editable && hasPermission('ACCOUNTING.JOURNAL_ENTRIES.POST') && (
            <button type="button" className="btn btn-primary" onClick={onPost}>
              <CheckCircle2 size={14} /> Postala
            </button>
          )}
          {!isOtomatik && isPosted && !entry.isReversed && (
            <button type="button" className="btn btn-secondary" onClick={onReverse}>
              <RotateCcw size={14} /> Ters Kayıt (Storno)
            </button>
          )}
          {/* bkz. "SERP Fatura, e-İrsaliye, Stok, Finans, Yevmiye Fişi ve Bilanço Modülleri..."
              master prompt bölüm 8/9 - Otomatik (sistem kaynaklı) fişlerde Storno MANUEL
              tetiklemeye KAPALIDIR (salt-okunur, disabled buton); storno YALNIZCA bağlı ticari
              belge (Fatura/Ödeme vb.) kendi modülünden İPTAL edildiğinde arka plan servisleri
              tarafından otomatik üretilir (bkz. SalesInvoiceService#cancelApproved,
              PurchaseInvoiceService#cancelApproved, PaymentController#cancel). Zaten storno
              edilmişse (Single Reversal Guard - bölüm 9) buton yerine storno fişine giden bir
              bağlantı gösterilir; "İptal Edildi" belgeler zaten kendi state machine'lerinde
              tekrar iptal edilemediğinden mükerrer storno üretimi YAPISAL olarak engellenir. */}
          {isOtomatik &&
            isPosted &&
            (entry.isReversed ? (
              <button type="button" className="btn btn-secondary" onClick={() => navigate(`/accounting/journal-entries/view/${entry.reversalEntryId}`)}>
                <RotateCcw size={14} /> Storno Fişi: {entry.reversalEntryNumber}
              </button>
            ) : (
              <button
                type="button"
                className="btn btn-secondary"
                disabled
                title="Bu fiş sistem tarafından otomatik oluşturulmuştur. Storno, YALNIZCA bağlı ticari belge (fatura/ödeme vb.) kendi modülünden İptal Edildiğinde arka planda otomatik üretilir."
              >
                <Lock size={14} /> Storno Oluştur
              </button>
            ))}
        </div>
      </div>

      <div className="form-page-body">

        {editable ? (
          <JournalEntryForm onSaved={onSaved} editEntry={entry} />
        ) : (
          <ReadOnlyJournalView entry={entry} money={money} onBack={() => navigate('/accounting/journal-entries')} onPrint={onPrint} />
        )}
      </div>
    </div>
  )
}

/**
 * bkz. PROGRESS madde 114 bölüm 2 - "Yevmiye Fişi İncele" ekranının Fatura İncele ekranına
 * (%100 uyumlu) UI/UX standardı: geniş container, üst özet-rozet şeridi (Fiş No / Tarih / Fiş
 * Tipi / Kesinleşti rozeti), Fatura kalemleri gibi geniş/okunur grid, altta Borç-Alacak
 * özeti + "Borç / Alacak Eşit (Dengeli)" onay rozeti + alt aksiyon çubuğu.
 * bkz. bölüm 6 - kesinleşmiş/otomatik fişte hiçbir düzenleme/satır/silme kontrolü render EDİLMEZ.
 */
function ReadOnlyJournalView({
  entry,
  money,
  onBack,
  onPrint,
}: {
  entry: JournalEntry
  money: (n?: number) => string
  onBack: () => void
  onPrint: () => void
}) {
  const totalDebit = entry.lines.reduce((s, l) => s + (Number(l.debit) || 0), 0)
  const totalCredit = entry.lines.reduce((s, l) => s + (Number(l.credit) || 0), 0)
  const balanced = Math.round((totalDebit - totalCredit) * 100) / 100 === 0
  const statusLabel = STATUS_LABELS[entry.status ?? ''] ?? entry.status ?? '-'
  const statusClass = STATUS_BADGE_CLASS[entry.status ?? ''] ?? 'status-default'

  return (
    <div className="card" style={{ display: 'flex', flexDirection: 'column', gap: 'var(--space-4)' }}>
      {/* Üst özet-rozet şeridi */}
      <div
        style={{
          display: 'flex',
          flexWrap: 'wrap',
          gap: 'var(--space-4) var(--space-6)',
          alignItems: 'center',
          paddingBottom: 'var(--space-3)',
          borderBottom: '1px solid var(--color-border)',
        }}
      >
        <SummaryItem label="Fiş No" value={entry.entryNumber ?? '-'} strong />
        <SummaryItem label="Fiş Tarihi" value={entry.entryDate ?? '-'} />
        <SummaryItem label="Fiş Tipi" value={fisTipiLabel(entry)} />
        {entry.sourceDocumentNumber && <SummaryItem label="Kaynak Belge" value={entry.sourceDocumentNumber} />}
        <div style={{ marginLeft: 'auto', display: 'flex', gap: 'var(--space-2)', alignItems: 'center' }}>
          {entry.entryType === 'OTOMATIK' && <span className="status-badge status-default">Sistem (Otomatik)</span>}
          <span className={`status-badge ${statusClass}`}>{statusLabel}</span>
        </div>
      </div>

      {entry.description && (
        <div>
          <strong>Genel Açıklama:</strong> {entry.description}
        </div>
      )}
      {entry.reversalOfEntryNumber && (
        <div className="status-badge status-default">Ters Kaydı Olduğu Fiş: {entry.reversalOfEntryNumber}</div>
      )}
      {entry.isReversed && <div className="status-badge status-cancelled">Bu fişin Ters Kaydı (Storno) oluşturulmuştur</div>}

      {/* Grid - Fatura kalemleri gibi geniş/okunur */}
      <div className="table-scroll-x">
        <table className="items-table">
          <thead>
            <tr>
              <th style={{ width: '3rem' }}>#</th>
              <th style={{ width: '9rem' }}>Hesap Kodu</th>
              <th>Hesap Adı</th>
              <th>Satır Açıklaması</th>
              <th style={{ textAlign: 'right', width: '10rem' }}>Borç</th>
              <th style={{ textAlign: 'right', width: '10rem' }}>Alacak</th>
            </tr>
          </thead>
          <tbody>
            {entry.lines.map((line, idx) => (
              <tr key={idx}>
                <td>{idx + 1}</td>
                <td>
                  <code>{line.accountCode}</code>
                </td>
                <td>{line.accountName ?? '-'}</td>
                <td>{line.description ?? '-'}</td>
                <td style={{ textAlign: 'right' }}>{Number(line.debit) ? money(Number(line.debit)) : '-'}</td>
                <td style={{ textAlign: 'right' }}>{Number(line.credit) ? money(Number(line.credit)) : '-'}</td>
              </tr>
            ))}
          </tbody>
          <tfoot>
            <tr>
              <td colSpan={4} style={{ textAlign: 'right', fontWeight: 600 }}>
                Toplam
              </td>
              <td style={{ textAlign: 'right', fontWeight: 600 }}>{money(totalDebit)}</td>
              <td style={{ textAlign: 'right', fontWeight: 600 }}>{money(totalCredit)}</td>
            </tr>
          </tfoot>
        </table>
      </div>

      {/* Denge rozeti */}
      <div style={{ display: 'flex', justifyContent: 'flex-end' }}>
        <span className={`status-badge ${balanced ? 'status-approved' : 'status-cancelled'}`} style={{ fontSize: '0.85rem' }}>
          {balanced ? '✓ BORÇ / ALACAK EŞİT (DENGELİ)' : '✗ BORÇ / ALACAK DENGESİZ'}
        </span>
      </div>

      <div style={{ fontSize: '0.8rem', color: 'var(--color-text-secondary)' }}>
        <div>Oluşturan: {entry.createdByName ?? '-'}</div>
        <div>Oluşturma Tarihi/Saati: {entry.createdAt ? new Date(entry.createdAt).toLocaleString('tr-TR') : '-'}</div>
      </div>

      {/* Alt aksiyon çubuğu (Fatura İncele ekranıyla paralel) */}
      <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 'var(--space-2)', borderTop: '1px solid var(--color-border)', paddingTop: 'var(--space-3)' }}>
        <button type="button" className="btn btn-secondary" onClick={onPrint}>
          <Printer size={14} /> Yazdır / e-Belge
        </button>
        <button type="button" className="btn btn-secondary" onClick={onBack}>
          <ArrowLeft size={14} /> Kapat / Geri Dön
        </button>
      </div>
    </div>
  )
}

function SummaryItem({ label, value, strong }: { label: string; value: string; strong?: boolean }) {
  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '0.15rem' }}>
      <span style={{ fontSize: '0.72rem', color: 'var(--color-text-secondary)', textTransform: 'uppercase', letterSpacing: '0.03em' }}>{label}</span>
      <span style={{ fontWeight: strong ? 700 : 500 }}>{value}</span>
    </div>
  )
}
