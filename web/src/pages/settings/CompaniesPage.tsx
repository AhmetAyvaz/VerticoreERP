import { Building2, Copy, Eye, Mail, Plus, Settings2 } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { CompanyProfile } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'

interface ProvisionResult {
  company: CompanyProfile
  adminUser: { id: number; username: string; fullName?: string }
  inviteToken?: string | null
  inviteTokenExpiresAt?: string | null
}

interface InviteLinkResponse {
  userId: number
  username: string
  fullName?: string
  inviteToken: string
  inviteTokenExpiresAt: string
}

/** Ekranda gösterilen davet kartının verisi - yeni şirket oluşturma ya da "Daveti Yenile" sonrası. */
interface InviteCard {
  title: string
  username: string
  link: string
  expiresAt?: string | null
}

const inviteLinkOf = (token: string) => `${window.location.origin}/accept-invite?token=${encodeURIComponent(token)}`

const formatDateTime = (iso?: string | null) => (iso ? iso.slice(0, 16).replace('T', ' ') : '-')

const HEALTH_LABEL: Record<string, string> = {
  HEALTHY: '🟢 Sağlıklı',
  UNREACHABLE: '🔴 Erişilemiyor',
  AUTH_ERROR: '🔴 Kimlik Hatası',
  NOT_CONFIGURED: '⚪ Yapılandırılmadı',
  UNKNOWN: '🟡 Bilinmiyor',
  YAPILANDIRILDI: '🟡 Yapılandırıldı (henüz test edilmedi)',
}

/**
 * bkz. madde 160 devam (kullanıcı direktifi) — Çoklu Şirket FAZ 2: "Şirketler" (platform-geneli),
 * TABLO şeklinde, şirket hakkında anlık görülmesi gereken tüm bilgiler kolonlarda. Kasıtlı olarak
 * sidebar menüsünde/MenuService.java'da DEĞİL (normal company_id bazlı RBAC'ın tamamen dışında)
 * - yalnızca `users.is_platform_admin=true` işaretli kullanıcılar bu sayfaya Şirket Profili
 * ekranındaki koşullu bağlantıdan ulaşır. Backend zaten bağımsız olarak
 * PermissionService#requirePlatformAdmin ile korunuyor - bu sayfa yalnızca UI erişimidir.
 */
