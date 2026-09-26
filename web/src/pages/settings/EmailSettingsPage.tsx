import { promptDialog } from '../../components/ConfirmDialog'
import { sanitizeHtml } from '../../utils/sanitizeHtml'
import { useCallback, useEffect, useRef, useState } from 'react'
import {
  Bold,
  CheckCircle2,
  Italic,
  Link2,
  List,
  ListOrdered,
  Mail,
  Palette,
  Plug,
  Save,
  Send,
  Table,
  Underline,
  XCircle,
} from 'lucide-react'
import { apiClient } from '../../api/client'
import type { EmailLog, EmailOrchestratorStats, EmailTemplate } from '../../api/types'
import { PageHeader } from '../../components/PageHeader'
import { SummaryToggleButton } from '../../components/SummaryToggleButton'
import { useNotification } from '../../layout/NotificationContext'
import { useSystemSettings } from '../../layout/SystemSettingsContext'

/**
 * bkz. PROGRESS madde 125 bölüm 3 - "Email Orchestrator & Template Studio". Tek form yerine 3 tab
 * (SMTP Ayarları / Şablon Yönetimi / Gönderim Logları) + üst KPI kartları. SMTP değerleri hâlâ
 * `system_parameters` (SMTP_*), şablonlar `email_templates`, loglar `email_logs`.
 */
const KEYS = {
  host: 'SMTP_HOST',
  port: 'SMTP_PORT',
  username: 'SMTP_USERNAME',
  password: 'SMTP_PASSWORD',
  tlsEnabled: 'SMTP_TLS_ENABLED',
  fromName: 'SMTP_FROM_NAME',
  fromEmail: 'SMTP_FROM_EMAIL',
  publicBaseUrl: 'APP_PUBLIC_BASE_URL',
} as const

interface TemplateMeta {
  key: string
  label: string
  vars: string[]
}
const TEMPLATE_CATALOG: { category: string; templates: TemplateMeta[] }[] = [
  {
    category: 'Sistem Bildirimleri',
    templates: [
      { key: 'PASSWORD_RESET', label: '🔑 Şifre Sıfırlama & OTP', vars: ['kullanici_adi', 'reset_link', 'sirket_adi'] },
      { key: 'USER_INVITE', label: '✉️ Kullanıcı Davet Maili', vars: ['kullanici_adi', 'davet_link', 'sirket_adi'] },
    ],
  },
  {
    category: 'Satış & Lojistik',
    templates: [
      {
        key: 'SALES_INVOICE',
        label: '🧾 E-Fatura / Fatura Gönderim Maili',
        vars: ['musteri_adi', 'fatura_no', 'fatura_tarihi', 'toplam_tutar', 'pdf_link', 'sirket_adi'],
      },
      { key: 'DELIVERY_NOTE', label: '🚚 İrsaliye Gönderim Maili', vars: ['musteri_adi', 'irsaliye_no', 'irsaliye_tarihi', 'sirket_adi'] },
      { key: 'OFFER_ORDER', label: '📑 Teklif & Sipariş Maili', vars: ['musteri_adi', 'belge_no', 'belge_tarihi', 'toplam_tutar', 'sirket_adi'] },
    ],
  },
  {
    category: 'Finans & Cari',
    templates: [
      { key: 'RECONCILIATION', label: '⚖️ Cari Mutabakat Mektubu', vars: ['cari_adi', 'donem', 'bakiye', 'sirket_adi'] },
      { key: 'PAYMENT_REMINDER', label: '💳 Bakiye İhtar / Ödeme Hatırlatma', vars: ['cari_adi', 'vadesi_gecen_tutar', 'son_odeme_tarihi', 'sirket_adi'] },
    ],
  },
]
const TEMPLATE_LABEL: Record<string, string> = Object.fromEntries(
  TEMPLATE_CATALOG.flatMap((c) => c.templates).map((t) => [t.key, t.label]),
)
const MOCK_VARS: Record<string, string> = {
  kullanici_adi: 'Ahmet Yılmaz',
  reset_link: 'https://erp.ornek.com/reset-password?token=abc123',
  davet_link: 'https://erp.ornek.com/accept-invite?token=abc123',
  sirket_adi: 'Örnek Ticaret A.Ş.',
  musteri_adi: 'Beta Mühendislik Ltd. Şti.',
  fatura_no: 'FAT-2026-000123',
  fatura_tarihi: '02.09.2026',
  toplam_tutar: '12.450,00 TRY',
  pdf_link: 'https://erp.ornek.com/belge/123.pdf',
  irsaliye_no: 'IRS-2026-000045',
  irsaliye_tarihi: '02.09.2026',
  belge_no: 'TEK-2026-000012',
  belge_tarihi: '02.09.2026',
  cari_adi: 'Beta Mühendislik Ltd. Şti.',
  donem: 'Ağustos 2026',
  bakiye: '8.200,00 TRY (Borç)',
  vadesi_gecen_tutar: '3.500,00 TRY',
  son_odeme_tarihi: '15.09.2026',
}
const applyMock = (text: string) =>
  Object.entries(MOCK_VARS).reduce((acc, [k, v]) => acc.split(`{{${k}}}`).join(v), text)

