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
  const [menu, setMenu] = useState<MenuItem[] | null>(null)

  useEffect(() => {
    const sum = (rows: { balance?: number | null }[]) => rows.reduce((a, r) => a + (r.balance ?? 0), 0)
    const tasks: Promise<Kpi | null>[] = [
      apiClient.get<{ balance?: number }[]>('/api/sales/customers')
        .then((r) => ({ label: 'Toplam Alacak (Müşteriler)', value: formatMoney(sum(r.data)) + ' TL', to: '/finance/reports/customer-aging' })).catch(() => null),
      apiClient.get<{ balance?: number }[]>('/api/purchases/suppliers')
        .then((r) => ({ label: 'Toplam Borç (Tedarikçiler)', value: formatMoney(sum(r.data)) + ' TL', to: '/finance/reports/supplier-aging' })).catch(() => null),
      apiClient.get<{ currentBalance?: number }[]>('/api/finance/accounts')
        .then((r) => ({ label: 'Kasa / Banka Bakiyesi', value: formatMoney(r.data.reduce((a, x) => a + (x.currentBalance ?? 0), 0)) + ' TL', to: '/finance/reports/cash-bank-balances' })).catch(() => null),
      apiClient.get<{ rows: { totalValue: number }[] }>('/api/inventory/stock-valuation')
        .then((r) => ({ label: 'Stok Değeri', value: formatMoney(r.data.rows.reduce((a, x) => a + (x.totalValue ?? 0), 0)) + ' TL', to: '/inventory/reports/stock-valuation' })).catch(() => null),
      apiClient.get<{ status?: string }[]>('/api/sales/invoices')
        .then((r) => ({ label: 'Onay Bekleyen Satış Faturası', value: String(r.data.filter((i) => i.status === 'DRAFT' || i.status === 'PENDING_APPROVAL').length), to: '/sales/invoices' })).catch(() => null),
    ]
    Promise.all(tasks).then((list) => setKpis(list.filter((k): k is Kpi => k != null)))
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
