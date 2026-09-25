import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { apiClient } from '../api/client'
import type { MenuItem } from '../api/types'
import { PageHeader } from '../components/PageHeader'
import { formatMoney } from '../utils/reportExport'

interface Kpi {
  label: string
  value: string
  to: string
}

/** Açılış ekranı: kullanıcının yetkisi olan uçlardan özet rakamlar; yetkisiz/başarısız kart hiç gösterilmez. */
export function DashboardPage() {
  const [kpis, setKpis] = useState<Kpi[]>([])
  const [monthly, setMonthly] = useState<{ label: string; total: number }[]>([])
  const [menu, setMenu] = useState<MenuItem[] | null>(null)

  useEffect(() => {
    const sum = (rows: { balance?: number | null }[]) => rows.reduce((a, r) => a + (r.balance ?? 0), 0)
    const tasks: Promise<Kpi | null>[] = [
      apiClient.get<{ balance?: number }[]>('/api/sales/customers')
        .then((r) => (r.data.some((x) => x.balance != null) ? { label: 'Toplam Alacak (Müşteriler)', value: formatMoney(sum(r.data)) + ' TL', to: '/finance/reports/customer-aging' } : null)).catch(() => null),
      apiClient.get<{ balance?: number }[]>('/api/purchases/suppliers')
        .then((r) => (r.data.some((x) => x.balance != null) ? { label: 'Toplam Borç (Tedarikçiler)', value: formatMoney(sum(r.data)) + ' TL', to: '/finance/reports/supplier-aging' } : null)).catch(() => null),
      apiClient.get<{ currentBalance?: number }[]>('/api/finance/accounts')
        .then((r) => (r.data.some((x) => x.currentBalance != null) ? { label: 'Kasa / Banka Bakiyesi', value: formatMoney(r.data.reduce((a, x) => a + (x.currentBalance ?? 0), 0)) + ' TL', to: '/finance/reports/cash-bank-balances' } : null)).catch(() => null),
      apiClient.get<{ rows: { totalValue: number }[] }>('/api/inventory/stock-valuation')
        .then((r) => ({ label: 'Stok Değeri', value: formatMoney(r.data.rows.reduce((a, x) => a + (x.totalValue ?? 0), 0)) + ' TL', to: '/inventory/reports/stock-valuation' })).catch(() => null),
      apiClient.get<{ status?: string; dueDate: string; amount: number }[]>('/api/finance/checks')
        .then((r) => {
          const open = r.data.filter((c) => ['PORTFOYDE', 'TAHSILDE', 'TEMINATA_VERILDI'].includes(c.status ?? ''))
          const today = new Date(new Date().toDateString()).getTime()
          const overdue = open.filter((c) => new Date(c.dueDate).getTime() < today)
          return { label: 'Vadesi Geçmiş Çek/Senet', value: String(overdue.length) + ' · ' + formatMoney(overdue.reduce((a, c) => a + Number(c.amount), 0)) + ' TL', to: '/finance/check-portfolio' }
        }).catch(() => null),
      apiClient.get<{ status?: string }[]>('/api/sales/invoices')
        .then((r) => ({ label: 'Onay Bekleyen Satış Faturası', value: String(r.data.filter((i) => i.status === 'DRAFT' || i.status === 'PENDING_APPROVAL').length), to: '/sales/invoices' })).catch(() => null),
    ]
    Promise.all(tasks).then((list) => setKpis(list.filter((k): k is Kpi => k != null)))
    apiClient.get<{ status?: string; invoiceDate: string; grandTotal?: number }[]>('/api/sales/invoices').then((r) => {
      const now = new Date()
      const months = Array.from({ length: 6 }, (_, i) => {
        const d = new Date(now.getFullYear(), now.getMonth() - 5 + i, 1)
        return { key: d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0'), label: d.toLocaleDateString('tr-TR', { month: 'short' }), total: 0 }
      })
      r.data.filter((i) => i.status === 'APPROVED' || i.status === 'CONFIRMED').forEach((i) => {
        const m = months.find((x) => i.invoiceDate?.startsWith(x.key))
        if (m) m.total += Number(i.grandTotal ?? 0)
      })
      setMonthly(months.map(({ label, total }) => ({ label, total })))
    }).catch(() => {})
    apiClient.get<MenuItem[]>('/api/config/menu').then((r) => setMenu(r.data)).catch(() => setMenu([]))
  }, [])

  return (
    <div>
      <PageHeader breadcrumb={['Ana Sayfa']} title="Genel Bakış" />
      {kpis.length > 0 && (
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))', gap: '1rem', marginBottom: '1.5rem', alignItems: 'stretch' }}>
          {kpis.map((k) => (
            <Link key={k.label} to={k.to} className="card" style={{ padding: '1rem', margin: 0, textDecoration: 'none', color: 'inherit' }}>
              <div style={{ fontSize: '0.8rem', color: 'var(--color-text-muted)' }}>{k.label}</div>
              <div style={{ fontSize: '1.4rem', fontWeight: 600, marginTop: '0.25rem' }}>{k.value}</div>
            </Link>
          ))}
        </div>
      )}
      {monthly.some((m) => m.total > 0) && (
        <div className="card" style={{ padding: '1rem', marginBottom: '1.5rem' }}>
          <div style={{ fontSize: '0.8rem', color: 'var(--color-text-muted)', marginBottom: '0.5rem' }}>Aylık Satış (onaylı faturalar, KDV dahil)</div>
          <div style={{ display: 'flex', alignItems: 'flex-end', gap: '0.75rem', height: '120px' }}>
            {monthly.map((m) => {
              const max = Math.max(...monthly.map((x) => x.total))
              return (
                <div key={m.label} style={{ flex: 1, display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'flex-end', height: '100%' }} title={formatMoney(m.total) + ' TL'}>
                  <div style={{ width: '100%', maxWidth: '48px', height: (max > 0 ? Math.max((m.total / max) * 90, m.total > 0 ? 4 : 0) : 0) + '%', background: 'var(--color-primary)', borderRadius: '4px 4px 0 0' }} />
                  <div style={{ fontSize: '0.75rem', color: 'var(--color-text-muted)', marginTop: '0.25rem' }}>{m.label}</div>
                </div>
              )
            })}
          </div>
        </div>
      )}
      {menu && menu.filter((m) => m.enabled).length === 0 ? (
        <p style={{ color: 'var(--color-text-muted)' }}>Hesabınıza henüz yetki tanımlanmamış. Sistem yöneticinizle iletişime geçin.</p>
      ) : (
        <>
          <h3>Sık Kullanılan Ekranlar</h3>
          <div style={{ display: 'flex', flexWrap: 'wrap', gap: '0.5rem' }}>
            {(menu ?? []).filter((m) => m.enabled).slice(0, 12).map((m) => (
              <Link key={m.route} to={m.route} className="btn btn-secondary">{m.label}</Link>
            ))}
          </div>
        </>
      )}
    </div>
  )
}