type TabKey = 'SMTP' | 'TEMPLATES' | 'LOGS'

export function EmailSettingsPage() {
  const [summaryCollapsed, setSummaryCollapsed] = useState(true)
  const [tab, setTab] = useState<TabKey>('SMTP')
  const [stats, setStats] = useState<EmailOrchestratorStats | null>(null)

  const loadStats = useCallback(() => {
    apiClient.get<EmailOrchestratorStats>('/api/settings/email/stats').then((res) => setStats(res.data)).catch(() => {})
  }, [])
  useEffect(loadStats, [loadStats])

  return (
    <div>
      <PageHeader breadcrumb={['Sistem', 'Kurulum', 'E-Mail (SMTP) Ayarları']} title="E-Posta Yönetim Merkezi" badge={{ icon: Mail, text: 'Orchestrator' }} actions={<SummaryToggleButton collapsed={summaryCollapsed} onToggle={() => setSummaryCollapsed((v) => !v)} />} />

      {!summaryCollapsed && (
      <div className="kpi-grid" style={{ marginBottom: '1rem' }}>
        <div className={`kpi-card ${stats?.smtpConnected ? '' : 'kpi-card-danger'}`}>
          <div className="kpi-card-label">
            <Plug size={13} /> SMTP Bağlantı Durumu
          </div>
          <div className="kpi-card-value" style={{ fontSize: '1.05rem' }}>
            {!stats ? '…' : stats.smtpConnected ? '🟢 Bağlı' : stats.smtpConfigured ? '🔴 Bağlantı Yok' : '⚙️ Yapılandırılmadı'}
          </div>
          {stats && !stats.smtpConnected && stats.smtpConfigured && (
            <div className="form-hint" style={{ marginTop: '0.2rem' }}>{stats.smtpDetail}</div>
          )}
        </div>
        <div className="kpi-card">
          <div className="kpi-card-label">
            <Send size={13} /> Bu Ay Gönderilen Mail
          </div>
          <div className="kpi-card-value">{stats?.sentThisMonth ?? '…'}</div>
          {stats && stats.failedThisMonth > 0 && (
            <div className="form-hint" style={{ marginTop: '0.2rem' }}>{stats.failedThisMonth} başarısız</div>
          )}
        </div>
        <div className="kpi-card">
          <div className="kpi-card-label">
            <Mail size={13} /> Aktif Şablon Sayısı
          </div>
          <div className="kpi-card-value">{stats?.activeTemplateCount ?? '…'}</div>
        </div>
      </div>
      )}

      <div className="tabs-bar">
        <button type="button" className={`tabs-tab${tab === 'SMTP' ? ' tabs-tab-active' : ''}`} onClick={() => setTab('SMTP')}>
          ⚙️ SMTP Sunucu Ayarları
        </button>
        <button type="button" className={`tabs-tab${tab === 'TEMPLATES' ? ' tabs-tab-active' : ''}`} onClick={() => setTab('TEMPLATES')}>
          📑 E-Posta Şablon Yönetimi
        </button>
        <button type="button" className={`tabs-tab${tab === 'LOGS' ? ' tabs-tab-active' : ''}`} onClick={() => setTab('LOGS')}>
          📊 Mail Gönderim Logları
        </button>
      </div>

      <div style={{ marginTop: '1rem' }}>
        {tab === 'SMTP' && <SmtpTab onChanged={loadStats} />}
        {tab === 'TEMPLATES' && <TemplateStudioTab onChanged={loadStats} />}
        {tab === 'LOGS' && <LogsTab />}
      </div>
    </div>
  )
}

