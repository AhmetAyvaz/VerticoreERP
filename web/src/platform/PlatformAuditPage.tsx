import { ScrollText } from 'lucide-react'
import { useEffect, useState } from 'react'
import { apiClient } from '../api/client'
import { DataTable, type ColumnDef } from '../components/DataTable'
import { PageHeader } from '../components/PageHeader'

interface AccessRow { username: string; fullName: string | null; totpEnabled: boolean; lastLoginAt: string | null; supportSessions90d: number }
interface Certificate { id: number; companyId: number; companyName: string; taxNumber: string | null; reason: string; deletedAt: string; totalRows: number; sha256: string }
const fmtDate = (iso: string | null) => (iso ? new Date(iso).toLocaleString('tr-TR', { dateStyle: 'short', timeStyle: 'short' }) : '—')

interface AuditRow {
  id: number
  createdAt: string
  eventType: string
  severity: string
  message: string
  companyId: number | null
  companyName: string | null
  actor: string | null
}

const EVENT_LABEL: Record<string, string> = {
  PLATFORM_LOGIN: 'Platform girişi',
  PLATFORM_COMPANY_LIFECYCLE: 'Şirket durumu/paket',
  PLATFORM_COMPANY_MODULES: 'Modül paketi',
  PLATFORM_COMPANY_SCREENS: 'Ekran erişimi',
  PLATFORM_COMPANY_PLAN: 'Paket uygulandı',
  PLATFORM_COMPANY_BILLING: 'Abonelik durumu',
  PLATFORM_COMPANY_QUOTA: 'İstek kotası',
  PLATFORM_COMPANY_EXPORT: 'Veri dışa aktarma',
  PLATFORM_COMPANY_OFFBOARDING: 'Ayrılış süreci başlatıldı',
  PLATFORM_ACTIVITY_REVEAL: 'Kişi adları açıldı',
  PLATFORM_PLAN_CREATED: 'Paket oluşturuldu',
  PLATFORM_PLAN_UPDATED: 'Paket düzenlendi',
  PLATFORM_PLAN_DELETED: 'Paket silindi',
  PLATFORM_ROLE_TEMPLATE_UPDATED: 'Rol şablonu düzenlendi',
  PLATFORM_MEMBER_ADDED: 'Üye eklendi',
  PLATFORM_MEMBER_REMOVED: 'Üye kaldırıldı',
  PLATFORM_USER_CREATED: 'Platform personeli eklendi',
  PLATFORM_USER_UPDATED: 'Platform personeli güncellendi',
  PLATFORM_USER_PASSWORD_RESET: 'Parola sıfırlandı',
  SUPPORT_SESSION_STARTED: 'Destek oturumu başladı',
  SUPPORT_SESSION_ENDED: 'Destek oturumu bitti',
  SUPPORT_ACTION: 'Destek işlemi',
  CONFIG_ACCESS_STARTED: 'Yapılandırma erişimi başladı',
  CONFIG_ACCESS_ENDED: 'Yapılandırma erişimi bitti',
  CONFIG_ACTION: 'Yapılandırma işlemi',
}

const SEVERITY_LABEL: Record<string, string> = { INFO: 'Bilgi', WARNING: 'Uyarı', CRITICAL: 'Kritik' }
const SEVERITY_CLASS: Record<string, string> = { INFO: 'status-badge-gray', WARNING: 'status-badge-amber', CRITICAL: 'status-badge-red' }

