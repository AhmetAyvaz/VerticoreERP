import { useEffect, useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import { Wallet } from 'lucide-react'
import { apiClient } from '../../api/client'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'
import { SummaryToggleButton } from '../../components/SummaryToggleButton'
import { formatMoney } from '../../utils/reportExport'
import type { CheckNote } from '../../api/types'

const STATUS_LABEL: Record<string, string> = {
  PORTFOYDE: 'Portföyde',
  TAHSILDE: 'Tahsilde (Bankada)',
  TEMINATA_VERILDI: 'Teminata Verildi',
  TAHSIL_EDILDI: 'Tahsil Edildi',
  CIRO_EDILDI: 'Ciro Edildi',
  KARSILIKSIZ: 'Karşılıksız',
  IADE_EDILDI: 'İade Edildi',
}
// Portföyü oluşturan (henüz kapanmamış) durumlar.
const OPEN_STATUSES = ['PORTFOYDE', 'TAHSILDE', 'TEMINATA_VERILDI']
const DAY_MS = 86_400_000

const dayDiff = (due: string) => Math.floor((new Date(due).getTime() - new Date(new Date().toDateString()).getTime()) / DAY_MS)

/** Çek/Senet portföyü: açık kıymetler, vade uyarıları ve durum dağılımı. İşlemler (tahsil, ciro, iade…) Tahsilat/Ödeme Giriş Listesi'nde yapılır. */
export function CheckPortfolioPage() {
  const [summaryCollapsed, setSummaryCollapsed] = useState(true)
  const [rows, setRows] = useState<CheckNote[]>([])
  const [status, setStatus] = useState('OPEN')
  const [loading, setLoading] = useState(false)

  useEffect(() => {
    setLoading(true)
    apiClient.get<CheckNote[]>('/api/finance/checks').then((r) => setRows(r.data)).finally(() => setLoading(false))
  }, [])

  const open = useMemo(() => rows.filter((r) => OPEN_STATUSES.includes(r.status ?? '')), [rows])
  const overdue = open.filter((r) => dayDiff(r.dueDate) < 0)
  const soon = open.filter((r) => dayDiff(r.dueDate) >= 0 && dayDiff(r.dueDate) <= 7)
  const sum = (l: CheckNote[]) => l.reduce((t, r) => t + Number(r.amount), 0)

  const shown = status === 'OPEN' ? open : status === 'ALL' ? rows : rows.filter((r) => r.status === status)

  const columns: ColumnDef<CheckNote>[] = [
    { key: 'type', header: 'Tür', accessor: (r) => (r.instrumentType === 'CEK' ? 'Çek' : 'Senet'), filterType: 'text', width: '80px' },
    { key: 'dir', header: 'Yön', accessor: (r) => (r.direction === 'ALINAN' ? 'Alınan' : 'Verilen'), filterType: 'text', width: '90px' },
    { key: 'no', header: 'Numara', accessor: (r) => r.instrumentNumber ?? '', filterType: 'text', searchable: true },
    { key: 'bank', header: 'Banka', accessor: (r) => r.bankName ?? '', filterType: 'text', searchable: true },
    {
      key: 'due', header: 'Vade', accessor: (r) => r.dueDate, filterType: 'text', width: '150px',
      render: (r) => {
        const d = dayDiff(r.dueDate)
        const isOpen = OPEN_STATUSES.includes(r.status ?? '')
        const color = !isOpen ? undefined : d < 0 ? 'var(--color-danger, #dc2626)' : d <= 7 ? 'var(--color-warning, #d97706)' : undefined
        return (
          <span style={{ color }}>
            {new Date(r.dueDate).toLocaleDateString('tr-TR')}
            {isOpen && d < 0 ? ` (${-d} gün geçti)` : isOpen && d <= 7 ? ` (${d} gün)` : ''}
          </span>
        )
      },
    },
    { key: 'amount', header: 'Tutar', accessor: (r) => r.amount, filterType: 'numberRange', render: (r) => <span style={{ display: 'block', textAlign: 'right' }}>{formatMoney(r.amount)}</span>, width: '130px' },
    { key: 'status', header: 'Durum', accessor: (r) => STATUS_LABEL[r.status ?? ''] ?? r.status ?? '', filterType: 'text', width: '160px' },
  ]

  return (
    <div>
      <PageHeader breadcrumb={['Finans Yönetimi', 'İşlemler', 'Çek/Senet Portföyü']} title="Çek/Senet Portföyü" badge={{ icon: Wallet, text: `${open.length} açık kıymet` }} actions={<SummaryToggleButton collapsed={summaryCollapsed} onToggle={() => setSummaryCollapsed((v) => !v)} />} />
      {/* bkz. ISLETME_KURULUM_BULGULARI.md madde 48 - yeni bir çek/senet burada değil,
       * Tahsilat/Ödeme Giriş ekranından açılır; bu ekran yalnızca takip/durum güncellemesi içindir. */}
      <p className="form-hint" style={{ marginTop: 0 }}>
        Yeni bir çek/senet buradan değil, <Link to="/finance/transactions/form">Tahsilat/Ödeme Giriş</Link>i sırasında
        "Çek/Senet" ödeme yöntemi seçilerek oluşturulur.
      </p>
      {!summaryCollapsed && (
      <div className="kpi-grid">
        <div className="kpi-card"><div className="kpi-card-label">Açık Portföy Tutarı</div><div className="kpi-card-value">{formatMoney(sum(open))} TL</div></div>
        <div className="kpi-card"><div className="kpi-card-label">Vadesi Geçmiş</div><div className="kpi-card-value">{overdue.length} · {formatMoney(sum(overdue))} TL</div></div>
        <div className="kpi-card"><div className="kpi-card-label">7 Gün İçinde Vadesi Gelen</div><div className="kpi-card-value">{soon.length} · {formatMoney(sum(soon))} TL</div></div>
      </div>
      )}
      <div className="report-toolbar">
        <label>
          Durum{' '}
          <select value={status} onChange={(e) => setStatus(e.target.value)}>
            <option value="OPEN">Açık portföy</option>
            <option value="ALL">Tümü</option>
            {Object.entries(STATUS_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
          </select>
        </label>
        <span style={{ color: 'var(--color-text-muted)', flex: 1 }}>
          Tahsil, ciro, teminat ve iade işlemleri için <Link to="/finance/transactions">Tahsilat/Ödeme Giriş Listesi</Link>.
        </span>
        {loading && <span>Yükleniyor…</span>}
      </div>
      <DataTable rows={shown} columns={columns} getRowId={(r) => r.id!} searchPlaceholder="Numara veya banka ara…" storageKey="table_check_portfolio_v1" emptyMessage="Kayıt yok." />
    </div>
  )
}
