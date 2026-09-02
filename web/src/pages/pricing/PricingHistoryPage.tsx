import { History } from 'lucide-react'
import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { PricingAuditLog } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'

/**
 * bkz. PROGRESS madde 126 FAZ 6 (spec §7) - "Fiyat Override Geçmişi".
 * `pricing_audit_logs` kırılmaz iz kaydını salt-okunur listeler (sözleşme/liste fiyatının
 * belge satırında elle değiştirildiği her olay: kim, hangi belge/satır, orijinal→override
 * fiyat, gerekçe, ne zaman).
 */
const DOC_LABEL: Record<string, string> = {
  SALES_INVOICE: 'Satış Faturası',
  SALES_ORDER: 'Satış Siparişi',
  PURCHASE_INVOICE: 'Satın Alma Faturası',
}

function money(n?: number) {
  return n === undefined || n === null ? '-' : n.toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 4 })
}

export function PricingHistoryPage() {
  const [rows, setRows] = useState<PricingAuditLog[]>([])

  useEffect(() => {
    apiClient.get<PricingAuditLog[]>('/api/v1/pricing/audit-logs').then((res) => setRows(res.data))
  }, [])

  const columns: ColumnDef<PricingAuditLog>[] = [
    {
      key: 'createdAt',
      header: 'Tarih',
      accessor: (r) => r.createdAt,
      render: (r) => (r.createdAt ? r.createdAt.slice(0, 19).replace('T', ' ') : '-'),
    },
    { key: 'doc', header: 'Belge', accessor: (r) => `${DOC_LABEL[r.documentType] ?? r.documentType} #${r.documentId ?? '-'}` },
    { key: 'line', header: 'Satır', accessor: (r) => r.lineId ?? '-' },
    { key: 'user', header: 'Kullanıcı', accessor: (r) => r.userName ?? (r.userId ? `#${r.userId}` : '-') },
    { key: 'original', header: 'Motor Fiyatı', accessor: (r) => money(r.originalPrice) },
    { key: 'overridden', header: 'Girilen Fiyat', accessor: (r) => money(r.overriddenPrice) },
    { key: 'reason', header: 'Gerekçe', accessor: (r) => r.reason ?? '-' },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Fiyat ve Anlaşma Yönetimi', 'Fiyat Override Geçmişi']}
        title="Fiyat Override Geçmişi"
        badge={{ icon: History, text: `Toplam: ${rows.length}` }}
      />
      <DataTable rows={rows} columns={columns} getRowId={(r) => r.id} searchPlaceholder="Gerekçe / kullanıcı ara..." storageKey="table_pricing_audit_v1" />
    </div>
  )
}
