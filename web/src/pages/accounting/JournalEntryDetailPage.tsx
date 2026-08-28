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
function fisTipiLabel(entryType?: string): string {
  if (!entryType || entryType === 'OTOMATIK') return LEGAL_TYPE_LABELS.MAHSUP
  return LEGAL_TYPE_LABELS[entryType] ?? entryType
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

  const onPost = () => {
    if (!entry || !window.confirm(`${entry.entryNumber} numaralı fiş POSTALANSIN mı? Postalandıktan sonra doğrudan düzenlenemez/silinemez, yalnızca Ters Kayıt (Storno) ile düzeltilebilir.`)) return
    apiClient
      .post(`/api/accounting/journal-entries/${entry.id}/post`)
      .then(() => {
        load()
        showNotification({ type: 'success', title: 'Fiş Postalandı', message: `${entry.entryNumber} numaralı fiş başarıyla postalandı.` })
      })
      .catch((err) => showNotification({ type: 'error', title: 'Fiş Postalanamadı', message: err.response?.data?.message ?? 'Fiş postalanamadı' }))
  }

  const onReverse = () => {
    if (!entry || !window.confirm(`${entry.entryNumber} numaralı fişin Ters Kaydı (Storno) oluşturulsun mu?`)) return
    apiClient
      .post(`/api/accounting/journal-entries/${entry.id}/reverse`)
      .then(() => {
        showNotification({ type: 'success', title: 'Ters Kayıt Oluşturuldu', message: `${entry.entryNumber} numaralı fişin storno kaydı oluşturuldu.` })
        navigate('/accounting/journal-entries')
      })
      .catch((err) => showNotification({ type: 'error', title: 'Ters Kayıt Oluşturulamadı', message: err.response?.data?.message ?? 'Ters kayıt (Storno) oluşturulamadı' }))
  }

  const onDelete = () => {
    if (!entry || !window.confirm(`${entry.entryNumber} numaralı yevmiye fişi silinsin mi?`)) return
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

  return (
    <div className="form-page">
      <div className="form-page-header">
        <div className="form-page-header-left">
          <button type="button" className="form-page-back" onClick={() => navigate('/accounting/journal-entries')}>
            <ArrowLeft size={16} /> Listeye Dön
          </button>
          <h2 className="form-page-title">
            Yevmiye Fişi {editable ? 'Düzenle' : 'İncele'} - {entry.entryNumber}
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
          {editable && hasPermission('BTN_JOURNAL_POST') && (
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
          <div className="card" style={{ maxWidth: '960px', margin: '0 auto' }}>
            <div className="form-grid-2">
              <div>
                <strong>Fiş No:</strong> {entry.entryNumber}
              </div>
              <div>
                <strong>Tarih:</strong> {entry.entryDate}
              </div>
              <div>
                <strong>Tür:</strong> {fisTipiLabel(entry.entryType)}
              </div>
              <div>
                <strong>Durum:</strong>{' '}
                <span className={`status-badge ${STATUS_BADGE_CLASS[entry.status ?? ''] ?? 'status-default'}`}>{STATUS_LABELS[entry.status ?? ''] ?? entry.status}</span>
              </div>
              <div className="form-col-span-2">
                <strong>Genel Açıklama:</strong> {entry.description ?? '-'}
              </div>
              {entry.reversalOfEntryNumber && (
                <div className="form-col-span-2">
                  <strong>Ters Kaydı Olduğu Fiş:</strong> {entry.reversalOfEntryNumber}
                </div>
              )}
              {entry.isReversed && (
                <div className="form-col-span-2">
                  <span className="status-badge status-cancelled">Bu fişin Ters Kaydı (Storno) oluşturulmuştur</span>
                </div>
              )}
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
                  {entry.lines.map((line, idx) => (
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
              const totalDebit = entry.lines.reduce((s, l) => s + (Number(l.debit) || 0), 0)
              const totalCredit = entry.lines.reduce((s, l) => s + (Number(l.credit) || 0), 0)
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

            <div style={{ marginTop: '1rem', fontSize: '0.8rem', color: 'var(--color-text-secondary)' }}>
              <div>Oluşturan: {entry.createdByName ?? '-'}</div>
              <div>Oluşturma Tarihi/Saati: {entry.createdAt ? new Date(entry.createdAt).toLocaleString('tr-TR') : '-'}</div>
            </div>
          </div>
        )}
      </div>
    </div>
  )
}
