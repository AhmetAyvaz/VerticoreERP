import { useState } from 'react'
import { apiClient } from '../api/client'
import { useNotification } from '../layout/NotificationContext'
import { Modal } from './Modal'

/**
 * bkz. PROGRESS madde 114 bölüm 3 - "Cari Bakiyeden Fatura Kapama & Otomatik Mahsup Fişi".
 * Firmanın önceden fazla tahsilat/ödeme aldığı (içeride alacaklı) bir carinin faturası için
 * "Tahsilat Ekle" aksiyonunda gösterilen seçenek ekranı:
 *  - Seçenek A: "Carinin İçerideki Bakiyesinden Öde (Mahsup Et)" -> POST /api/finance/balance-offset
 *  - Seçenek B: "Manuel Tahsilat Oluştur" -> normal Tahsilat Giriş ekranı
 */
export function BalanceOffsetModal({
  partyType,
  partyId,
  partyName,
  invoiceId,
  invoiceNumber,
  invoiceRemaining,
  availableCredit,
  onClose,
  onManual,
  onDone,
}: {
  partyType: 'CUSTOMER' | 'SUPPLIER'
  partyId: number
  partyName: string
  invoiceId: number
  invoiceNumber: string
  invoiceRemaining: number
  availableCredit: number
  onClose: () => void
  onManual: () => void
  onDone: () => void
}) {
  const { showNotification } = useNotification()
  const maxOffset = Math.max(0, Math.round(Math.min(invoiceRemaining, availableCredit) * 100) / 100)
  const [amount, setAmount] = useState(String(maxOffset))
  const [saving, setSaving] = useState(false)

  const money = (n: number) => n.toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

  const submitOffset = async () => {
    const value = Number(amount)
    if (!Number.isFinite(value) || value <= 0) {
      showNotification({ type: 'error', title: 'Geçersiz Tutar', message: 'Mahsup tutarı sıfırdan büyük olmalıdır.' })
      return
    }
    if (value > maxOffset + 0.001) {
      showNotification({ type: 'error', title: 'Geçersiz Tutar', message: `Mahsup tutarı en fazla ${money(maxOffset)} olabilir.` })
      return
    }
    setSaving(true)
    try {
      const resp = await apiClient.post<{ paymentNumber?: string; invoicePaymentStatus?: string }>('/api/finance/balance-offset', {
        partyType,
        partyId,
        invoiceId,
        amount: value,
      })
      showNotification({
        type: 'success',
        title: 'Mahsup Fişi Oluşturuldu',
        message: `${resp.data?.paymentNumber ?? 'Mahsup'} - ${invoiceNumber} faturası carinin bakiyesinden mahsup edildi (${money(value)}).`,
      })
      onDone()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Mahsup Yapılamadı', message: err.response?.data?.message ?? 'Mahsup işlemi başarısız oldu' })
    } finally {
      setSaving(false)
    }
  }

  return (
    <Modal title={`Tahsilat / Mahsup - ${invoiceNumber}`} onClose={onClose}>
      <div style={{ display: 'flex', flexDirection: 'column', gap: 'var(--space-4)' }}>
        <div className="form-hint" style={{ margin: 0 }}>
          <strong>{partyName}</strong> carisinin içeride <strong>{money(availableCredit)}</strong> kullanılabilir alacağı (fazla bakiyesi) var.
          Bu faturanın kalan bakiyesi: <strong>{money(invoiceRemaining)}</strong>.
        </div>

        {/* Seçenek A - Bakiyeden Öde (Mahsup) */}
        <div className="card" style={{ margin: 0 }}>
          <div className="card-title">A) Carinin İçerideki Bakiyesinden Öde (Mahsup Et)</div>
          <p className="form-hint">
            Nakit/banka hareketi OLUŞMAZ. Fatura tutarı carinin fazla bakiyesinden düşülür ve otomatik bir <strong>Mahsup Fişi</strong>
            (Yevmiye Otomasyonu kural motoru) oluşturulur. Fatura kapalı duruma geçer.
          </p>
          <label style={{ display: 'flex', flexDirection: 'column', gap: '0.25rem', maxWidth: '16rem' }}>
            <span>Mahsup Tutarı (en fazla {money(maxOffset)})</span>
            <input type="number" step="0.01" min="0" max={maxOffset} value={amount} onChange={(e) => setAmount(e.target.value)} />
          </label>
          <div className="card-actions">
            <button type="button" className="btn btn-primary" onClick={submitOffset} disabled={saving || maxOffset <= 0}>
              {saving ? 'İşleniyor...' : 'Bakiyeden Öde (Mahsup Et)'}
            </button>
          </div>
        </div>

        {/* Seçenek B - Manuel Tahsilat */}
        <div className="card" style={{ margin: 0 }}>
          <div className="card-title">B) Manuel Tahsilat Oluştur</div>
          <p className="form-hint">Normal Tahsilat/Ödeme Giriş ekranına gidilir; kasa/banka hareketi ve Tahsilat Yevmiye Fişi oluşur.</p>
          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={onManual}>
              Manuel Tahsilat Ekranına Git
            </button>
          </div>
        </div>
      </div>
    </Modal>
  )
}
