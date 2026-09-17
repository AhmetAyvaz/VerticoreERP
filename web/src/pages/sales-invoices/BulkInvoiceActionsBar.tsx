import { CheckCircle2, ChevronDown, FileSpreadsheet, Mail, Search, Send, Wallet, XCircle } from 'lucide-react'
import { useRef, useState } from 'react'
import { apiClient } from '../../api/client'
import type { CashBankAccount, Invoice } from '../../api/types'
import { LookupField } from '../../components/LookupField'
import { cashBankAccountLookupColumns, cashBankAccountDisplayLabel, cashBankAccountSearchText } from '../../components/lookupColumns'
import { Modal } from '../../components/Modal'
import { PortalMenu } from '../../components/PortalMenu'
import { useNotification } from '../../layout/NotificationContext'
import { todayLocalDate } from '../../utils/date'
import { DateField } from '../../components/DateField'

interface BulkActionResult {
  succeeded: number[]
  failed: { id: number; reason: string }[]
}

/**
 * bkz. "SERP ERP SYSTEM FEATURE ENHANCEMENT & MODULE REFACTORING" master prompt bölüm 8 -
 * Fatura Listesi "Toplu İşlemler". Checkbox seçimine göre dinamik aktifleşir (bkz.
 * InvoiceListPage.tsx - `DataTable`'ın zaten var olan `selectable`/`onSelectionChange`
 * altyapısı kullanılır, yeni bir seçim mekanizması İCAT EDİLMEDİ).
 *
 * <p>Bilinçli kapsam kararları: "Toplu PDF İndirme" ve "Toplu Müşteriye E-Posta Gönderme"
 * projede henüz bir arka plan iş kuyruğu / gerçek e-posta sağlayıcı entegrasyonu OLMADIĞINDAN
 * (bkz. AgingAnalysisPage.tsx "Ödeme Hatırlat" ile AYNI ilke, PROGRESS.md madde 69) bilinçli
 * olarak `disabled` + açıklayıcı `title` ile bırakıldı - sahte bir "tamamlandı" mesajı
 * ÜRETİLMEDİ. "Toplu Tahsilat Girişi" backend'de GERÇEK bir FIFO + Idempotency-Key + tek
 * transaction (Strict ACID Guard) ile çalışır (bkz. BulkInvoiceActionsService).
 */
