import { Building2 } from 'lucide-react'
import { useCallback, useEffect, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { apiClient } from '../api/client'
import { confirmDialog } from '../components/ConfirmDialog'
import { Modal } from '../components/Modal'
import { PageHeader } from '../components/PageHeader'
import { downloadFromApi } from '../utils/downloadBlob'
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
  isTemplate?: boolean | null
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

type Tab = 'STATUS' | 'OFFBOARD' | 'HEALTH' | 'ACTIVITY' | 'CONFIG' | 'MODULES' | 'USERS' | 'CREDIT' | 'DIFF'
const TABS: { key: Tab; label: string }[] = [
  { key: 'STATUS', label: 'Durum & Paket' },
  { key: 'HEALTH', label: 'Sağlık & Abonelik' },
  { key: 'ACTIVITY', label: 'Faaliyet' },
  { key: 'CONFIG', label: 'Yapılandırma' },
  { key: 'MODULES', label: 'Paket & Erişim' },
  { key: 'USERS', label: 'Kullanıcılar' },
  { key: 'CREDIT', label: 'e-Fatura Kontör' },
  { key: 'DIFF', label: 'Standarttan Farklar' },
  { key: 'OFFBOARD', label: 'Kapatma & Silme' },
]

/**
 * Şirket uygulamasından kaldırılan, yalnızca platform ekibinin düzenlediği ayar ekranları. "Yapılandırma erişimi"
 * (bkz. startConfig) destek oturumundan FARKLI - şirketin normal ortamına girilmez, yalnızca bu dar sayfa kümesi
 * açılır (/config/...). Şirket Profili istisna: zaten platformun kendi ekranı, ayrıca erişim açmaya gerek yok.
 */
const CONFIG_SCREENS: { route: string; title: string; text: string }[] = [
  { route: '/config/control-panel', title: 'Kontrol Paneli', text: 'Süreç parametreleri, alan tanımları, Excel içe aktarma, veri denetimi.' },
  { route: '/config/workflows', title: 'İş Akışı', text: 'Belge durum geçişleri ve onay kuralları.' },
  { route: '/config/numerators', title: 'Numaratör', text: 'Belge numara biçimleri.' },
  { route: '/config/document-templates', title: 'Belge Şablonları', text: 'Yazdırma ve e-belge şablonları.' },
  { route: '/config/integrations', title: 'Entegrasyonlar', text: 'e-Fatura sağlayıcı ve diğer bağlantılar (kimlik bilgileri şifreli).' },
  { route: '/config/email-settings', title: 'E-Mail (SMTP)', text: 'Şirketin giden e-posta ayarları.' },
  { route: '/config/sms-settings', title: 'SMS', text: 'Şirketin SMS sağlayıcı ayarları.' },
  { route: '/platform/companies/:id', title: 'Şirket Profili', text: 'Unvan, vergi, adres, mali müşavir ve logo bilgileri.' },
]

const errMsg = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback
const fmt = (iso: string | null | undefined) => (iso ? new Date(iso).toLocaleString('tr-TR', { dateStyle: 'short', timeStyle: 'short' }) : '—')

/** Platform: tek şirketin durumu/paketi, açık modülleri, kullanıcı aktifliği ve kontörü. */
export function PlatformCompanyManagePage() {
  const { id } = useParams()
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const { startSupport, startConfig } = useAuth()
  const [supportOpen, setSupportOpen] = useState(false)
  const [supportReason, setSupportReason] = useState('')
  const [supportBusy, setSupportBusy] = useState(false)
  const [configOpen, setConfigOpen] = useState(false)
  const [configReason, setConfigReason] = useState('')
  const [configBusy, setConfigBusy] = useState(false)
  const [configTarget, setConfigTarget] = useState('/config/control-panel')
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
            <button type="button" className="btn btn-secondary" onClick={() => setSupportOpen(true)} disabled={company.status === 'SUSPENDED' || company.status === 'CLOSED'}>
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
      {tab === 'STATUS' && (
        <>
          <StatusTab company={company} onSaved={loadCompany} notify={showNotification} />
          <QuotaCard companyId={company.id} notify={showNotification} />
        </>
      )}
      {tab === 'OFFBOARD' && <OffboardTab company={company} notify={showNotification} onChanged={loadCompany} />}
      {tab === 'HEALTH' && <HealthTab companyId={company.id} notify={showNotification} onChanged={loadCompany} />}
      {tab === 'ACTIVITY' && <ActivityTab companyId={company.id} notify={showNotification} />}
      {tab === 'CONFIG' && (
        <div className="card">
          <p className="form-hint" style={{ marginTop: 0 }}>
            Bu ayarlar şirket uygulamasında görünmez; yalnızca sizin tarafınızdan değiştirilir. Şirketin normal ortamına girmeden, dar kapsamlı bir
            "Yapılandırma Erişimi" açılır (en fazla 30 dk); her değişiklik denetim izine yazılır ve şirkete bildirim gider.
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
                  setConfigTarget(c.route)
                  setConfigOpen(true)
                }}
              >
                <strong>{c.title}</strong>
                <span className="form-hint" style={{ display: 'block' }}>{c.text}</span>
              </button>
            ))}
          </div>
        </div>
      )}
      {tab === 'MODULES' && <ModulesTab companyId={company.id} currentPlan={company.planCode ?? null} notify={showNotification} />}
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
                  window.location.assign('/')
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
      {configOpen && (
        <Modal title={`Yapılandırma Erişimi — ${company.name}`} onClose={() => setConfigOpen(false)}>
          <p className="form-hint">
            Şirketin normal ortamına girmezsiniz; yalnızca Sistem ayarlarını en fazla 30 dakikalığına düzenlersiniz. Gerekçe ve her değişiklik
            denetim izine kaydedilir; şirkete bir bildirim gönderilir.
          </p>
          <label>
            Gerekçe (en az 10 karakter)
            <textarea rows={3} value={configReason} onChange={(e) => setConfigReason(e.target.value)} placeholder="ör. Fatura numaratör formatı değişikliği (talep no: 1234)" />
          </label>
          <div className="card-actions">
            <button
              type="button"
              className="btn btn-primary"
              disabled={configBusy || configReason.trim().length < 10}
              onClick={async () => {
                setConfigBusy(true)
                try {
                  await startConfig(company.id, configReason.trim())
                  window.location.assign(configTarget)
                } catch (e) {
                  showNotification({ type: 'error', title: 'Yapılandırma erişimi açılamadı', message: errMsg(e, 'Hata') })
                  setConfigBusy(false)
                }
              }}
            >
              Erişimi Başlat
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}

type Notify = ReturnType<typeof useNotification>['showNotification']

/** Şirket başına dakikalık istek kotası (gürültülü komşu koruması); boş = sınırsız. */
function QuotaCard({ companyId, notify }: { companyId: number; notify: Notify }) {
  const [value, setValue] = useState('')
  useEffect(() => {
    apiClient.get<{ rateLimitPerMinute: number | null }>(`/api/platform/companies/${companyId}/quota`).then((r) => setValue(r.data.rateLimitPerMinute ? String(r.data.rateLimitPerMinute) : ''))
  }, [companyId])
  const save = async () => {
    try {
      await apiClient.put(`/api/platform/companies/${companyId}/quota`, { rateLimitPerMinute: value.trim() ? Number(value) : null })
      notify({ type: 'success', title: 'Kaydedildi', message: 'İstek kotası güncellendi (yaklaşık 30 sn içinde etkinleşir).' })
    } catch (e) {
      notify({ type: 'error', title: 'Kaydedilemedi', message: errMsg(e, 'Hata') })
    }
  }
  return (
    <div className="card" style={{ maxWidth: 640, marginTop: 'var(--space-3)' }}>
      <h3 style={{ marginTop: 0 }}>Kota</h3>
      <p className="form-hint">Şirketin dakikada yapabileceği en fazla istek. Aşılırsa 429 döner ve bir süre beklenir. Boş bırakılırsa sınırsızdır (en az 10).</p>
      <div style={{ display: 'flex', gap: 8, alignItems: 'end' }}>
        <label>
          İstek / dakika
          <input type="number" min={10} value={value} onChange={(e) => setValue(e.target.value)} placeholder="Sınırsız" style={{ width: 140 }} />
        </label>
        <button type="button" className="btn btn-primary" onClick={save}>Kaydet</button>
      </div>
    </div>
  )
}

function StatusTab({ company, onSaved, notify }: { company: CompanyInfo; onSaved: () => void; notify: Notify }) {
  const [status, setStatus] = useState(company.status)
  const [trialEndsAt, setTrialEndsAt] = useState(company.trialEndsAt ?? '')
  const [planCode] = useState(company.planCode ?? '')
  const [maxUsers, setMaxUsers] = useState(company.maxUsers ? String(company.maxUsers) : '')
  const [reason, setReason] = useState(company.suspendedReason ?? '')
  const [saving, setSaving] = useState(false)
  const [templateBusy, setTemplateBusy] = useState(false)

  const toggleTemplate = async () => {
    setTemplateBusy(true)
    try {
      await apiClient.put(`/api/platform/companies/${company.id}/template`, { isTemplate: !company.isTemplate })
      notify({ type: 'success', title: 'Kaydedildi', message: company.isTemplate ? 'Şablon işareti kaldırıldı.' : 'Şirket şablon olarak işaretlendi.' })
      onSaved()
    } catch (e) {
      notify({ type: 'error', title: 'Kaydedilemedi', message: errMsg(e, 'Hata') })
    } finally {
      setTemplateBusy(false)
    }
  }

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
            Deneme bitiş tarihi <span style={{ color: 'var(--color-danger)' }}>*</span>
            <input type="date" required value={trialEndsAt} onChange={(e) => setTrialEndsAt(e.target.value)} min={new Date().toISOString().slice(0, 10)} />
            <span className="form-hint">Zorunludur - boş bırakılırsa deneme süresiz sayılamaz, kaydedilemez.</span>
          </label>
        )}
        <label>
          Paket
          <input value={planCode} disabled placeholder="Paket seçilmedi" />
          <span className="form-hint">Paket "Paket & Erişim" sekmesinden uygulanır.</span>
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
        <button type="button" className="btn btn-primary" onClick={save} disabled={saving || (status === 'TRIAL' && !trialEndsAt)}>Kaydet</button>
        <button type="button" className="btn btn-secondary" onClick={toggleTemplate} disabled={templateBusy}>
          {company.isTemplate ? 'Şablon İşaretini Kaldır' : 'Şablon Şirket Olarak İşaretle'}
        </button>
      </div>
    </div>
  )
}

