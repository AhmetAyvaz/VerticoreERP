import { Activity } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../api/client'
import { DataTable, type ColumnDef } from '../components/DataTable'
import { PageHeader } from '../components/PageHeader'
import { STATUS_LABEL } from './platformLabels'

export interface CreditSummary {
  credits: number | null
  needToBuy: boolean | null
  contractEnd: string | null
  capturedAt: string | null
  error: string | null
  sentLast30Days: number
}

export interface CompanyRow {
  id: number
  name: string
  status: string
  planCode: string | null
  trialEndsAt: string | null
  maxUsers: number | null
  members: number
  presence: { active: number; passive: number; idle: number }
  lastLoginAt: string | null
  credit: CreditSummary
  healthScore: number
  healthBand: string
}

const BAND_CLASS: Record<string, string> = { 'SAĞLIKLI': 'status-badge-green', 'RİSKLİ': 'status-badge-amber', 'KRİTİK': 'status-badge-red' }

interface Overview {
  totals: {
    companies: number
    active: number
    trial: number
    suspended: number
    closed: number
    activeUsers: number
    passiveUsers: number
    idleUsers: number
    lowCredit: number
  }
  rows: CompanyRow[]
}

const fmt = (iso: string | null) => (iso ? new Date(iso).toLocaleString('tr-TR', { dateStyle: 'short', timeStyle: 'short' }) : '—')

/** Kontör hücresi: kalan kontör, düşükse/satın alma gerekiyorsa uyarı rengi; hiç sorgulanmadıysa "—". */
export function CreditCell({ c }: { c: CreditSummary }) {
  if (c.error) return <span style={{ color: 'var(--color-danger, #dc2626)' }} title={c.error}>Sorgulanamadı</span>
  if (c.credits == null) return <span style={{ color: 'var(--color-text-muted)' }}>—</span>
  const low = c.credits < 100 || c.needToBuy
  return <span style={{ color: low ? 'var(--color-danger, #dc2626)' : undefined, fontWeight: low ? 700 : 400 }}>{c.credits.toLocaleString('tr-TR')}{c.needToBuy ? ' · satın al' : ''}</span>
}

/** Platform panosu: şirketler, kullanıcı aktifliği (aktif/pasif/kullanmıyor) ve e-Fatura kontörü tek bakışta. */
export function PlatformDashboardPage() {
  const navigate = useNavigate()
  const [data, setData] = useState<Overview | null>(null)
  const [loading, setLoading] = useState(true)

  const load = () => {
    setLoading(true)
    apiClient.get<Overview>('/api/platform/overview').then((r) => setData(r.data)).finally(() => setLoading(false))
  }
  useEffect(() => {
    load()
    const t = window.setInterval(load, 30_000) // aktiflik canlı izlensin
    return () => window.clearInterval(t)
  }, [])

  const columns: ColumnDef<CompanyRow>[] = [
    { key: 'name', header: 'Şirket', accessor: (r) => r.name, filterType: 'text', searchable: true },
    {
      key: 'status', header: 'Durum', accessor: (r) => STATUS_LABEL[r.status] ?? r.status, filterType: 'text', width: '110px',
      render: (r) => <span className={`status-badge ${r.status === 'ACTIVE' ? 'status-approved' : r.status === 'TRIAL' ? 'status-default' : 'status-cancelled'}`}>{STATUS_LABEL[r.status] ?? r.status}</span>,
    },
    { key: 'plan', header: 'Paket', accessor: (r) => r.planCode ?? '', filterType: 'text', width: '110px' },
    {
      key: 'health', header: 'Sağlık', accessor: (r) => r.healthBand, filterType: 'enum', enumOptions: ['SAĞLIKLI', 'RİSKLİ', 'KRİTİK'], width: '110px',
      render: (r) => <span className={`status-badge ${BAND_CLASS[r.healthBand] ?? ''}`} title={`Skor: ${r.healthScore}`}>{r.healthBand}</span>,
    },
    { key: 'users', header: 'Kullanıcı', accessor: (r) => r.members, filterType: 'numberRange', width: '100px', render: (r) => `${r.members}${r.maxUsers ? ' / ' + r.maxUsers : ''}` },
    {
      key: 'presence', header: 'Aktif · Pasif · Kullanmıyor', accessor: (r) => r.presence.active, filterType: 'numberRange', width: '190px',
      render: (r) => (
        <span>
          <strong style={{ color: 'var(--color-success, #16a34a)' }}>{r.presence.active}</strong>
          {' · '}
          <strong style={{ color: 'var(--color-warning, #d97706)' }}>{r.presence.passive}</strong>
          {' · '}
          <span style={{ color: 'var(--color-text-muted)' }}>{r.presence.idle}</span>
        </span>
      ),
    },
    { key: 'last', header: 'Son giriş', accessor: (r) => r.lastLoginAt ?? '', filterType: 'text', width: '140px', render: (r) => fmt(r.lastLoginAt) },
    { key: 'credit', header: 'e-Fatura kontör', accessor: (r) => r.credit.credits, filterType: 'numberRange', width: '150px', render: (r) => <CreditCell c={r.credit} /> },
    { key: 'sent', header: 'Son 30 gün gönderilen', accessor: (r) => r.credit.sentLast30Days, filterType: 'numberRange', width: '150px' },
  ]

  const t = data?.totals
  return (
    <div>
      <PageHeader
        breadcrumb={['Platform', 'Pano']}
        title="Platform Panosu"
        badge={{ icon: Activity, text: t ? `${t.companies} şirket` : '…' }}
        actions={<button type="button" className="btn btn-secondary" onClick={load} disabled={loading}>{loading ? 'Yükleniyor…' : 'Yenile'}</button>}
      />
      {t && (
        <div className="kpi-grid">
          <div className="kpi-card"><div className="kpi-card-label">Şirketler (Aktif · Deneme · Askıda · Kapalı)</div><div className="kpi-card-value">{t.active} · {t.trial} · {t.suspended} · {t.closed}</div></div>
          <div className="kpi-card"><div className="kpi-card-label">Şu an aktif kullanıcı</div><div className="kpi-card-value" style={{ color: 'var(--color-success, #16a34a)' }}>{t.activeUsers}</div></div>
          <div className="kpi-card"><div className="kpi-card-label">Pasif (oturum açık, hareketsiz)</div><div className="kpi-card-value" style={{ color: 'var(--color-warning, #d97706)' }}>{t.passiveUsers}</div></div>
          <div className="kpi-card"><div className="kpi-card-label">Kullanmıyor</div><div className="kpi-card-value">{t.idleUsers}</div></div>
          <div className="kpi-card"><div className="kpi-card-label">Düşük kontörlü şirket</div><div className="kpi-card-value" style={{ color: t.lowCredit ? 'var(--color-danger, #dc2626)' : undefined }}>{t.lowCredit}</div></div>
        </div>
      )}
      <DataTable
        rows={data?.rows ?? []}
        columns={columns}
        getRowId={(r) => r.id}
        onEdit={(r) => navigate(`/platform/companies/${r.id}/manage`)}
        searchPlaceholder="Şirket ara…"
        storageKey="table_platform_dashboard_v1"
        emptyMessage="Şirket yok."
      />
    </div>
  )
}