/** Platform işlemlerinin (giriş, durum/paket/modül değişikliği, üye ekleme) şirketler arası denetim izi. */
export function PlatformAuditPage() {
  const [rows, setRows] = useState<AuditRow[]>([])
  const [access, setAccess] = useState<AccessRow[]>([])
  const [certs, setCerts] = useState<Certificate[]>([])
  useEffect(() => {
    apiClient.get<AuditRow[]>('/api/platform/audit').then((r) => setRows(r.data))
    apiClient.get<AccessRow[]>('/api/platform/access-review').then((r) => setAccess(r.data)).catch(() => undefined)
    apiClient.get<Certificate[]>('/api/platform/deletion-certificates').then((r) => setCerts(r.data)).catch(() => undefined)
  }, [])

  const columns: ColumnDef<AuditRow>[] = [
    { key: 'at', header: 'Tarih', accessor: (r) => r.createdAt, filterType: 'text', width: '150px', render: (r) => new Date(r.createdAt).toLocaleString('tr-TR', { dateStyle: 'short', timeStyle: 'medium' }) },
    { key: 'event', header: 'İşlem', accessor: (r) => EVENT_LABEL[r.eventType] ?? r.eventType, filterType: 'text', width: '190px' },
    {
      key: 'severity', header: 'Önem', accessor: (r) => SEVERITY_LABEL[r.severity] ?? r.severity, filterType: 'enum',
      enumOptions: Object.values(SEVERITY_LABEL), width: '90px',
      render: (r) => <span className={`status-badge ${SEVERITY_CLASS[r.severity] ?? ''}`}>{SEVERITY_LABEL[r.severity] ?? r.severity}</span>,
    },
    { key: 'company', header: 'Şirket', accessor: (r) => r.companyName ?? '', filterType: 'text', searchable: true, width: '200px' },
    { key: 'actor', header: 'Yapan', accessor: (r) => r.actor ?? '', filterType: 'text', width: '130px' },
    { key: 'msg', header: 'Açıklama', accessor: (r) => r.message, filterType: 'text', searchable: true },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Platform', 'Denetim']}
        title="Platform Denetim İzi"
        subtitle="Son 300 platform işlemi (giriş, şirket/paket/rol değişiklikleri, destek ve yapılandırma oturumları)."
        badge={{ icon: ScrollText, text: `${rows.length} kayıt` }}
      />
      <DataTable rows={rows} columns={columns} getRowId={(r) => r.id} searchPlaceholder="Şirket veya açıklama ara…" storageKey="table_platform_audit_v1" emptyMessage="Platform kaydı yok." />

      <div className="card" style={{ marginTop: 'var(--space-3)' }}>
        <h3 style={{ marginTop: 0 }}>Erişim Gözden Geçirme (platform yöneticileri)</h3>
        <p className="form-hint">Dönemsel kontrol: 2FA kapalı veya uzun süredir girmeyen hesapları kapatın. Destek oturumu sayısı son 90 gündür.</p>
        <table className="items-table">
          <thead><tr><th>Kullanıcı</th><th>2FA</th><th>Son giriş</th><th>Destek oturumu (90 gün)</th></tr></thead>
          <tbody>
            {access.map((a) => (
              <tr key={a.username}>
                <td>{a.username}{a.fullName ? ` (${a.fullName})` : ''}</td>
                <td>{a.totpEnabled ? 'Açık' : <strong style={{ color: 'var(--color-danger)' }}>Kapalı</strong>}</td>
                <td>{fmtDate(a.lastLoginAt)}</td>
                <td>{a.supportSessions90d}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <div className="card" style={{ marginTop: 'var(--space-3)' }}>
        <h3 style={{ marginTop: 0 }}>Silme Sertifikaları</h3>
        <table className="items-table">
          <thead><tr><th>Tarih</th><th>Şirket</th><th>VKN</th><th>Silinen satır</th><th>Gerekçe</th><th>SHA-256</th></tr></thead>
          <tbody>
            {certs.length === 0 && <tr><td colSpan={6} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Silinmiş şirket yok.</td></tr>}
            {certs.map((c) => (
              <tr key={c.id}><td>{fmtDate(c.deletedAt)}</td><td>{c.companyName} (#{c.companyId})</td><td>{c.taxNumber ?? '—'}</td><td>{c.totalRows}</td><td>{c.reason}</td><td><code title={c.sha256}>{c.sha256.slice(0, 12)}…</code></td></tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  )
}