interface PlanInfo { code: string; name: string; description: string; modules: string[] }
interface ScreenInfo { key: string; module: string; label: string; enabled: boolean }
interface ChangeLogEntry { kind: string; target: string; oldValue: string | null; newValue: string | null; changedBy: string; changedAt: string }
const KIND_LABEL: Record<string, string> = { PLAN: 'Paket', MODULE: 'Modül', SCREEN: 'Ekran' }

/** Paket + modül + ekran istisnası: şirketin hangi modül ve ekranlara erişebileceği. */
function ModulesTab({ companyId, currentPlan, notify }: { companyId: number; currentPlan: string | null; notify: Notify }) {
  const base = `/api/platform/companies/${companyId}`
  const [modules, setModules] = useState<Record<string, boolean> | null>(null)
  const [plans, setPlans] = useState<PlanInfo[]>([])
  const [plan, setPlan] = useState(currentPlan ?? '')
  const [screens, setScreens] = useState<ScreenInfo[]>([])
  const [log, setLog] = useState<ChangeLogEntry[]>([])

  const load = useCallback(() => {
    apiClient.get<Record<string, boolean>>(`${base}/modules`).then((r) => setModules(r.data))
    apiClient.get<ScreenInfo[]>(`${base}/screens`).then((r) => setScreens(r.data))
    apiClient.get<ChangeLogEntry[]>(`${base}/entitlement-log`).then((r) => setLog(r.data))
  }, [base])
  useEffect(() => {
    load()
    apiClient.get<PlanInfo[]>('/api/platform/plans').then((r) => setPlans(r.data))
  }, [load])

  const run = async (fn: () => Promise<unknown>, ok: string) => {
    try {
      await fn()
      notify({ type: 'success', title: 'Kaydedildi', message: ok })
      load()
    } catch (e) {
      notify({ type: 'error', title: 'Kaydedilemedi', message: errMsg(e, 'Hata') })
    }
  }

  /** Modül kapatma veri kaybı/erişim riski taşıyorsa backend 400 döner; kullanıcı onaylarsa force=true ile tekrar denenir. */
  const runWithDataGuard = async (fn: (force: boolean) => Promise<unknown>, ok: string) => {
    try {
      await fn(false)
      notify({ type: 'success', title: 'Kaydedildi', message: ok })
      load()
    } catch (e) {
      const message = errMsg(e, '')
      if (message.includes('kayıtlı verisi var')) {
        if (await confirmDialog(`${message}\n\nYine de devam etmek istiyor musunuz?`)) {
          await run(() => fn(true), ok)
        }
        return
      }
      notify({ type: 'error', title: 'Kaydedilemedi', message: message || 'Hata' })
    }
  }

  if (!modules) return <p style={{ color: 'var(--color-text-muted)' }}>Yükleniyor…</p>
  const byModule = screens.reduce<Record<string, ScreenInfo[]>>((acc, sc) => ((acc[sc.module] ??= []).push(sc), acc), {})
  const selectedPlan = plans.find((p) => p.code === plan)

  return (
    <div style={{ display: 'grid', gap: 'var(--space-3)' }}>
      <div className="card">
        <h3 style={{ marginTop: 0 }}>Paket</h3>
        <p className="form-hint">Paket modül kümesini belirler. Uygulandığında paketteki modüller açılır, diğerleri kapanır; ekran istisnaları korunur.</p>
        <div style={{ display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
          <select value={plan} onChange={(e) => setPlan(e.target.value)} aria-label="Paket">
            <option value="">Paket seçin…</option>
            {plans.map((p) => <option key={p.code} value={p.code}>{p.name}</option>)}
          </select>
          <button
            type="button"
            className="btn btn-primary"
            disabled={!plan}
            onClick={() => runWithDataGuard((force) => apiClient.put(`${base}/plan`, { planCode: plan, force }), 'Paket uygulandı.')}
          >
            Paketi Uygula
          </button>
        </div>
        {selectedPlan && <p className="form-hint">{selectedPlan.description}</p>}
      </div>

      <div className="card" style={{ maxWidth: 520 }}>
        <h3 style={{ marginTop: 0 }}>Modüller</h3>
        <p className="form-hint">Kapalı modül şirketin menüsünden kaldırılır ve API erişimi reddedilir. Sistem ve kullanıcı yönetimi hiçbir zaman kapatılamaz. Zaten veri girilmiş bir modülü kapatmadan önce onay istenir.</p>
        {Object.entries(modules).map(([k, enabled]) => (
          <label key={k} className="field-checkbox">
            <input type="checkbox" checked={enabled} onChange={(e) => setModules({ ...modules, [k]: e.target.checked })} />
            {MODULE_LABEL[k] ?? k}
          </label>
        ))}
        <div className="card-actions">
          <button
            type="button"
            className="btn btn-primary"
            onClick={() => runWithDataGuard((force) => apiClient.put(`${base}/modules?force=${force}`, modules), 'Modül paketi güncellendi.')}
          >
            Kaydet
          </button>
        </div>
      </div>

      <div className="card">
        <h3 style={{ marginTop: 0 }}>Ekran İstisnaları</h3>
        <p className="form-hint">Açık bir modül içinde bu şirkete kapatılacak ekranlar. İşaretsiz ekran menüden kalkar ve API erişimi reddedilir.</p>
        {Object.entries(byModule).map(([mod, list]) => (
          <details key={mod} style={{ marginBottom: 6 }}>
            <summary>{MODULE_LABEL[mod] ?? mod} <span className="form-hint">({list.filter((x) => !x.enabled).length} kapalı)</span></summary>
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(260px, 1fr))', gap: 4, padding: '0.5rem 0' }}>
              {list.map((sc) => (
                <label key={sc.key} className="field-checkbox">
                  <input type="checkbox" checked={sc.enabled} onChange={(e) => setScreens(screens.map((x) => (x.key === sc.key ? { ...x, enabled: e.target.checked } : x)))} />
                  {sc.label}
                </label>
              ))}
            </div>
          </details>
        ))}
        <div className="card-actions">
          <button type="button" className="btn btn-primary" onClick={() => run(() => apiClient.put(`${base}/screens`, Object.fromEntries(screens.map((x) => [x.key, x.enabled]))), 'Ekran erişimi güncellendi.')}>Kaydet</button>
        </div>
      </div>

      <div className="card">
        <h3 style={{ marginTop: 0 }}>Değişiklik Geçmişi</h3>
        {log.length === 0 ? <p className="form-hint">Henüz değişiklik yok.</p> : (
          <table className="items-table">
            <thead><tr><th>Tarih</th><th>Kim</th><th>Tür</th><th>Hedef</th><th>Önce</th><th>Sonra</th></tr></thead>
            <tbody>
              {log.map((l, i) => (
                <tr key={i}>
                  <td>{fmt(l.changedAt)}</td><td>{l.changedBy}</td><td>{KIND_LABEL[l.kind] ?? l.kind}</td><td>{l.target}</td><td>{l.oldValue ?? '—'}</td><td>{l.newValue ?? '—'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
    </div>
  )
}

/** Ayrılan müşteri: 1) verisini dışa aktar 2) bekleme süresini başlat 3) kalıcı sil (silme sertifikası üretilir). */
function OffboardTab({ company, notify, onChanged }: { company: CompanyInfo; notify: Notify; onChanged: () => void }) {
  const base = `/api/platform/companies/${company.id}`
  const [reason, setReason] = useState('')
  const [days, setDays] = useState('30')
  const [confirm, setConfirm] = useState('')
  const [purgeReason, setPurgeReason] = useState('')
  const closed = company.status === 'CLOSED'

  const run = async (fn: () => Promise<unknown>, ok: string) => {
    try {
      await fn()
      notify({ type: 'success', title: 'Tamamlandı', message: ok })
      onChanged()
    } catch (e) {
      notify({ type: 'error', title: 'İşlem başarısız', message: errMsg(e, 'Hata') })
    }
  }

  return (
    <div style={{ display: 'grid', gap: 'var(--space-3)', maxWidth: 720 }}>
      {!closed && (
        <p className="form-hint" style={{ margin: 0 }}>
          Ayrılış süreci yalnızca <strong>Kapalı</strong> şirket için başlatılır. Önce "Durum & Paket" sekmesinden şirketi kapatın.
        </p>
      )}
      <div className="card">
        <h3 style={{ marginTop: 0 }}>1. Veriyi dışa aktar</h3>
        <p className="form-hint">Tüm şirket verisi tablo başına CSV olarak ZIP'lenir. Parola, sır ve token sütunları ile kullanıcı/oturum/entegrasyon tabloları dahil edilmez. İşlem denetim izine yazılır.</p>
        <label>
          Gerekçe (en az 10 karakter)
          <input value={reason} onChange={(e) => setReason(e.target.value)} placeholder="ör. Müşteri sözleşme feshi, veri iadesi (talep no: 1234)" />
        </label>
        <div className="card-actions">
          <button
            type="button"
            className="btn btn-primary"
            disabled={reason.trim().length < 10}
            onClick={() => run(() => downloadFromApi(`${base}/export`, `sirket-${company.id}-export.zip`, { reason: reason.trim() }), 'Dışa aktarma indirildi.')}
          >
            ZIP İndir
          </button>
        </div>
      </div>

      <div className="card">
        <h3 style={{ marginTop: 0 }}>2. Bekleme süresi</h3>
        <p className="form-hint">Silmeden önce müşterinin veriyi teslim alabilmesi için bekleme süresi. Süre dolmadan kalıcı silme yapılamaz.</p>
        <div style={{ display: 'flex', gap: 8, alignItems: 'end' }}>
          <label>
            Bekleme (gün)
            <input type="number" min={0} max={365} value={days} onChange={(e) => setDays(e.target.value)} style={{ width: 100 }} />
          </label>
          <button type="button" className="btn btn-secondary" disabled={!closed} onClick={() => run(() => apiClient.post(`${base}/offboarding`, { retentionDays: Number(days) }), 'Ayrılış süreci başlatıldı.')}>Süreci Başlat</button>
        </div>
      </div>

      <div className="card">
        <h3 style={{ marginTop: 0 }}>3. Kalıcı sil</h3>
        <p className="form-hint" style={{ color: 'var(--color-danger)' }}>Geri alınamaz. Şirketin tüm verisi silinir; yalnızca içeriksiz bir silme sertifikası kalır. Koşullar: kapalı, dışa aktarılmış, bekleme süresi dolmuş.</p>
        <label>
          Onay için şirket unvanını yazın: <strong>{company.name}</strong>
          <input value={confirm} onChange={(e) => setConfirm(e.target.value)} />
        </label>
        <label>
          Gerekçe (en az 10 karakter)
          <input value={purgeReason} onChange={(e) => setPurgeReason(e.target.value)} />
        </label>
        <div className="card-actions">
          <button
            type="button"
            className="btn btn-danger"
            disabled={!closed || confirm !== company.name || purgeReason.trim().length < 10}
            onClick={() => run(async () => {
              await apiClient.post(`${base}/purge`, { confirmName: confirm, reason: purgeReason.trim() })
              window.location.assign('/platform/audit')
            }, 'Şirket silindi. Sertifika Denetim sayfasında.')}
          >
            Şirketi Kalıcı Sil
          </button>
        </div>
      </div>
    </div>
  )
}

interface HealthResponse {
  health: { score: number; band: string; factors: { name: string; weight: number; score: number; detail: string }[] }
  billing: { status: string; changedAt: string | null; graceEndsAt: string | null; allowedNext: string[] }
  segment: string
}
interface NoteRow { id: number; note: string; createdAt: string }
const BILLING_LABEL: Record<string, string> = { ACTIVE: 'Aktif', PAST_DUE: 'Ödeme gecikmiş', GRACE: 'Ek süre', PAUSED: 'Askıda', CANCELLED: 'İptal' }
const BAND_CLASS: Record<string, string> = { 'SAĞLIKLI': 'status-badge-green', 'RİSKLİ': 'status-badge-amber', 'KRİTİK': 'status-badge-red' }

/** Şirket sağlığı (kural tabanlı skor), abonelik durumu, segment ve destek notları. */
function HealthTab({ companyId, notify, onChanged }: { companyId: number; notify: Notify; onChanged: () => void }) {
  const base = `/api/platform/companies/${companyId}`
  const [data, setData] = useState<HealthResponse | null>(null)
  const [notes, setNotes] = useState<NoteRow[]>([])
  const [target, setTarget] = useState('')
  const [graceDays, setGraceDays] = useState('14')
  const [segment, setSegment] = useState('')
  const [note, setNote] = useState('')

  const load = useCallback(() => {
    apiClient.get<HealthResponse>(`${base}/health`).then((r) => { setData(r.data); setSegment(r.data.segment) })
    apiClient.get<NoteRow[]>(`${base}/notes`).then((r) => setNotes(r.data))
  }, [base])
  useEffect(load, [load])

  const run = async (fn: () => Promise<unknown>, ok: string) => {
    try {
      await fn()
      notify({ type: 'success', title: 'Kaydedildi', message: ok })
      load()
      onChanged()
    } catch (e) {
      notify({ type: 'error', title: 'Kaydedilemedi', message: errMsg(e, 'Hata') })
    }
  }

  if (!data) return <p style={{ color: 'var(--color-text-muted)' }}>Yükleniyor…</p>
  const { health, billing } = data
  return (
    <div style={{ display: 'grid', gap: 'var(--space-3)' }}>
      <div className="kpi-grid">
        <div className="kpi-card"><div className="kpi-card-label">Sağlık skoru</div><div className="kpi-card-value">{health.score}</div></div>
        <div className="kpi-card"><div className="kpi-card-label">Durum</div><div className="kpi-card-value" style={{ fontSize: '1rem' }}><span className={`status-badge ${BAND_CLASS[health.band] ?? ''}`}>{health.band}</span></div></div>
        <div className="kpi-card"><div className="kpi-card-label">Abonelik</div><div className="kpi-card-value" style={{ fontSize: '1rem' }}>{BILLING_LABEL[billing.status] ?? billing.status}</div></div>
      </div>

      <div className="card">
        <h3 style={{ marginTop: 0 }}>Skor Bileşenleri (son 30 gün)</h3>
        <table className="items-table">
          <thead><tr><th>Bileşen</th><th>Ağırlık</th><th>Puan</th><th>Ayrıntı</th></tr></thead>
          <tbody>{health.factors.map((f) => <tr key={f.name}><td>{f.name}</td><td>%{f.weight}</td><td><strong>{f.score}</strong></td><td>{f.detail}</td></tr>)}</tbody>
        </table>
      </div>

      <div className="card" style={{ maxWidth: 640 }}>
        <h3 style={{ marginTop: 0 }}>Abonelik Durumu</h3>
        <p className="form-hint">Askıya alma şirketi askıya, iptal kapatmaya çevirir; Aktif'e dönüş şirketi yeniden açar. Ek süre bitince şirket otomatik askıya alınır.{billing.graceEndsAt ? ` Ek süre bitişi: ${billing.graceEndsAt}.` : ''}</p>
        <div style={{ display: 'flex', gap: 8, alignItems: 'end', flexWrap: 'wrap' }}>
          <label>
            Yeni durum
            <select value={target} onChange={(e) => setTarget(e.target.value)}>
              <option value="">Seçin…</option>
              {billing.allowedNext.map((s) => <option key={s} value={s}>{BILLING_LABEL[s] ?? s}</option>)}
            </select>
          </label>
          {target === 'GRACE' && (
            <label>
              Ek süre (gün)
              <input type="number" min={1} value={graceDays} onChange={(e) => setGraceDays(e.target.value)} style={{ width: 90 }} />
            </label>
          )}
          <button type="button" className="btn btn-primary" disabled={!target} onClick={() => run(() => apiClient.put(`${base}/billing`, { status: target, graceDays: Number(graceDays) || undefined }), 'Abonelik durumu güncellendi.').then(() => setTarget(''))}>Uygula</button>
        </div>
      </div>

      <div className="card" style={{ maxWidth: 640 }}>
        <h3 style={{ marginTop: 0 }}>Segment ve Notlar</h3>
        <div style={{ display: 'flex', gap: 8, alignItems: 'end', marginBottom: 12 }}>
          <label>
            Segment
            <input value={segment} maxLength={30} onChange={(e) => setSegment(e.target.value)} placeholder="ör. Stratejik, KOBİ" />
          </label>
          <button type="button" className="btn btn-secondary" onClick={() => run(() => apiClient.put(`${base}/segment`, { segment }), 'Segment güncellendi.')}>Kaydet</button>
        </div>
        <label>
          Yeni not
          <textarea rows={2} maxLength={1000} value={note} onChange={(e) => setNote(e.target.value)} />
        </label>
        <div className="card-actions">
          <button type="button" className="btn btn-primary" disabled={!note.trim()} onClick={() => run(() => apiClient.post(`${base}/notes`, { note }), 'Not eklendi.').then(() => setNote(''))}>Not Ekle</button>
        </div>
        {notes.map((n) => (
          <div key={n.id} style={{ borderTop: '1px solid var(--color-border)', padding: '0.5rem 0', fontSize: '0.875rem' }}>
            <div className="form-hint">{fmt(n.createdAt)}</div>
            {n.note}
          </div>
        ))}
      </div>
    </div>
  )
}

interface ActivitySummary {
  days: number
  revealed: boolean
  users: { label: string; lastLoginAt: string | null; sessions: number; screenSeconds: number; changes: number }[]
  screens: { route: string; visits: number; totalSeconds: number; users: number }[]
  changes: { at: string; user: string; actionType: string; module: string | null; page: string | null; message: string | null }[]
}
const fmtDuration = (sec: number) => (sec >= 3600 ? `${Math.floor(sec / 3600)} sa ${Math.round((sec % 3600) / 60)} dk` : sec >= 60 ? `${Math.round(sec / 60)} dk` : `${sec} sn`)

/** Şirket faaliyeti: kim girdi, ne değiştirdi, hangi ekranda ne kadar kaldı. Kişi adları varsayılan maskeli. */
function ActivityTab({ companyId, notify }: { companyId: number; notify: Notify }) {
  const [days, setDays] = useState(30)
  const [reason, setReason] = useState('')
  const [revealOpen, setRevealOpen] = useState(false)
  const [revealReason, setRevealReason] = useState('')
  const [data, setData] = useState<ActivitySummary | null>(null)

  const load = useCallback(() => {
    apiClient
      .get<ActivitySummary>(`/api/platform/companies/${companyId}/activity`, { params: { days, revealReason: reason || undefined } })
      .then((r) => setData(r.data))
      .catch((e) => notify({ type: 'error', title: 'Yüklenemedi', message: errMsg(e, 'Faaliyet yüklenemedi.') }))
  }, [companyId, days, reason]) // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(load, [load])

  if (!data) return <p style={{ color: 'var(--color-text-muted)' }}>Yükleniyor…</p>
  return (
    <div style={{ display: 'grid', gap: 'var(--space-3)' }}>
      <div className="report-toolbar">
        <label>
          Dönem
          <select value={days} onChange={(e) => setDays(Number(e.target.value))}>
            <option value={7}>Son 7 gün</option>
            <option value={30}>Son 30 gün</option>
            <option value={90}>Son 90 gün</option>
          </select>
        </label>
        {data.revealed ? (
          <button type="button" className="btn btn-secondary" onClick={() => setReason('')}>Adları Yeniden Gizle</button>
        ) : (
          <button type="button" className="btn btn-secondary" onClick={() => setRevealOpen(true)}>Kişi Adlarını Göster</button>
        )}
      </div>
      <p className="form-hint" style={{ margin: 0 }}>
        Kişi adları varsayılan olarak gizlidir; açmak gerekçe ister ve şirketin denetim izine yazılır. Ekran süreleri yalnızca sekme öndeyken ve kullanıcı etkileşimdeyken sayılır; kayıtlar 365 gün saklanır.
      </p>

      <div className="card">
        <h3 style={{ marginTop: 0 }}>Kullanıcılar</h3>
        <table className="items-table">
          <thead><tr><th>Kullanıcı</th><th>Son giriş</th><th>Oturum</th><th>Ekranda kalma</th><th>Değişiklik</th></tr></thead>
          <tbody>
            {data.users.length === 0 && <tr><td colSpan={5} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Kullanıcı yok.</td></tr>}
            {data.users.map((u) => (
              <tr key={u.label}><td>{u.label}</td><td>{fmt(u.lastLoginAt)}</td><td>{u.sessions}</td><td>{fmtDuration(u.screenSeconds)}</td><td>{u.changes}</td></tr>
            ))}
          </tbody>
        </table>
      </div>

      <div className="card">
        <h3 style={{ marginTop: 0 }}>En Çok Kullanılan Ekranlar</h3>
        <table className="items-table">
          <thead><tr><th>Ekran</th><th>Ziyaret</th><th>Toplam süre</th><th>Kullanıcı</th></tr></thead>
          <tbody>
            {data.screens.length === 0 && <tr><td colSpan={4} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Bu dönemde ekran ziyareti yok.</td></tr>}
            {data.screens.map((sc) => (
              <tr key={sc.route}><td><code>{sc.route}</code></td><td>{sc.visits}</td><td>{fmtDuration(sc.totalSeconds)}</td><td>{sc.users}</td></tr>
            ))}
          </tbody>
        </table>
      </div>

      <div className="card">
        <h3 style={{ marginTop: 0 }}>Son Değişiklikler</h3>
        <table className="items-table">
          <thead><tr><th>Zaman</th><th>Kullanıcı</th><th>İşlem</th><th>Ekran</th><th>Açıklama</th></tr></thead>
          <tbody>
            {data.changes.length === 0 && <tr><td colSpan={5} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Bu dönemde değişiklik yok.</td></tr>}
            {data.changes.map((c, i) => (
              <tr key={i}><td>{fmt(c.at)}</td><td>{c.user}</td><td>{c.actionType}</td><td>{c.page ?? c.module ?? '—'}</td><td>{c.message}</td></tr>
            ))}
          </tbody>
        </table>
      </div>

      {revealOpen && (
        <Modal title="Kişi adlarını göster" onClose={() => setRevealOpen(false)}>
          <p className="form-hint">Bu işlem şirketin denetim izine kaydedilir. Gerekçe en az 10 karakter olmalıdır.</p>
          <label>
            Gerekçe
            <textarea rows={3} value={revealReason} onChange={(e) => setRevealReason(e.target.value)} placeholder="ör. Müşteri talebi: fatura silme olayının kim tarafından yapıldığı (talep no: 1234)" />
          </label>
          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={() => setRevealOpen(false)}>Vazgeç</button>
            <button
              type="button"
              className="btn btn-primary"
              disabled={revealReason.trim().length < 10}
              onClick={() => {
                setReason(revealReason.trim())
                setRevealOpen(false)
                setRevealReason('')
              }}
            >
              Göster
            </button>
          </div>
        </Modal>
      )}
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
  const [drift, setDrift] = useState<{ key: string; templateValue: string; currentValue: string | null }[]>([])
  useEffect(() => {
    apiClient.get<ConfigDiff>(`/api/platform/companies/${companyId}/config-diff`).then((r) => setData(r.data))
    apiClient.get(`/api/platform/companies/${companyId}/template-drift`).then((r) => setDrift(r.data)).catch(() => {})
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
      <div className="card" style={{ marginTop: 'var(--space-3)' }}>
        <h3 style={{ marginTop: 0 }}>Şablondan Sapma</h3>
        {drift.length === 0 ? (
          <p className="form-hint">Uygulanan şablondan sapan parametre yok (veya şirkete şablon uygulanmamış).</p>
        ) : (
          <table className="items-table">
            <thead><tr><th>Parametre</th><th>Şablon</th><th>Şu an</th></tr></thead>
            <tbody>
              {drift.map((d) => (
                <tr key={d.key}><td><code>{d.key}</code></td><td>{d.templateValue}</td><td><strong>{d.currentValue ?? '(yok)'}</strong></td></tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
    </div>
  )
}
