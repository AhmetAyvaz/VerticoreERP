import { CheckCircle2, ChevronDown, FileSpreadsheet, Mail, Send, XCircle } from 'lucide-react'
import { useRef, useState } from 'react'
import { apiClient } from '../../api/client'
import { PortalMenu } from '../../components/PortalMenu'
import { useNotification } from '../../layout/NotificationContext'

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
 *
 * <p>bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP VE FİNANS MODÜLÜ SYSTEM REFACTORING" bölüm 3/5/7
 * - dropdown artık PortalMenu.tsx ile `document.body`ye taşınır (overflow/sticky kırpma riski
 * yok), sonuç mesajları Toast Popup'a taşındı, seçim yokken tetiklemede uyarı toast'ı fırlatılır
 * (bkz. BulkInvoiceActionsBar.tsx ile BİREBİR AYNI desen).
 */
export function BulkDeliveryNoteActionsBar({ selectedIds, onDone }: { selectedIds: Set<string | number>; onDone: () => void }) {
  const [open, setOpen] = useState(false)
  const [busy, setBusy] = useState(false)
  const { showNotification } = useNotification()
  const triggerRef = useRef<HTMLButtonElement>(null)

  const ids = [...selectedIds].map(Number)
  const count = ids.length

  const onTriggerClick = () => {
    if (count === 0) {
      showNotification({ type: 'warning', title: 'Seçim Gerekli', message: 'Lütfen önce tablodan en az bir satır seçiniz.' })
      return
    }
    setOpen((v) => !v)
  }

  const runBulk = async (path: string, label: string) => {
    setOpen(false)
    setBusy(true)
    try {
      const res = await apiClient.post<BulkActionResult>(`/api/delivery-notes/bulk/${path}`, { ids })
      const parts = [`${res.data.succeeded.length} kayıt ${label}`]
      if (res.data.failed.length > 0) {
        parts.push(`${res.data.failed.length} kayıt başarısız (${res.data.failed.map((f) => `#${f.id}: ${f.reason}`).join('; ')})`)
      }
      showNotification({ type: res.data.failed.length > 0 ? 'warning' : 'success', title: 'Toplu İşlem Tamamlandı', message: parts.join(' — ') })
      onDone()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Toplu İşlem Başarısız', message: err.response?.data?.message ?? 'Toplu işlem sırasında hata oluştu' })
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="no-print" style={{ position: 'relative', display: 'inline-block' }}>
      <button ref={triggerRef} type="button" className="btn btn-secondary" disabled={busy} onClick={onTriggerClick}>
        Toplu İşlemler {count > 0 && `(${count})`} <ChevronDown size={14} />
      </button>
      <PortalMenu open={open && count > 0} anchorRef={triggerRef} onClose={() => setOpen(false)} align="left" minWidth={260}>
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
      </PortalMenu>
    </div>
  )
}
