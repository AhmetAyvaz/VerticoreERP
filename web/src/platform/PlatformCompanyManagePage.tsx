import { Building2 } from 'lucide-react'
import { useCallback, useEffect, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { apiClient } from '../api/client'
import { Modal } from '../components/Modal'
import { PageHeader } from '../components/PageHeader'
import { useAuth } from '../auth/AuthContext'
import { useNotification } from '../layout/NotificationContext'
import { CreditCell, type CreditSummary } from './PlatformDashboardPage'
import { MODULE_LABEL, PRESENCE_LABEL, STATUS_LABEL } from './platformLabels'

interface CompanyInfo {
  id: number
  name: string
  status: string
  trialEndsAt?: string | null
  planCode?: string | null
  maxUsers?: number | null
  suspendedReason?: string | null
  activeMembers?: number
}

interface MemberPresence {
  userId: number
  username: string
  fullName: string
  role: string
  state: string
  lastActivityAt: string | null
}

interface CreditSnapshot {
  id: number
  credits: number | null
  lastBoughtQuantity: number | null
  contractEnd: string | null
  isPrepaid: boolean | null
  needToBuy: boolean | null
  detail: string | null
  errorMessage: string | null
  capturedAt: string
}

interface CreditDetail {
  current: CreditSummary
  history: CreditSnapshot[]
  configured: boolean
}

type Tab = 'STATUS' | 'CONFIG' | 'MODULES' | 'USERS' | 'CREDIT' | 'DIFF'
const TABS: { key: Tab; label: string }[] = [
  { key: 'STATUS', label: 'Durum & Paket' },
  { key: 'CONFIG', label: 'Yapılandırma' },
  { key: 'MODULES', label: 'Modüller' },
  { key: 'USERS', label: 'Kullanıcılar' },
  { key: 'CREDIT', label: 'e-Fatura Kontör' },
  { key: 'DIFF', label: 'Standarttan Farklar' },
]

/** Şirket uygulamasından kaldırılan, yalnızca platform ekibinin destek oturumunda düzenlediği ayar ekranları. */
const CONFIG_SCREENS: { route: string; title: string; text: string }[] = [
  { route: '/system/control-panel', title: 'Kontrol Paneli', text: 'Süreç parametreleri, alan tanımları, Excel içe aktarma, veri denetimi.' },
  { route: '/settings/workflows', title: 'İş Akışı', text: 'Belge durum geçişleri ve onay kuralları.' },
  { route: '/settings/numerators', title: 'Numaratör', text: 'Belge numara biçimleri.' },
  { route: '/settings/document-templates', title: 'Belge Şablonları', text: 'Yazdırma ve e-belge şablonları.' },
  { route: '/system/integrations', title: 'Entegrasyonlar', text: 'e-Fatura sağlayıcı ve diğer bağlantılar (kimlik bilgileri şifreli).' },
  { route: '/system/email-settings', title: 'E-Mail (SMTP)', text: 'Şirketin giden e-posta ayarları.' },
  { route: '/system/sms-settings', title: 'SMS', text: 'Şirketin SMS sağlayıcı ayarları.' },
  { route: '/platform/companies/:id', title: 'Şirket Profili', text: 'Unvan, vergi, adres, mali müşavir ve logo bilgileri.' },
]

const errMsg = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback
const fmt = (iso: string | null | undefined) => (iso ? new Date(iso).toLocaleString('tr-TR', { dateStyle: 'short', timeStyle: 'short' }) : '—')

/** Platform: tek şirketin durumu/paketi, açık modülleri, kullanıcı aktifliği ve kontörü. */
export function PlatformCompanyManagePage() {
  const { id } = useParams()
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const { startSupport } = useAuth()
  const [supportOpen, setSupportOpen] = useState(false)
  const [supportReason, setSupportReason] = useState('')
  const [supportBusy, setSupportBusy] = useState(false)
  const [supportTarget, setSupportTarget] = useState('/')
  const [tab, setTab] = useState<Tab>('STATUS')
  const [company, setCompany] = useState<CompanyInfo | null>(null)

  const loadCompany = useCallback(() => {
    apiClient.get<CompanyInfo>(`/api/platform/companies/${id}`).then((r) => setCompany(r.data))
  }, [id])
  useEffect(loadCompany, [loadCompany])

  if (!company) return <p style={{ color: 'var(--color-text-muted)' }}>Yükleniyor…</p>

  return (
    <div>
      <PageHeader
        breadcrumb={['Platform', 'Şirketler', company.name]}
        title={company.name}
        badge={{ icon: Building2, text: STATUS_LABEL[company.status] ?? company.status }}
        actions={
          <div style={{ display: 'flex', gap: 8 }}>
            <button type="button" className="btn btn-secondary" onClick={() => { setSupportTarget('/'); setSupportOpen(true) }} disabled={company.status === 'SUSPENDED' || company.status === 'CLOSED'}>
              Şirket adına gir (destek)
            </button>
            <button type="button" className="btn btn-secondary" onClick={() => navigate('/platform/companies')}>Listeye dön</button>
          </div>
        }
      />
      <div className="tab-bar" style={{ display: 'flex', gap: 4, flexWrap: 'wrap', marginBottom: 'var(--space-3)' }}>
        {TABS.map((t) => (
          <button key={t.key} type="button" className={`btn btn-sm ${tab === t.key ? 'btn-primary' : 'btn-ghost'}`} onClick={() => setTab(t.key)}>
            {t.label}
          </button>
        ))}
      </div>
      {tab === 'STATUS' && <StatusTab company={company} onSaved={loadCompany} notify={showNotification} />}
      {tab === 'CONFIG' && (
        <div className="card">
          <p className="form-hint" style={{ marginTop: 0 }}>
            Bu ayarlar şirket uygulamasında görünmez; yalnızca sizin tarafınızdan, gerekçeli ve denetim izine yazılan bir destek oturumunda değiştirilir.
          </p>
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(260px, 1fr))', gap: '0.75rem' }}>
            {CONFIG_SCREENS.map((c) => (
              <button
                key={c.route}
                type="button"
                className="btn btn-secondary"
                style={{ textAlign: 'left', display: 'block', height: 'auto', whiteSpace: 'normal' }}
                onClick={() => {
                  if (c.route.startsWith('/platform/')) {
                    navigate('/platform/companies/' + company.id)
                    return
                  }
                  setSupportTarget(c.route)
                  setSupportOpen(true)
                }}
              >
                <strong>{c.title}</strong>
                <span className="form-hint" style={{ display: 'block' }}>{c.text}</span>
              </button>
            ))}
          </div>
        </div>
      )}
      {tab === 'MODULES' && <ModulesTab companyId={company.id} notify={showNotification} />}
      {tab === 'USERS' && <UsersTab companyId={company.id} maxUsers={company.maxUsers ?? null} notify={showNotification} onChanged={loadCompany} />}
      {tab === 'CREDIT' && <CreditTab companyId={company.id} notify={showNotification} />}
      {tab === 'DIFF' && <DiffTab companyId={company.id} />}
      {supportOpen && (
        <Modal title={`Destek oturumu — ${company.name}`} onClose={() => setSupportOpen(false)}>
          <p className="form-hint">
            Şirket adına en fazla 60 dakikalığına, yönetici yetkisiyle çalışırsınız. Gerekçe ve yaptığınız her değişiklik şirketin denetim izine
            kaydedilir; şirket destek erişimini kapatmışsa giriş reddedilir.
          </p>
          <label>
            Gerekçe (en az 10 karakter)
            <textarea rows={3} value={supportReason} onChange={(e) => setSupportReason(e.target.value)} placeholder="ör. Müşteri fatura ekranında hata bildirdi (talep no: 1234)" />
          </label>
          <div className="card-actions">
            <button
              type="button"
              className="btn btn-primary"
              disabled={supportBusy || supportReason.trim().length < 10}
              onClick={async () => {
                setSupportBusy(true)
                try {
                  await startSupport(company.id, supportReason.trim())
                  window.location.assign(supportTarget)
                } catch (e) {
                  showNotification({ type: 'error', title: 'Destek oturumu açılamadı', message: errMsg(e, 'Hata') })
                  setSupportBusy(false)
                }
              }}
            >
              Oturumu başlat
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}

type Notify = ReturnType<typeof useNotification>['showNotification']

function StatusTab({ company, onSaved, notify }: { company: CompanyInfo; onSaved: () => void; notify: Notify }) {
  const [status, setStatus] = useState(company.status)
  const [trialEndsAt, setTrialEndsAt] = useState(company.trialEndsAt ?? '')
  const [planCode, setPlanCode] = useState(company.planCode ?? '')
  const [maxUsers, setMaxUsers] = useState(company.maxUsers ? String(company.maxUsers) : '')
  const [reason, setReason] = useState(company.suspendedReason ?? '')
  const [saving, setSaving] = useState(false)

  const save = async () => {
    setSaving(true)
    try {
      await apiClient.put(`/api/platform/companies/${company.id}/lifecycle`, {
        status,
        trialEndsAt: status === 'TRIAL' && trialEndsAt ? trialEndsAt : null,
        planCode: planCode.trim() || null,
        maxUsers: maxUsers.trim() ? Number(maxUsers) : null,
        suspendedReason: reason.trim() || null,
      })
      notify({ type: 'success', title: 'Kaydedildi', message: 'Şirket durumu/paketi güncellendi.' })
      onSaved()
    } catch (e) {
      notify({ type: 'error', title: 'Kaydedilemedi', message: errMsg(e, 'Hata') })
    } finally {
      setSaving(false)
    }
  }

  return (
    <div className="card" style={{ maxWidth: 640 }}>
      <div className="form-grid-2">
        <label>
          Durum
          <select value={status} onChange={(e) => setStatus(e.target.value)}>
            {Object.entries(STATUS_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
          </select>
        </label>
        {status === 'TRIAL' && (
          <label>
            Deneme bitiş tarihi
            <input type="date" value={trialEndsAt} onChange={(e) => setTrialEndsAt(e.target.value)} />
          </label>
        )}
        <label>
          Paket kodu
          <input value={planCode} onChange={(e) => setPlanCode(e.target.value)} placeholder="ör. BASLANGIC, PROFESYONEL" />
        </label>
        <label>
          Lisanslı kullanıcı sayısı (boş = sınırsız)
          <input type="number" min={1} value={maxUsers} onChange={(e) => setMaxUsers(e.target.value)} />
        </label>
        {(status === 'SUSPENDED' || status === 'CLOSED') && (
          <label className="form-col-span-2">
            Askıya alma / kapatma nedeni (kullanıcıya gösterilir)
            <input value={reason} onChange={(e) => setReason(e.target.value)} />
          </label>
        )}
      </div>
      <p className="form-hint">
        Askıdaki veya kapalı şirkete giriş yapılamaz; açık oturumları ilk istekte düşer. Kullanıcı: {company.activeMembers ?? 0}
        {company.maxUsers ? ` / ${company.maxUsers}` : ''}.
      </p>
      <div className="card-actions">
        <button type="button" className="btn btn-primary" onClick={save} disabled={saving}>Kaydet</button>
      </div>
    </div>
  )
}

function ModulesTab({ companyId, notify }: { companyId: number; notify: Notify }) {
  const [modules, setModules] = useState<Record<string, boolean> | null>(null)
  useEffect(() => {
    apiClient.get<Record<string, boolean>>(`/api/platform/companies/${companyId}/modules`).then((r) => setModules(r.data))
  }, [companyId])

  const save = async () => {
    try {
      const r = await apiClient.put<Record<string, boolean>>(`/api/platform/companies/${companyId}/modules`, modules)
      setModules(r.data)
      notify({ type: 'success', title: 'Kaydedildi', message: 'Modül paketi güncellendi (birkaç saniye içinde menüye yansır).' })
    } catch (e) {
      notify({ type: 'error', title: 'Kaydedilemedi', message: errMsg(e, 'Hata') })
    }
  }

  if (!modules) return <p style={{ color: 'var(--color-text-muted)' }}>Yükleniyor…</p>
  return (
    <div className="card" style={{ maxWidth: 520 }}>
      <p className="form-hint">Kapalı modül şirketin menüsünden kaldırılır ve API erişimi reddedilir. Sistem ve kullanıcı yönetimi hiçbir zaman kapatılamaz.</p>
      {Object.entries(modules).map(([k, enabled]) => (
        <label key={k} className="field-checkbox">
          <input type="checkbox" checked={enabled} onChange={(e) => setModules({ ...modules, [k]: e.target.checked })} />
          {MODULE_LABEL[k] ?? k}
        </label>
      ))}
      <div className="card-actions">
        <button type="button" className="btn btn-primary" onClick={save}>Kaydet</button>
      </div>
    </div>
  )
}

function UsersTab({ companyId, maxUsers, notify, onChanged }: { companyId: number; maxUsers: number | null; notify: Notify; onChanged: () => void }) {
  const [rows, setRows] = useState<MemberPresence[]>([])
  const [username, setUsername] = useState('')
  const [role, setRole] = useState('MUHASEBECI')

  const load = useCallback(() => {
    apiClient.get<MemberPresence[]>(`/api/platform/companies/${companyId}/presence`).then((r) => setRows(r.data))
  }, [companyId])
  useEffect(() => {
    load()
    const t = window.setInterval(load, 20_000)
    return () => window.clearInterval(t)
  }, [load])

  const addMember = async () => {
    try {
      await apiClient.post(`/api/platform/companies/${companyId}/members`, { username: username.trim(), role })
      notify({ type: 'success', title: 'Üye eklendi', message: `${username} bu şirkete ${role} rolüyle üye yapıldı.` })
      setUsername('')
      load()
      onChanged()
    } catch (e) {
      notify({ type: 'error', title: 'Eklenemedi', message: errMsg(e, 'Hata') })
    }
  }

  const color = (s: string) => (s === 'ACTIVE' ? 'var(--color-success, #16a34a)' : s === 'PASSIVE' ? 'var(--color-warning, #d97706)' : 'var(--color-text-muted)')
  return (
    <div>
      <div className="card" style={{ marginBottom: 'var(--space-3)' }}>
        <div style={{ display: 'flex', gap: 8, alignItems: 'flex-end', flexWrap: 'wrap' }}>
          <label>
            Var olan kullanıcıyı üye yap (kullanıcı adı)
            <input value={username} onChange={(e) => setUsername(e.target.value)} placeholder="ör. mali.musavir" />
          </label>
          <label>
            Rol
            <select value={role} onChange={(e) => setRole(e.target.value)}>
              {['ADMIN', 'MANAGER', 'MUHASEBECI', 'SATIS_PERSONELI', 'DEPO_SORUMLUSU', 'KASIYER'].map((r) => <option key={r} value={r}>{r}</option>)}
            </select>
          </label>
          <button type="button" className="btn btn-primary" onClick={addMember} disabled={!username.trim()}>Üye ekle</button>
        </div>
        <p className="form-hint">Kullanıcı sonraki girişinde bu şirketi şirket seçim ekranında görür. Lisans: {rows.length}{maxUsers ? ` / ${maxUsers}` : ''} kullanıcı.</p>
      </div>
      <div className="card">
        <div className="report-table-scroll">
          <table className="items-table">
            <thead>
              <tr><th>Kullanıcı</th><th>Ad Soyad</th><th>Rol</th><th>Durum</th><th>Son etkileşim</th></tr>
            </thead>
            <tbody>
              {rows.length === 0 && <tr><td colSpan={5} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Üye yok.</td></tr>}
              {rows.map((r) => (
                <tr key={r.userId}>
                  <td>{r.username}</td>
                  <td>{r.fullName}</td>
                  <td>{r.role}</td>
                  <td><strong style={{ color: color(r.state) }}>● {PRESENCE_LABEL[r.state] ?? r.state}</strong></td>
                  <td>{fmt(r.lastActivityAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        <p className="form-hint">Aktif: son 2 dk içinde işlem · Pasif: oturum açık, 2–30 dk hareketsiz · Kullanmıyor: oturum yok / 30 dk+ hareketsiz.</p>
      </div>
    </div>
  )
}

function CreditTab({ companyId, notify }: { companyId: number; notify: Notify }) {
  const [data, setData] = useState<CreditDetail | null>(null)
  const [busy, setBusy] = useState(false)
  useEffect(() => {
    apiClient.get<CreditDetail>(`/api/platform/companies/${companyId}/credit`).then((r) => setData(r.data))
  }, [companyId])

  const refresh = async () => {
    setBusy(true)
    try {
      const r = await apiClient.post<CreditDetail>(`/api/platform/companies/${companyId}/credit/refresh`)
      setData(r.data)
      notify({ type: 'success', title: 'Güncellendi', message: 'Kontör bilgisi Uyumsoft\'tan alındı.' })
    } catch (e) {
      notify({ type: 'error', title: 'Sorgulanamadı', message: errMsg(e, 'Hata') })
    } finally {
      setBusy(false)
    }
  }

  if (!data) return <p style={{ color: 'var(--color-text-muted)' }}>Yükleniyor…</p>
  const cur = data.current
  const latest = data.history[0]
  return (
    <div>
      <div className="kpi-grid">
        <div className="kpi-card"><div className="kpi-card-label">Kalan kontör</div><div className="kpi-card-value"><CreditCell c={cur} /></div></div>
        <div className="kpi-card"><div className="kpi-card-label">Son alınan miktar</div><div className="kpi-card-value">{latest?.lastBoughtQuantity ?? '—'}</div></div>
        <div className="kpi-card"><div className="kpi-card-label">Sözleşme bitişi</div><div className="kpi-card-value">{cur.contractEnd ? new Date(cur.contractEnd).toLocaleDateString('tr-TR') : '—'}</div></div>
        <div className="kpi-card"><div className="kpi-card-label">Son 30 günde sistemin gönderdiği e-belge</div><div className="kpi-card-value">{cur.sentLast30Days}</div></div>
      </div>
      <div className="card">
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 8 }}>
          <strong>Kontör geçmişi</strong>
          <button type="button" className="btn btn-primary btn-sm" onClick={refresh} disabled={busy}>{busy ? 'Sorgulanıyor…' : 'Uyumsoft\'tan şimdi yenile'}</button>
        </div>
        {!data.configured && <p className="form-hint">Henüz sorgulanmadı. Şirketin aktif bir Uyumsoft e-Dönüşüm entegrasyonu (kullanıcı adı/şifre) tanımlı olmalıdır.</p>}
        <div className="report-table-scroll">
          <table className="items-table">
            <thead><tr><th>Tarih</th><th>Kalan</th><th>Ürün dökümü</th><th>Ön ödemeli</th><th>Satın alma gerekli</th><th>Sonuç</th></tr></thead>
            <tbody>
              {data.history.length === 0 && <tr><td colSpan={6} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Kayıt yok.</td></tr>}
              {data.history.map((h) => (
                <tr key={h.id}>
                  <td>{fmt(h.capturedAt)}</td>
                  <td>{h.credits ?? '—'}</td>
                  <td>{h.detail ?? '—'}</td>
                  <td>{h.isPrepaid == null ? '—' : h.isPrepaid ? 'Evet' : 'Hayır'}</td>
                  <td>{h.needToBuy == null ? '—' : h.needToBuy ? 'Evet' : 'Hayır'}</td>
                  <td style={{ color: h.errorMessage ? 'var(--color-danger, #dc2626)' : undefined }}>{h.errorMessage ?? 'Başarılı'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  )
}

interface ConfigDiff {
  changedParameters: { key: string; title: string; module: string; value: string; defaultValue: string }[]
  closedModules: string[]
  customRoleCount: number
  integrations: { category: string; provider: string; active: boolean; testMode: boolean }[]
  parameterTotal: number
}

/** Şirketin standart (katalog varsayılanı) yapıdan farklı ayarları: hangi kurallar/modeller bu şirkette farklı çalışıyor. */
function DiffTab({ companyId }: { companyId: number }) {
  const [data, setData] = useState<ConfigDiff | null>(null)
  useEffect(() => {
    apiClient.get<ConfigDiff>(`/api/platform/companies/${companyId}/config-diff`).then((r) => setData(r.data))
  }, [companyId])
  if (!data) return <p style={{ color: 'var(--color-text-muted)' }}>Yükleniyor…</p>
  return (
    <div>
      <div className="kpi-grid">
        <div className="kpi-card"><div className="kpi-card-label">Standarttan farklı ayar</div><div className="kpi-card-value">{data.changedParameters.length} / {data.parameterTotal}</div></div>
        <div className="kpi-card"><div className="kpi-card-label">Kapalı modül</div><div className="kpi-card-value">{data.closedModules.length ? data.closedModules.map((m) => MODULE_LABEL[m] ?? m).join(', ') : 'Yok'}</div></div>
        <div className="kpi-card"><div className="kpi-card-label">Özel rol</div><div className="kpi-card-value">{data.customRoleCount}</div></div>
        <div className="kpi-card"><div className="kpi-card-label">Entegrasyon</div><div className="kpi-card-value" style={{ fontSize: '0.95rem' }}>{data.integrations.length ? data.integrations.map((i) => `${i.provider}${i.active ? '' : ' (pasif)'}`).join(', ') : 'Yok'}</div></div>
      </div>
      <div className="card">
        <div className="report-table-scroll">
          <table className="items-table">
            <thead><tr><th>Modül</th><th>Ayar</th><th>Bu şirkette</th><th>Standart</th></tr></thead>
            <tbody>
              {data.changedParameters.length === 0 && <tr><td colSpan={4} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Bu şirket tüm ayarlarda standart yapıyı kullanıyor.</td></tr>}
              {data.changedParameters.map((p) => (
                <tr key={p.key}>
                  <td>{p.module}</td>
                  <td><div>{p.title}</div><code style={{ fontSize: '0.72rem', color: 'var(--color-text-muted)' }}>{p.key}</code></td>
                  <td><strong>{p.value === '' ? '(boş)' : p.value}</strong></td>
                  <td style={{ color: 'var(--color-text-muted)' }}>{p.defaultValue === '' ? '(boş)' : p.defaultValue}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  )
}