// ─────────────────────────────────────────────────────────────────────────────
function SmtpTab({ onChanged }: { onChanged: () => void }) {
  const { parameters, loading, refresh } = useSystemSettings()
  const { showNotification } = useNotification()
  const byKey = (key: string) => parameters.find((p) => p.paramKey === key)

  const [host, setHost] = useState<string | null>(null)
  const [port, setPort] = useState<string | null>(null)
  const [username, setUsername] = useState<string | null>(null)
  const [password, setPassword] = useState<string | null>(null)
  const [tlsEnabled, setTlsEnabled] = useState<boolean | null>(null)
  const [fromName, setFromName] = useState<string | null>(null)
  const [fromEmail, setFromEmail] = useState<string | null>(null)
  const [publicBaseUrl, setPublicBaseUrl] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)
  const [testing, setTesting] = useState(false)
  const [testEmail, setTestEmail] = useState('')
  const [connLog, setConnLog] = useState<{ ok: boolean; text: string } | null>(null)

  const cur = {
    host: host ?? byKey(KEYS.host)?.paramValue ?? '',
    port: port ?? byKey(KEYS.port)?.paramValue ?? '587',
    username: username ?? byKey(KEYS.username)?.paramValue ?? '',
    password: password ?? byKey(KEYS.password)?.paramValue ?? '',
    tlsEnabled: tlsEnabled ?? (byKey(KEYS.tlsEnabled)?.paramValue ?? 'true') === 'true',
    fromName: fromName ?? byKey(KEYS.fromName)?.paramValue ?? '',
    fromEmail: fromEmail ?? byKey(KEYS.fromEmail)?.paramValue ?? '',
    publicBaseUrl: publicBaseUrl ?? byKey(KEYS.publicBaseUrl)?.paramValue ?? '',
  }

  const onSave = async () => {
    setSaving(true)
    try {
      await Promise.all([
        apiClient.put(`/api/settings/parameters/${KEYS.host}`, { value: cur.host.trim() }),
        apiClient.put(`/api/settings/parameters/${KEYS.port}`, { value: cur.port.trim() }),
        apiClient.put(`/api/settings/parameters/${KEYS.username}`, { value: cur.username.trim() }),
        apiClient.put(`/api/settings/parameters/${KEYS.password}`, { value: cur.password }),
        apiClient.put(`/api/settings/parameters/${KEYS.tlsEnabled}`, { value: String(cur.tlsEnabled) }),
        apiClient.put(`/api/settings/parameters/${KEYS.fromName}`, { value: cur.fromName.trim() }),
        apiClient.put(`/api/settings/parameters/${KEYS.fromEmail}`, { value: cur.fromEmail.trim() }),
        apiClient.put(`/api/settings/parameters/${KEYS.publicBaseUrl}`, { value: cur.publicBaseUrl.trim() }),
      ])
      await refresh()
      onChanged()
      showNotification({ type: 'success', title: 'Ayarlar Kaydedildi', message: 'SMTP ayarları kaydedildi.' })
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: err.response?.data?.message ?? 'SMTP ayarları kaydedilemedi' })
    } finally {
      setSaving(false)
    }
  }

  const onTestConnection = async () => {
    setTesting(true)
    setConnLog(null)
    try {
      const res = await apiClient.post<{ detail?: string }>('/api/settings/email/test-connection', {})
      setConnLog({ ok: true, text: res.data.detail ?? 'Bağlantı başarılı.' })
      onChanged()
      showNotification({ type: 'success', title: 'Bağlantı Başarılı', message: 'SMTP handshake ve kimlik doğrulama başarılı.' })
    } catch (err: any) {
      const msg = err.response?.data?.message ?? err.response?.data?.error ?? 'Bağlantı kurulamadı'
      setConnLog({ ok: false, text: msg })
      showNotification({ type: 'error', title: 'Bağlantı Başarısız', message: msg })
    } finally {
      setTesting(false)
    }
  }

  const onTestSend = async () => {
    if (!testEmail.trim()) {
      showNotification({ type: 'error', title: 'E-posta Gerekli', message: 'Test adresini girin.' })
      return
    }
    setTesting(true)
    try {
      await apiClient.post('/api/system/email-settings/test', { toEmail: testEmail.trim() })
      onChanged()
      showNotification({ type: 'success', title: 'Test E-postası Gönderildi', message: `${testEmail.trim()} adresine gönderildi.` })
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Gönderilemedi', message: err.response?.data?.message ?? 'Test e-postası gönderilemedi' })
    } finally {
      setTesting(false)
    }
  }

  if (loading) return <div>Yükleniyor...</div>

  return (
    <div style={{ display: 'grid', gridTemplateColumns: 'minmax(0, 1.4fr) minmax(0, 1fr)', gap: '1.5rem', alignItems: 'start' }}>
      <div className="card">
        <h3 style={{ marginTop: 0 }}>SMTP Sunucu Ayarları</h3>
        <div className="form-grid-2">
          <label>
            Host
            <input type="text" placeholder="smtp.gmail.com" value={cur.host} onChange={(e) => setHost(e.target.value)} />
          </label>
          <label>
            Port
            <input type="number" value={cur.port} onChange={(e) => setPort(e.target.value)} />
          </label>
          <label>
            Kullanıcı Adı
            <input type="text" autoComplete="off" value={cur.username} onChange={(e) => setUsername(e.target.value)} />
          </label>
          <label>
            Şifre (Gmail için "App Password")
            <input type="password" autoComplete="off" value={cur.password} onChange={(e) => setPassword(e.target.value)} />
          </label>
          <label>
            Gönderen Adı
            <input type="text" value={cur.fromName} onChange={(e) => setFromName(e.target.value)} />
          </label>
          <label>
            Gönderen E-Posta
            <input type="email" value={cur.fromEmail} onChange={(e) => setFromEmail(e.target.value)} />
          </label>
          <label className="form-col-span-2">
            Uygulama Genel Adresi (davet/şifre sıfırlama bağlantıları)
            <input type="text" placeholder="https://erp.sirketiniz.com" value={cur.publicBaseUrl} onChange={(e) => setPublicBaseUrl(e.target.value)} />
          </label>
          <label className="field-checkbox form-col-span-2">
            <input type="checkbox" checked={cur.tlsEnabled} onChange={(e) => setTlsEnabled(e.target.checked)} />
            TLS/SSL Aktif (Port 587 → STARTTLS, Port 465 → implicit SSL otomatik uygulanır)
          </label>
        </div>
        <div className="card-actions">
          <button type="button" className="btn btn-primary" disabled={saving} onClick={onSave}>
            <Save size={16} /> {saving ? 'Kaydediliyor...' : 'Kaydet'}
          </button>
        </div>
      </div>

      <div className="card">
        <h3 style={{ marginTop: 0 }}>Bağlantıyı Test Et</h3>
        <p className="form-hint">Arka planda gerçek SMTP handshake + kimlik doğrulama denemesi yapılır.</p>
        <button type="button" className="btn btn-secondary" disabled={testing} onClick={onTestConnection}>
          <Plug size={15} /> {testing ? 'Test ediliyor...' : 'Bağlantıyı Test Et'}
        </button>
        {connLog && (
          <div
            style={{
              marginTop: '0.75rem',
              padding: '0.6rem 0.75rem',
              borderRadius: 'var(--radius-sm, 6px)',
              fontSize: '0.82rem',
              background: connLog.ok ? '#ecfdf5' : '#fef2f2',
              color: connLog.ok ? '#065f46' : '#991b1b',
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
          <button type="button" className="btn btn-secondary" disabled={testing} onClick={onTestSend}>
            <Send size={15} /> Test E-postası Gönder
          </button>
        </div>
      </div>
    </div>
  )
}

// ─────────────────────────────────────────────────────────────────────────────
function TemplateStudioTab({ onChanged }: { onChanged: () => void }) {
  const { showNotification } = useNotification()
  const [templates, setTemplates] = useState<EmailTemplate[]>([])
  const [selectedKey, setSelectedKey] = useState<string>('PASSWORD_RESET')
  const [subject, setSubject] = useState('')
  const [bodyHtml, setBodyHtml] = useState('')
  const [isActive, setIsActive] = useState(true)
  const [mode, setMode] = useState<'edit' | 'preview'>('edit')
  const [saving, setSaving] = useState(false)
  const editorRef = useRef<HTMLDivElement>(null)
  const subjectRef = useRef<HTMLInputElement>(null)
  const focusedField = useRef<'subject' | 'body'>('body')

  const meta = TEMPLATE_CATALOG.flatMap((c) => c.templates).find((t) => t.key === selectedKey)!

  const load = useCallback(() => {
    apiClient.get<EmailTemplate[]>('/api/settings/email/templates').then((res) => setTemplates(res.data))
  }, [])
  useEffect(load, [load])

  useEffect(() => {
    const t = templates.find((x) => x.templateKey === selectedKey)
    if (t) {
      setSubject(t.subject)
      setBodyHtml(t.bodyHtml)
      setIsActive(t.isActive ?? true)
      if (editorRef.current) editorRef.current.innerHTML = t.bodyHtml
    }
  }, [selectedKey, templates])

  const exec = (cmd: string, value?: string) => {
    editorRef.current?.focus()
    document.execCommand(cmd, false, value)
    if (editorRef.current) setBodyHtml(editorRef.current.innerHTML)
  }

  const insertVar = (v: string) => {
    const token = `{{${v}}}`
    if (focusedField.current === 'subject' && subjectRef.current) {
      const el = subjectRef.current
      const start = el.selectionStart ?? el.value.length
      const end = el.selectionEnd ?? el.value.length
      const next = el.value.slice(0, start) + token + el.value.slice(end)
      setSubject(next)
      requestAnimationFrame(() => {
        el.focus()
        el.setSelectionRange(start + token.length, start + token.length)
      })
    } else {
      editorRef.current?.focus()
      document.execCommand('insertText', false, token)
      if (editorRef.current) setBodyHtml(editorRef.current.innerHTML)
    }
  }

  const onSave = async () => {
    setSaving(true)
    try {
      await apiClient.put(`/api/settings/email/templates/${selectedKey}`, { subject, bodyHtml, isActive })
      showNotification({ type: 'success', title: 'Şablon Kaydedildi', message: `${TEMPLATE_LABEL[selectedKey]} güncellendi.` })
      load()
      onChanged()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: err.response?.data?.message ?? 'Şablon kaydedilemedi' })
    } finally {
      setSaving(false)
    }
  }

  return (
    <div style={{ display: 'grid', gridTemplateColumns: 'minmax(0, 260px) minmax(0, 1fr)', gap: '1.25rem', alignItems: 'start' }}>
      <div className="card" style={{ padding: '0.5rem' }}>
        {TEMPLATE_CATALOG.map((cat) => (
          <div key={cat.category} style={{ marginBottom: '0.5rem' }}>
            <div className="form-hint" style={{ padding: '0.35rem 0.5rem', fontWeight: 700 }}>{cat.category}</div>
            {cat.templates.map((t) => {
              const tpl = templates.find((x) => x.templateKey === t.key)
              return (
                <button
                  key={t.key}
                  type="button"
                  onClick={() => setSelectedKey(t.key)}
                  style={{
                    display: 'flex',
                    justifyContent: 'space-between',
                    alignItems: 'center',
                    width: '100%',
                    textAlign: 'left',
                    padding: '0.45rem 0.55rem',
                    borderRadius: 'var(--radius-sm, 6px)',
                    border: 'none',
                    cursor: 'pointer',
                    fontSize: '0.83rem',
                    background: selectedKey === t.key ? 'var(--color-primary-bg-soft, #eff6ff)' : 'transparent',
                    color: selectedKey === t.key ? 'var(--color-primary, #2563eb)' : 'inherit',
                    fontWeight: selectedKey === t.key ? 700 : 400,
                  }}
                >
                  <span>{t.label}</span>
                  {tpl && !tpl.isActive && <span className="status-badge status-badge-gray" style={{ fontSize: '0.62rem' }}>PASİF</span>}
                </button>
              )
            })}
          </div>
        ))}
      </div>

      <div className="card">
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '0.75rem', flexWrap: 'wrap' }}>
          <h3 style={{ margin: 0 }}>{TEMPLATE_LABEL[selectedKey]}</h3>
          <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <label className="field-checkbox" style={{ margin: 0 }}>
              <input type="checkbox" checked={isActive} onChange={(e) => setIsActive(e.target.checked)} /> Aktif
            </label>
            <div className="tabs-bar" style={{ margin: 0 }}>
              <button type="button" className={`tabs-tab${mode === 'edit' ? ' tabs-tab-active' : ''}`} onClick={() => setMode('edit')}>
                Editör
              </button>
              <button type="button" className={`tabs-tab${mode === 'preview' ? ' tabs-tab-active' : ''}`} onClick={() => setMode('preview')}>
                Canlı Önizleme
              </button>
            </div>
          </div>
        </div>

        <label style={{ marginTop: '0.75rem', display: 'block' }}>
          Konu (Subject)
          <input
            ref={subjectRef}
            value={subject}
            onFocus={() => (focusedField.current = 'subject')}
            onChange={(e) => setSubject(e.target.value)}
            placeholder="Örn: Siparişiniz Alındı - Fatura No: {{fatura_no}}"
          />
        </label>

        <div style={{ display: 'flex', flexWrap: 'wrap', gap: '0.3rem', margin: '0.6rem 0' }}>
          {meta.vars.map((v) => (
            <button
              key={v}
              type="button"
              className="status-badge status-badge-blue"
              style={{ cursor: 'pointer', border: '1px solid var(--color-border)' }}
              onClick={() => insertVar(v)}
              title="İmlecin olduğu yere ekle"
            >
              {`{{${v}}}`}
            </button>
          ))}
        </div>

        {mode === 'edit' ? (
          <>
            <div style={{ display: 'flex', gap: '0.15rem', marginBottom: '0.35rem', flexWrap: 'wrap' }}>
              <button type="button" className="icon-btn" title="Kalın" onClick={() => exec('bold')}><Bold size={15} /></button>
              <button type="button" className="icon-btn" title="İtalik" onClick={() => exec('italic')}><Italic size={15} /></button>
              <button type="button" className="icon-btn" title="Altı Çizili" onClick={() => exec('underline')}><Underline size={15} /></button>
              <label className="icon-btn" title="Renk" style={{ display: 'inline-flex', alignItems: 'center', cursor: 'pointer' }}>
                <Palette size={15} />
                <input type="color" style={{ width: 0, height: 0, opacity: 0 }} onChange={(e) => exec('foreColor', e.target.value)} />
              </label>
              <button type="button" className="icon-btn" title="Madde İşaretli Liste" onClick={() => exec('insertUnorderedList')}><List size={15} /></button>
              <button type="button" className="icon-btn" title="Numaralı Liste" onClick={() => exec('insertOrderedList')}><ListOrdered size={15} /></button>
              <button
                type="button"
                className="icon-btn"
                title="Bağlantı Ekle"
                onClick={async () => {
                  const url = await promptDialog('Bağlantı adresi (https://...)')
                  if (url) exec('createLink', url)
                }}
              >
                <Link2 size={15} />
              </button>
              <button
                type="button"
                className="icon-btn"
                title="Tablo Ekle (2x2)"
                onClick={() =>
                  exec(
                    'insertHTML',
                    '<table border="1" cellpadding="6" style="border-collapse:collapse"><tr><td>&nbsp;</td><td>&nbsp;</td></tr><tr><td>&nbsp;</td><td>&nbsp;</td></tr></table>',
                  )
                }
              >
                <Table size={15} />
              </button>
            </div>
            <div
              ref={editorRef}
              contentEditable
              suppressContentEditableWarning
              onFocus={() => (focusedField.current = 'body')}
              onInput={(e) => setBodyHtml((e.target as HTMLDivElement).innerHTML)}
              style={{
                minHeight: '260px',
                border: '1px solid var(--color-border-strong, #cbd5e1)',
                borderRadius: 'var(--radius-sm, 6px)',
                padding: '0.75rem',
                fontSize: '0.88rem',
                lineHeight: 1.5,
                background: 'var(--color-surface, #fff)',
                overflowY: 'auto',
              }}
            />
            <details style={{ marginTop: '0.5rem' }}>
              <summary className="form-hint" style={{ cursor: 'pointer' }}>HTML kaynağını düzenle</summary>
              <textarea
                value={bodyHtml}
                onChange={(e) => {
                  setBodyHtml(e.target.value)
                  if (editorRef.current) editorRef.current.innerHTML = e.target.value
                }}
                rows={8}
                style={{ width: '100%', fontFamily: 'monospace', fontSize: '0.78rem', marginTop: '0.35rem' }}
              />
            </details>
          </>
        ) : (
          <div style={{ border: '1px solid var(--color-border)', borderRadius: 'var(--radius-sm, 6px)', overflow: 'hidden' }}>
            <div style={{ background: '#f1f5f9', padding: '0.6rem 0.9rem', borderBottom: '1px solid var(--color-border)', fontSize: '0.82rem' }}>
              <strong>Konu:</strong> {applyMock(subject) || <span className="form-hint">(boş)</span>}
            </div>
            <div
              style={{ padding: '1rem', fontSize: '0.9rem', lineHeight: 1.55, background: '#fff', color: '#0f172a' }}
              dangerouslySetInnerHTML={{ __html: sanitizeHtml(applyMock(bodyHtml)) }}
            />
          </div>
        )}

        <div className="card-actions" style={{ marginTop: '1rem' }}>
          <button type="button" className="btn btn-primary" disabled={saving} onClick={onSave}>
            <Save size={16} /> {saving ? 'Kaydediliyor...' : 'Şablonu Kaydet'}
          </button>
        </div>
      </div>
    </div>
  )
}