export function BulkInvoiceActionsBar({
  selectedIds,
  invoices,
  onDone,
}: {
  selectedIds: Set<string | number>
  invoices: Invoice[]
  onDone: () => void
}) {
  const [open, setOpen] = useState(false)
  const [busy, setBusy] = useState(false)
  const { showNotification } = useNotification()
  const [paymentModal, setPaymentModal] = useState(false)
  const [accounts, setAccounts] = useState<CashBankAccount[]>([])
  const [amount, setAmount] = useState('')
  const [paymentDate, setPaymentDate] = useState(() => todayLocalDate())
  const [cashBankAccountId, setCashBankAccountId] = useState('')
  const [paymentMethod, setPaymentMethod] = useState('NAKIT')
  const triggerRef = useRef<HTMLButtonElement>(null)

  const ids = [...selectedIds].map(Number)
  const count = ids.length

  const describeResult = (label: string, res: BulkActionResult) => {
    const parts = [`${res.succeeded.length} kayıt ${label}`]
    if (res.failed.length > 0) {
      parts.push(`${res.failed.length} kayıt başarısız (${res.failed.map((f) => `#${f.id}: ${f.reason}`).join('; ')})`)
    }
    showNotification({ type: res.failed.length > 0 ? 'warning' : 'success', title: 'Toplu İşlem Tamamlandı', message: parts.join(' — ') })
  }

  // bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP VE FİNANS MODÜLÜ SYSTEM REFACTORING" bölüm 3 -
  // "Toplu İşlem Uyarısı": tetikleyici buton artık HİÇBİR ZAMAN disabled DEĞİL (aksi halde
  // hiçbir tıklama olayı ateşlenmez, toast GÖSTERİLEMEZ) - seçim yoksa dropdown açmak yerine
  // derhal uyarı toast'ı fırlatılır.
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
      const res = await apiClient.post<BulkActionResult>(`/api/sales/invoices/bulk/${path}`, { ids })
      describeResult(label, res.data)
      onDone()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Toplu İşlem Başarısız', message: err.response?.data?.message ?? 'Toplu işlem sırasında hata oluştu' })
    } finally {
      setBusy(false)
    }
  }

  const openPaymentModal = () => {
    setOpen(false)
    apiClient.get<CashBankAccount[]>('/api/finance/accounts').then((res) => setAccounts(res.data))
    const total = ids.reduce((sum, id) => sum + (invoices.find((i) => i.id === id)?.grandTotal ?? 0), 0)
    setAmount(String(total))
    setPaymentModal(true)
  }

  const submitBulkPayment = async () => {
    setBusy(true)
    try {
      const res = await apiClient.post(
        '/api/sales/invoices/bulk/payment',
        { invoiceIds: ids, amount: Number(amount), paymentDate, cashBankAccountId: cashBankAccountId ? Number(cashBankAccountId) : undefined, paymentMethod },
        { headers: { 'Idempotency-Key': `bulk-payment-${Date.now()}-${ids.join('-')}` } },
      )
      showNotification({
        type: 'success',
        title: 'Toplu Tahsilat Oluşturuldu',
        message: `${(res.data as { count: number }).count} fatura için tahsilat oluşturuldu (FIFO dağıtım).`,
      })
      setPaymentModal(false)
      onDone()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Toplu Tahsilat Oluşturulamadı', message: err.response?.data?.message ?? 'Toplu tahsilat oluşturulamadı' })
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
            <CheckCircle2 size={14} /> Toplu Fatura Kesme / Onaylama
          </button>
          <button type="button" className="dropdown-item" onClick={() => runBulk('send-to-gib', "GİB'e gönderildi")}>
            <Send size={14} /> Toplu GİB'e Gönder
          </button>
          <button type="button" className="dropdown-item" onClick={() => runBulk('gib-status', 'sorgulandı')}>
            <Search size={14} /> Toplu GİB Durum Sorgulama
          </button>
          <button type="button" className="dropdown-item" onClick={openPaymentModal}>
            <Wallet size={14} /> Toplu Tahsilat Girişi
          </button>
          <button type="button" className="dropdown-item" onClick={() => runBulk('cancel', 'iptal edildi')}>
            <XCircle size={14} /> Toplu İade / İptal Talebi
          </button>
          <button
            type="button"
            className="dropdown-item"
            disabled
            title="Arka planda Zip üreten bir iş kuyruğu bu sürümde yapılandırılmadı (bilinçli kapsam kararı) - faturaları tek tek Yazdır/PDF ile indirebilirsiniz."
          >
            <FileSpreadsheet size={14} /> Toplu PDF İndirme
          </button>
          <button
            type="button"
            className="dropdown-item"
            disabled
            title="E-posta sağlayıcı entegrasyonu bu sürümde yapılandırılmadı (bilinçli kapsam kararı)."
          >
            <Mail size={14} /> Toplu Müşteriye E-Posta Gönderme
          </button>
      </PortalMenu>

      {paymentModal && (
        <Modal title={`Toplu Tahsilat Girişi (${count} fatura)`} onClose={() => setPaymentModal(false)}>
          <div className="form-grid-2">
            <label>
              Tutar
              <input type="number" value={amount} onChange={(e) => setAmount(e.target.value)} min={0} step="0.01" />
            </label>
            <label>
              Tahsilat Tarihi
              <DateField value={paymentDate} onChange={(e) => setPaymentDate(e.target.value)} />
            </label>
            <label>
              Ödeme Yöntemi
              <select value={paymentMethod} onChange={(e) => setPaymentMethod(e.target.value)}>
                <option value="NAKIT">Nakit</option>
                <option value="HAVALE_EFT">Havale / EFT</option>
              </select>
            </label>
            <label>
              Kasa/Banka Hesabı
              <LookupField
                options={accounts}
                getId={(a) => a.id!}
                columns={cashBankAccountLookupColumns}
                getDisplayLabel={cashBankAccountDisplayLabel}
                searchText={cashBankAccountSearchText}
                value={cashBankAccountId ? Number(cashBankAccountId) : ''}
                onChange={(id) => setCashBankAccountId(String(id))}
                placeholder="Hesap ara..."
              />
            </label>
          </div>
          <p className="form-hint">
            Tutar, seçilen faturaların en eski tarihlisinden başlayarak açık bakiyelerine FIFO mantığıyla otomatik dağıtılır.
          </p>
          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.5rem', marginTop: 'var(--space-4)' }}>
            <button type="button" className="btn btn-secondary" onClick={() => setPaymentModal(false)}>
              Vazgeç
            </button>
            <button type="button" className="btn btn-primary" disabled={busy || !amount || Number(amount) <= 0} onClick={submitBulkPayment}>
              {busy ? 'Kaydediliyor…' : 'Tahsilatı Kaydet'}
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}
