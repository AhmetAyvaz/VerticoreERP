import { CheckCircle2, Plug, Send, XCircle } from 'lucide-react'
import { useState } from 'react'
import { apiClient } from '../api/client'
import { useNotification } from '../layout/NotificationContext'

/**
 * bkz. kullanıcı direktifi - "Sistem" modülü şirket tarafından kaldırılır; E-Mail (SMTP) / SMS
 * ayarlarının KENDİSİ (host/port/api key vb.) zaten "Kontrol Paneli" sekmesinde (SYSTEM modülü,
 * SMTP_ / SMS_ ön ekli anahtarlar) yönetiliyor - burası yalnızca "bağlantıyı test et" / "test gönder"
 * eylemlerini taşır (bkz. PlatformAdminController#companyEmailTestConnection ve devamı).
 * Şablon Stüdyosu / Gönderim Logları bu ilk sürüme dahil değil (bkz. sınırlı kapsam kararı).
 */
export function PlatformEmailSmsTab({ companyId }: { companyId: number }) {
  const { showNotification } = useNotification()
  const [testingConn, setTestingConn] = useState(false)
  const [connLog, setConnLog] = useState<{ ok: boolean; text: string } | null>(null)
  const [testEmail, setTestEmail] = useState('')
  const [sendingEmail, setSendingEmail] = useState(false)
  const [testPhone, setTestPhone] = useState('')
  const [sendingSms, setSendingSms] = useState(false)

  const testConnection = async () => {
    setTestingConn(true)
    setConnLog(null)
    try {
      const res = await apiClient.post<{ detail?: string }>(`/api/platform/companies/${companyId}/email/test-connection`, {})
      setConnLog({ ok: true, text: res.data.detail ?? 'Bağlantı başarılı.' })
    } catch (e) {
      const err = e as { response?: { data?: { message?: string } } }
      const msg = err.response?.data?.message ?? 'Bağlantı kurulamadı'
      setConnLog({ ok: false, text: msg })
    } finally {
      setTestingConn(false)
    }
  }

  const sendTestEmail = async () => {
    if (!testEmail.trim()) return
    setSendingEmail(true)
    try {
      await apiClient.post(`/api/platform/companies/${companyId}/email/test-send`, { toEmail: testEmail.trim() })
      showNotification({ type: 'success', title: 'Gönderildi', message: `${testEmail.trim()} adresine test e-postası gönderildi.` })
    } catch (e) {
      const err = e as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Gönderilemedi', message: err.response?.data?.message ?? 'Hata' })
    } finally {
      setSendingEmail(false)
    }
  }

  const sendTestSms = async () => {
    if (!testPhone.trim()) return
    setSendingSms(true)
    try {
      await apiClient.post(`/api/platform/companies/${companyId}/sms/test-send`, { toPhone: testPhone.trim() })
      showNotification({ type: 'success', title: 'Gönderildi', message: `${testPhone.trim()} numarasına test SMS'i gönderildi.` })
    } catch (e) {
      const err = e as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Gönderilemedi', message: err.response?.data?.message ?? 'Hata' })
    } finally {
      setSendingSms(false)
    }
  }

  return (
    <div style={{ display: 'grid', gridTemplateColumns: 'minmax(0, 1fr) minmax(0, 1fr)', gap: '1rem' }}>
      <p className="form-hint" style={{ gridColumn: '1 / -1', marginTop: 0 }}>
        SMTP/SMS ayarlarının kendisi (host, port, API anahtarı vb.) "Kontrol Paneli" sekmesindeki Genel Sistem
        modülünden düzenlenir. Burada yalnızca bağlantı/gönderim testi yapılır.
      </p>
      <div className="card">
        <h4 style={{ marginTop: 0 }}>E-Mail (SMTP)</h4>
        <button type="button" className="btn btn-secondary" disabled={testingConn} onClick={testConnection}>
          <Plug size={15} /> {testingConn ? 'Test ediliyor...' : 'Bağlantıyı Test Et'}
        </button>
        {connLog && (
          <div
            style={{
              marginTop: '0.75rem', padding: '0.6rem 0.75rem', borderRadius: 6, fontSize: '0.82rem',
              background: connLog.ok ? '#ecfdf5' : '#fef2f2', color: connLog.ok ? '#065f46' : '#991b1b',
              border: `1px solid ${connLog.ok ? '#a7f3d0' : '#fecaca'}`,
            }}
          >
            {connLog.ok ? <CheckCircle2 size={14} /> : <XCircle size={14} />} {connLog.text}
          </div>
        )}
        <hr style={{ margin: '1rem 0', border: 0, borderTop: '1px solid var(--color-border)' }} />
        <label>
          Test E-postası Gönder
          <input type="email" placeholder="test@ornek.com" value={testEmail} onChange={(e) => setTestEmail(e.target.value)} />
        </label>
        <div style={{ marginTop: '0.5rem' }}>
          <button type="button" className="btn btn-secondary" disabled={sendingEmail} onClick={sendTestEmail}>
            <Send size={15} /> Gönder
          </button>
        </div>
      </div>
      <div className="card">
        <h4 style={{ marginTop: 0 }}>SMS</h4>
        <label>
          Test SMS'i Gönder
          <input type="tel" placeholder="+90 5xx xxx xx xx" value={testPhone} onChange={(e) => setTestPhone(e.target.value)} />
        </label>
        <div style={{ marginTop: '0.5rem' }}>
          <button type="button" className="btn btn-secondary" disabled={sendingSms} onClick={sendTestSms}>
            <Send size={15} /> Gönder
          </button>
        </div>
      </div>
    </div>
  )
}
