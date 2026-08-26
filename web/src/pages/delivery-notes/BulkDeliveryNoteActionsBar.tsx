import { CheckCircle2, ChevronDown, FileSpreadsheet, Mail, Send, XCircle } from 'lucide-react'
import { useState } from 'react'
import { apiClient } from '../../api/client'

interface BulkActionResult {
  succeeded: number[]
  failed: { id: number; reason: string }[]
}

/**
 * bkz. "SERP ERP SYSTEM FEATURE ENHANCEMENT & MODULE REFACTORING" master prompt bölüm 8 -
 * İrsaliye Listesi "Toplu İşlemler". bkz. BulkInvoiceActionsBar.tsx (Fatura Listesi'ndeki
 * ikizi) AYNI desen ve AYNI bilinçli kapsam kararları (Toplu PDF/E-Posta - arka plan iş
 * kuyruğu/e-posta sağlayıcısı yok, disabled+title). "Toplu Faturalaştır" burada YOK - o
 * zaten mevcut, ayrı bir Modal ile (bkz. DeliveryNoteListPage.tsx `BulkInvoicingModal`).
 */
export function BulkDeliveryNoteActionsBar({ selectedIds, onDone }: { selectedIds: Set<string | number>; onDone: () => void }) {
  const [open, setOpen] = useState(false)
  const [busy, setBusy] = useState(false)
  const [resultMessage, setResultMessage] = useState<string | null>(null)

  const ids = [...selectedIds].map(Number)
  const count = ids.length

  const runBulk = async (path: string, label: string) => {
    setOpen(false)
    setBusy(true)
    setResultMessage(null)
    try {
      const res = await apiClient.post<BulkActionResult>(`/api/delivery-notes/bulk/${path}`, { ids })
      const parts = [`${res.data.succeeded.length} kayıt ${label}`]
      if (res.data.failed.length > 0) {
        parts.push(`${res.data.failed.length} kayıt başarısız (${res.data.failed.map((f) => `#${f.id}: ${f.reason}`).join('; ')})`)
      }
      setResultMessage(parts.join(' — '))
      onDone()
    } catch (err: any) {
      setResultMessage(err.response?.data?.message ?? 'Toplu işlem sırasında hata oluştu')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="no-print" style={{ position: 'relative', display: 'inline-block' }}>
      <button type="button" className="btn btn-secondary" disabled={count === 0 || busy} onClick={() => setOpen((v) => !v)}>
        Toplu İşlemler {count > 0 && `(${count})`} <ChevronDown size={14} />
      </button>
      {open && count > 0 && (
        <div
          style={{
            position: 'absolute',
            top: '110%',
            left: 0,
            zIndex: 50,
            background: 'var(--glass-bg-strong)',
            backdropFilter: 'var(--glass-blur)',
            WebkitBackdropFilter: 'var(--glass-blur)',
            border: '1px solid var(--glass-border)',
            borderRadius: 'var(--radius)',
            boxShadow: 'var(--shadow-md)',
            minWidth: 260,
            padding: '0.4rem',
          }}
        >
          <button type="button" className="dropdown-item" onClick={() => runBulk('approve', 'onaylandı')}>
            <CheckCircle2 size={14} /> Toplu İrsaliye Onaylama
          </button>
          {/* bkz. "FATURA & İRSALİYE STATÜ SADELEŞTİRMESİ..." master prompt bölüm 1 - eski ayrı
           * "Toplu GİB Durum Sorgulama" aksiyonu TAMAMEN KALDIRILDI: GİB'e Gönder artık SENKRON
           * sonucu (Kesinleşti/Reddedildi) da üretir, ayrı bir "bekleyen" ara-durum YOK. */}
          <button type="button" className="dropdown-item" onClick={() => runBulk('send-to-gib', "GİB'e gönderildi/sonuçlandı")}>
            <Send size={14} /> Toplu GİB'e Gönder
          </button>
          <button type="button" className="dropdown-item" onClick={() => runBulk('cancel', 'iptal edildi')}>
            <XCircle size={14} /> Toplu İptal
          </button>
          <button
            type="button"
            className="dropdown-item"
            disabled
            title="Arka planda Zip üreten bir iş kuyruğu bu sürümde yapılandırılmadı (bilinçli kapsam kararı) - irsaliyeleri tek tek Yazdır/PDF ile indirebilirsiniz."
          >
            <FileSpreadsheet size={14} /> Toplu PDF İndirme / Yazdırma
          </button>
          <button
            type="button"
            className="dropdown-item"
            disabled
            title="E-posta sağlayıcı entegrasyonu bu sürümde yapılandırılmadı (bilinçli kapsam kararı)."
          >
            <Mail size={14} /> Toplu E-Posta Gönderme
          </button>
        </div>
      )}
      {resultMessage && (
        <p className="form-hint" style={{ position: 'absolute', top: '100%', left: 0, whiteSpace: 'nowrap' }}>
          {resultMessage}
        </p>
      )}
    </div>
  )
}
