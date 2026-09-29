import { Building2, Copy, Eye, LogIn, Mail, Plus, Settings2 } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { CompanyProfile } from '../../api/types'
import { useAuth } from '../../auth/AuthContext'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'

const errMsg = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback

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
  const { startSupport } = useAuth()
  const [companies, setCompanies] = useState<CompanyProfile[]>([])
  const [loading, setLoading] = useState(true)
  const [inviteCard, setInviteCard] = useState<InviteCard | null>(null)
  const [reinvitingId, setReinvitingId] = useState<number | null>(null)
  // bkz. ISLETME_KURULUM_BULGULARI.md - destek oturumu önceden yalnızca "Yönet" ekranından
  // açılabiliyordu (liste → Yönet → buton, 2 tıklama); günlük iş akışında en sık kullanılan
  // eylem olduğu için doğrudan bu listeden (satır eylemi) açılabilir hale getirildi.
  const [supportTarget, setSupportTarget] = useState<CompanyProfile | null>(null)
  const [supportReason, setSupportReason] = useState('')
  const [supportBusy, setSupportBusy] = useState(false)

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
          <button type="button" className="btn btn-primary" onClick={() => navigate('/platform/companies/new')}>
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
                title="Şirket adına gir (destek)"
                onClick={() => { setSupportTarget(r); setSupportReason('') }}
              >
                <LogIn size={15} />
              </button>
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
          actionsWidth="200px"
        />
      )}

      {supportTarget && (
        <Modal title={`Destek oturumu — ${supportTarget.name}`} onClose={() => setSupportTarget(null)}>
          <p className="form-hint">
            Şirket adına en fazla 60 dakikalığına, yönetici yetkisiyle çalışırsınız. Gerekçe ve yaptığınız her değişiklik şirketin
            denetim izine kaydedilir; şirket destek erişimini kapatmışsa giriş reddedilir.
          </p>
          <label>
            Gerekçe
            <input value={supportReason} onChange={(e) => setSupportReason(e.target.value)} placeholder="ör. Müşteri talebi: fatura onay hatası inceleniyor" />
          </label>
          <div className="card-actions" style={{ marginTop: '0.75rem' }}>
            <button type="button" className="btn btn-secondary" onClick={() => setSupportTarget(null)}>Vazgeç</button>
            <button
              type="button"
              className="btn btn-primary"
              disabled={!supportReason.trim() || supportBusy}
              onClick={async () => {
                setSupportBusy(true)
                try {
                  await startSupport(supportTarget.id, supportReason.trim())
                  window.location.assign('/')
                } catch (e) {
                  showNotification({ type: 'error', title: 'Destek oturumu açılamadı', message: errMsg(e, 'Hata') })
                  setSupportBusy(false)
                }
              }}
            >
              {supportBusy ? 'Açılıyor…' : 'Destek Olarak Gir'}
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}