export function CompaniesPage() {
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const [companies, setCompanies] = useState<CompanyProfile[]>([])
  const [loading, setLoading] = useState(true)
  const [modalOpen, setModalOpen] = useState(false)
  const [saving, setSaving] = useState(false)
  const [inviteCard, setInviteCard] = useState<InviteCard | null>(null)
  const [reinvitingId, setReinvitingId] = useState<number | null>(null)
  const [form, setForm] = useState({ name: '', taxNumber: '', taxOffice: '', city: '', adminFullName: '', adminUsername: '' })
  const [step, setStep] = useState(0)
  const [templates, setTemplates] = useState<{ code: string; name: string; description: string; planCode: string | null }[]>([])
  const [plans, setPlans] = useState<{ code: string; name: string; description: string; modules: string[] }[]>([])
  const [templateCode, setTemplateCode] = useState('')
  const [planCode, setPlanCode] = useState('')

  const load = () => {
    setLoading(true)
    apiClient
      .get<CompanyProfile[]>('/api/platform/companies')
      .then((res) => setCompanies(res.data))
      .catch((err) =>
        showNotification({ type: 'error', title: 'Yüklenemedi', message: err.response?.data?.message ?? 'Şirketler yüklenemedi.' }),
      )
      .finally(() => setLoading(false))
  }
  useEffect(load, []) // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => {
    if (!modalOpen) return
    setStep(0)
    apiClient.get('/api/platform/templates').then((r) => setTemplates(r.data)).catch(() => {})
    apiClient.get('/api/platform/plans').then((r) => setPlans(r.data)).catch(() => {})
  }, [modalOpen])

  const onCreate = async () => {
    if (!form.name.trim() || !form.adminUsername.trim()) {
      showNotification({ type: 'error', title: 'Eksik Bilgi', message: 'Şirket unvanı ve ilk yönetici kullanıcı adı zorunludur.' })
      return
    }
    setSaving(true)
    try {
      const res = await apiClient.post<ProvisionResult>('/api/platform/companies', {
        company: { name: form.name, taxNumber: form.taxNumber || undefined, taxOffice: form.taxOffice || undefined, city: form.city || undefined },
        adminFullName: form.adminFullName || undefined,
        adminUsername: form.adminUsername,
        templateCode: templateCode || undefined,
        planCode: planCode || undefined,
      })
      setInviteCard(
        res.data.inviteToken
          ? {
              title: `${res.data.company.name} oluşturuldu — ilk yönetici davet edildi`,
              username: res.data.adminUser.username,
              link: inviteLinkOf(res.data.inviteToken),
              expiresAt: res.data.inviteTokenExpiresAt,
            }
          : null,
      )
      setModalOpen(false)
      setForm({ name: '', taxNumber: '', taxOffice: '', city: '', adminFullName: '', adminUsername: '' })
      setTemplateCode('')
      setPlanCode('')
      load()
      showNotification({ type: 'success', title: 'Şirket Oluşturuldu', message: `${res.data.company.name} oluşturuldu.` })
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Oluşturulamadı', message: err.response?.data?.message ?? 'Şirket oluşturulamadı.' })
    } finally {
      setSaving(false)
    }
  }

  const reinvite = async (c: CompanyProfile) => {
    setReinvitingId(c.id!)
    try {
      const res = await apiClient.post<InviteLinkResponse>(`/api/platform/companies/${c.id}/reinvite-admin`)
      setInviteCard({
        title: `${c.name} — yeni davet bağlantısı üretildi (eski bağlantı artık geçersiz)`,
        username: res.data.username,
        link: inviteLinkOf(res.data.inviteToken),
        expiresAt: res.data.inviteTokenExpiresAt,
      })
      load()
      showNotification({ type: 'success', title: 'Davet Yenilendi', message: `${res.data.username} için yeni davet bağlantısı üretildi.` })
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Yenilenemedi', message: e.response?.data?.message ?? 'Davet yenilenemedi.' })
    } finally {
      setReinvitingId(null)
    }
  }

  const copyInviteLink = () => {
    if (!inviteCard) return
    navigator.clipboard?.writeText(inviteCard.link)
    showNotification({ type: 'info', title: 'Kopyalandı', message: 'Davet bağlantısı panoya kopyalandı.' })
  }

  const columns: ColumnDef<CompanyProfile>[] = [
    {
      key: 'name',
      header: 'Unvan',
      accessor: (r) => r.name,
      searchable: true,
      width: '260px',
      render: (r) => (
        <span style={{ display: 'flex', alignItems: 'center', gap: '0.4rem' }}>
          {r.logoDataUri ? (
            <img src={r.logoDataUri} alt="" style={{ height: 20, width: 20, objectFit: 'contain', borderRadius: 4 }} />
          ) : (
            <Building2 size={16} style={{ color: 'var(--color-text-muted)' }} />
          )}
          <strong>{r.name}</strong>
        </span>
      ),
    },
    { key: 'taxNumber', header: 'VKN', accessor: (r) => r.taxNumber ?? '-', searchable: true, width: '120px' },
    { key: 'taxOffice', header: 'Vergi Dairesi', accessor: (r) => r.taxOffice ?? '-', width: '160px' },
    { key: 'city', header: 'İl', accessor: (r) => r.city ?? '-', width: '110px' },
    { key: 'country', header: 'Ülke', accessor: (r) => r.country ?? 'Türkiye', width: '100px' },
    { key: 'defaultCurrency', header: 'Para Birimi', accessor: (r) => r.defaultCurrency ?? 'TRY', width: '100px' },
    { key: 'userCount', header: 'Kullanıcı', accessor: (r) => r.userCount ?? 0, width: '90px' },
    {
      key: 'eDonusumStatus',
      header: 'e-Dönüşüm',
      accessor: (r) => r.eDonusumStatus ?? 'NOT_CONFIGURED',
      filterType: 'enum',
      enumOptions: Object.keys(HEALTH_LABEL),
      width: '220px',
      render: (r) => (
        <span className="status-badge status-badge-gray">{HEALTH_LABEL[r.eDonusumStatus ?? 'NOT_CONFIGURED'] ?? r.eDonusumStatus}</span>
      ),
    },
    {
      key: 'pendingInvite',
      header: 'Davet',
      accessor: (r) => (r.pendingInviteUsername ? (r.pendingInviteExpired ? 'Süresi Doldu' : 'Bekliyor') : 'Kabul Edildi'),
      filterType: 'enum',
      enumOptions: ['Bekliyor', 'Süresi Doldu', 'Kabul Edildi'],
      width: '150px',
      render: (r) =>
        r.pendingInviteUsername ? (
          <span
            className={`status-badge ${r.pendingInviteExpired ? 'status-cancelled' : 'status-badge-gray'}`}
            title={`${r.pendingInviteUsername} henüz şifresini belirlemedi`}
          >
            {r.pendingInviteExpired ? 'Süresi Doldu' : 'Bekliyor'}
          </span>
        ) : (
          <span className="status-badge status-approved">Kabul Edildi</span>
        ),
    },
    {
      key: 'createdAt',
      header: 'Oluşturulma',
      accessor: (r) => r.createdAt ?? '',
      width: '120px',
      render: (r) => (r.createdAt ? r.createdAt.slice(0, 10) : '-'),
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Sistem', 'Şirketler']}
        title="Şirketler"
        actions={
          <button type="button" className="btn btn-primary" onClick={() => setModalOpen(true)}>
            <Plus size={14} /> Yeni Şirket
          </button>
        }
      />

      {inviteCard && (
        <div className="card" style={{ marginBottom: '1rem', display: 'flex', flexDirection: 'column', gap: '0.5rem' }}>
          <strong>✅ {inviteCard.title}</strong>
          <p className="form-hint" style={{ margin: 0 }}>
            <Mail size={14} /> Kullanıcı adı: <strong>{inviteCard.username}</strong>. Şifre belirleme bağlantısını kopyalayıp
            yöneticiye iletin (e-posta yalnızca SMTP yapılandırılmışsa gönderilir). Bağlantı{' '}
            <strong>{formatDateTime(inviteCard.expiresAt)}</strong> tarihine kadar geçerlidir; kaybolursa ya da süresi dolarsa
            tablodaki <strong>Daveti Yenile</strong> ile yenisini üretebilirsiniz.
          </p>
          <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <input value={inviteCard.link} readOnly style={{ flex: 1 }} aria-label="Davet bağlantısı" />
            <button type="button" className="btn btn-secondary" onClick={copyInviteLink}>
              <Copy size={14} /> Kopyala
            </button>
            <button type="button" className="btn btn-secondary" onClick={() => setInviteCard(null)}>
              Kapat
            </button>
          </div>
        </div>
      )}

      {loading ? (
        <div>Yükleniyor...</div>
      ) : (
        <DataTable
          rows={companies}
          columns={columns}
          getRowId={(r) => r.id!}
          searchPlaceholder="Şirket ara..."
          storageKey="table_platform_companies_v1"
          renderRowActions={(r) => (
            <>
              {r.pendingInviteUsername && (
                <button
                  type="button"
                  className="icon-btn"
                  onClick={() => reinvite(r)}
                  disabled={reinvitingId === r.id}
                  title={reinvitingId === r.id ? 'Yenileniyor…' : `Daveti Yenile (${r.pendingInviteUsername})`}
                >
                  <Mail size={15} />
                </button>
              )}
              <button
                type="button"
                className="icon-btn"
                title="Yönet (durum, paket, modüller, kullanıcılar, kontör)"
                onClick={() => navigate(`/platform/companies/${r.id}/manage`)}
              >
                <Settings2 size={15} />
              </button>
              <button
                type="button"
                className="icon-btn icon-btn-edit"
                title="Profili Ziyaret Et"
                onClick={() => navigate(`/platform/companies/${r.id}`)}
              >
                <Eye size={15} />
              </button>
            </>
          )}
          actionsWidth="160px"
        />
      )}

      {modalOpen && (
        <Modal title="Yeni Şirket Kurulumu" onClose={() => setModalOpen(false)}>
          <p className="form-hint" style={{ marginTop: 0 }}>
            Adım {step + 1} / 4 — {['Firma bilgileri', 'Sektör şablonu ve paket', 'İlk yönetici', 'Özet'][step]}
          </p>
          {step === 0 && (
            <div className="form-grid-2">
              <label className="form-col-span-2">
                Unvan <span style={{ color: 'var(--color-danger)' }}>*</span>
                <input value={form.name} onChange={(e) => setForm((f) => ({ ...f, name: e.target.value }))} />
              </label>
              <label>
                VKN
                <input value={form.taxNumber} onChange={(e) => setForm((f) => ({ ...f, taxNumber: e.target.value }))} maxLength={10} />
              </label>
              <label>
                Vergi Dairesi
                <input value={form.taxOffice} onChange={(e) => setForm((f) => ({ ...f, taxOffice: e.target.value }))} />
              </label>
              <label className="form-col-span-2">
                İl
                <input value={form.city} onChange={(e) => setForm((f) => ({ ...f, city: e.target.value }))} />
              </label>
            </div>
          )}
          {step === 1 && (
            <div className="form-grid-2">
              <label className="form-col-span-2">
                Sektör şablonu
                <select
                  value={templateCode}
                  onChange={(e) => {
                    setTemplateCode(e.target.value)
                    setPlanCode(templates.find((t) => t.code === e.target.value)?.planCode ?? planCode)
                  }}
                >
                  <option value="">Şablon yok (standart kurulum)</option>
                  {templates.map((t) => <option key={t.code} value={t.code}>{t.name}</option>)}
                </select>
                <span className="form-hint">{templates.find((t) => t.code === templateCode)?.description ?? 'Şablon, paketi ve başlangıç parametrelerini birlikte uygular.'}</span>
              </label>
              <label className="form-col-span-2">
                Paket
                <select value={planCode} onChange={(e) => setPlanCode(e.target.value)}>
                  <option value="">Tüm modüller açık (paket yok)</option>
                  {plans.map((p) => <option key={p.code} value={p.code}>{p.name}</option>)}
                </select>
                <span className="form-hint">{plans.find((p) => p.code === planCode)?.description ?? 'Ekran istisnalarını kurulumdan sonra Şirket Yönetimi > Paket & Erişim bölümünden ayarlayabilirsiniz.'}</span>
              </label>
            </div>
          )}
          {step === 2 && (
            <div className="form-grid-2">
              <label className="form-col-span-2">
                İlk Yönetici — Ad Soyad
                <input value={form.adminFullName} onChange={(e) => setForm((f) => ({ ...f, adminFullName: e.target.value }))} />
              </label>
              <label className="form-col-span-2">
                İlk Yönetici — Kullanıcı Adı <span style={{ color: 'var(--color-danger)' }}>*</span>
                <input value={form.adminUsername} onChange={(e) => setForm((f) => ({ ...f, adminUsername: e.target.value }))} />
                <span className="form-hint">Oluşturulunca şifre belirleme bağlantısı bu ekranda gösterilir - kopyalayıp yöneticiye iletin.</span>
              </label>
            </div>
          )}
          {step === 3 && (
            <dl style={{ margin: 0, display: 'grid', gridTemplateColumns: '150px 1fr', gap: '0.4rem 1rem', fontSize: '0.875rem' }}>
              <dt className="form-hint">Unvan</dt><dd style={{ margin: 0 }}>{form.name}</dd>
              <dt className="form-hint">VKN / Vergi Dairesi</dt><dd style={{ margin: 0 }}>{[form.taxNumber, form.taxOffice].filter(Boolean).join(' / ') || '—'}</dd>
              <dt className="form-hint">Sektör şablonu</dt><dd style={{ margin: 0 }}>{templates.find((t) => t.code === templateCode)?.name ?? 'Yok'}</dd>
              <dt className="form-hint">Paket</dt><dd style={{ margin: 0 }}>{plans.find((p) => p.code === planCode)?.name ?? 'Tüm modüller'}</dd>
              <dt className="form-hint">İlk yönetici</dt><dd style={{ margin: 0 }}>{form.adminUsername}{form.adminFullName ? ` (${form.adminFullName})` : ''}</dd>
            </dl>
          )}
          <div className="card-actions" style={{ marginTop: '0.75rem', justifyContent: 'flex-end' }}>
            <button type="button" className="btn btn-secondary" onClick={() => (step === 0 ? setModalOpen(false) : setStep(step - 1))}>
              {step === 0 ? 'Vazgeç' : 'Geri'}
            </button>
            {step < 3 ? (
              <button
                type="button"
                className="btn btn-primary"
                disabled={(step === 0 && !form.name.trim()) || (step === 2 && !form.adminUsername.trim())}
                onClick={() => setStep(step + 1)}
              >
                İleri
              </button>
            ) : (
              <button type="button" className="btn btn-primary" onClick={onCreate} disabled={saving}>
                {saving ? 'Oluşturuluyor...' : 'Şirketi Oluştur'}
              </button>
            )}
          </div>
        </Modal>
      )}
    </div>
  )
}