// ─────────────────────────────────────────────────────────────────────────────
function LogsTab() {
  const [logs, setLogs] = useState<EmailLog[]>([])
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    apiClient
      .get<EmailLog[]>('/api/settings/email/logs', { params: { limit: 200 } })
      .then((res) => setLogs(res.data))
      .finally(() => setLoading(false))
  }, [])

  return (
    <div className="card">
      <h3 style={{ marginTop: 0 }}>Mail Gönderim Logları</h3>
      {loading ? (
        <div>Yükleniyor...</div>
      ) : (
        <div style={{ overflowX: 'auto' }}>
          <table className="items-table">
            <thead>
              <tr>
                <th>Tarih</th>
                <th>Alıcı</th>
                <th>Şablon Türü</th>
                <th>Konu</th>
                <th>Belge No</th>
                <th>Durum</th>
              </tr>
            </thead>
            <tbody>
              {logs.length === 0 && (
                <tr>
                  <td colSpan={6} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                    Henüz gönderilmiş mail yok.
                  </td>
                </tr>
              )}
              {logs.map((l) => (
                <tr key={l.id}>
                  <td style={{ whiteSpace: 'nowrap' }}>{new Date(l.sentAt).toLocaleString('tr-TR')}</td>
                  <td>{l.toEmail}</td>
                  <td>{l.templateKey ? TEMPLATE_LABEL[l.templateKey] ?? l.templateKey : '-'}</td>
                  <td>{l.subject ?? '-'}</td>
                  <td>{l.documentNumber ?? '-'}</td>
                  <td>
                    {l.status === 'SUCCESS' ? (
                      <span className="status-badge status-badge-green">Başarılı</span>
                    ) : (
                      <span className="status-badge status-badge-red" title={l.errorMessage ?? ''}>
                        Başarısız
                      </span>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  )
}
