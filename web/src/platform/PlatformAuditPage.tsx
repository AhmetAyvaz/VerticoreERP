import { ScrollText } from 'lucide-react'
import { useEffect, useState } from 'react'
import { apiClient } from '../api/client'
import { DataTable, type ColumnDef } from '../components/DataTable'
import { PageHeader } from '../components/PageHeader'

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
  PLATFORM_MEMBER_ADDED: 'Üye eklendi',
  SUPPORT_SESSION_STARTED: 'Destek oturumu başladı',
  SUPPORT_SESSION_ENDED: 'Destek oturumu bitti',
  SUPPORT_ACTION: 'Destek işlemi',
}

/** Platform işlemlerinin (giriş, durum/paket/modül değişikliği, üye ekleme) şirketler arası denetim izi. */
export function PlatformAuditPage() {
  const [rows, setRows] = useState<AuditRow[]>([])
  useEffect(() => {
    apiClient.get<AuditRow[]>('/api/platform/audit').then((r) => setRows(r.data))
  }, [])

  const columns: ColumnDef<AuditRow>[] = [
    { key: 'at', header: 'Tarih', accessor: (r) => r.createdAt, filterType: 'text', width: '150px', render: (r) => new Date(r.createdAt).toLocaleString('tr-TR', { dateStyle: 'short', timeStyle: 'medium' }) },
    { key: 'event', header: 'İşlem', accessor: (r) => EVENT_LABEL[r.eventType] ?? r.eventType, filterType: 'text', width: '180px' },
    { key: 'company', header: 'Şirket', accessor: (r) => r.companyName ?? '', filterType: 'text', searchable: true, width: '200px' },
    { key: 'actor', header: 'Yapan', accessor: (r) => r.actor ?? '', filterType: 'text', width: '130px' },
    { key: 'msg', header: 'Açıklama', accessor: (r) => r.message, filterType: 'text', searchable: true },
  ]

  return (
    <div>
      <PageHeader breadcrumb={['Platform', 'Denetim']} title="Platform Denetim İzi" badge={{ icon: ScrollText, text: `${rows.length} kayıt` }} />
      <DataTable rows={rows} columns={columns} getRowId={(r) => r.id} searchPlaceholder="Şirket veya açıklama ara…" storageKey="table_platform_audit_v1" emptyMessage="Platform kaydı yok." />
    </div>
  )
}
