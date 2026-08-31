import { useEffect, useState } from 'react'
import { History } from 'lucide-react'
import { apiClient } from '../../api/client'
import type { AuditLogEntry } from '../../api/types'
import { AuditDiffModal } from '../../components/AuditDiffModal'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'

const SEVERITY_LABELS: Record<string, string> = { INFO: 'Info', WARNING: 'Warning', CRITICAL: 'Critical' }
const SEVERITY_BADGE: Record<string, string> = { INFO: 'status-default', WARNING: 'status-pending', CRITICAL: 'status-cancelled' }
const ACTION_TYPES = ['CREATE', 'UPDATE', 'DELETE', 'LOGIN', 'LOGOUT', 'LOGIN_FAILED', 'EXPORT']

/** bkz. PROGRESS madde 115 - "İşlem Tipi (Ekleme/Silme/Güncelleme)" Türkçe rozet. */
const ACTION_LABELS: Record<string, string> = {
  CREATE: 'Ekleme',
  UPDATE: 'Güncelleme',
  DELETE: 'Silme',
  LOGIN: 'Giriş',
  LOGOUT: 'Çıkış',
  LOGIN_FAILED: 'Başarısız Giriş',
  EXPORT: 'Dışa Aktarma',
}
const ACTION_BADGE: Record<string, string> = {
  CREATE: 'status-approved',
  UPDATE: 'status-pending',
  DELETE: 'status-cancelled',
  LOGIN: 'status-default',
  LOGOUT: 'status-default',
  LOGIN_FAILED: 'status-cancelled',
  EXPORT: 'status-default',
}

/** bkz. NumeratorListPage.tsx vb. - milisaniye hassasiyetli zaman damgası (GÖREV bölüm
 * 9.D "Milisaniye hassasiyetli Tarih/Saat"). */
function formatTimestamp(iso: string): string {
  const d = new Date(iso)
  const pad = (n: number, len = 2) => String(n).padStart(len, '0')
  return `${pad(d.getDate())}.${pad(d.getMonth() + 1)}.${d.getFullYear()} ${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}.${pad(d.getMilliseconds(), 3)}`
}

/**
 * bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
 * REFACTORING" bölüm 9.D - "Denetim İzi ve Güvenlik Hareket Logları (/audit-logs)".
 * "Append-Only SIEM İzleme": bu ekranda HİÇBİR düzenleme/silme aksiyonu YOKTUR (bkz.
 * AuditLogController - yalnızca `GET`/yeni kayıt ekleme uçları var, güncelleme/silme
 * ucu KASITLI olarak hiç yazılmadı) - liste GERÇEKTEN değiştirilemez bir günlüktür.
 */
export function AuditLogListPage() {
  const [logs, setLogs] = useState<AuditLogEntry[]>([])
  const [diffLog, setDiffLog] = useState<AuditLogEntry | null>(null)

  useEffect(() => {
    apiClient.get<AuditLogEntry[]>('/api/audit-logs').then((res) => setLogs(res.data))
  }, [])

  const columns: ColumnDef<AuditLogEntry>[] = [
    { key: 'createdAt', header: 'Tarih/Saat', accessor: (l) => l.createdAt, render: (l) => formatTimestamp(l.createdAt), filterType: 'dateRange', width: 'minmax(190px, 1fr)' },
    { key: 'createdByUsername', header: 'Kullanıcı', accessor: (l) => l.createdByUsername ?? 'Sistem', filterType: 'text', width: '140px' },
    { key: 'ipAddress', header: 'IP', accessor: (l) => l.ipAddress ?? '-', filterType: 'text', width: '120px' },
    { key: 'module', header: 'Modül', accessor: (l) => l.module ?? '-', filterType: 'text', width: '110px' },
    { key: 'page', header: 'Sayfa', accessor: (l) => l.page ?? '-', filterType: 'text', width: '140px' },
    {
      key: 'actionType',
      header: 'İşlem Tipi',
      accessor: (l) => ACTION_LABELS[l.actionType ?? ''] ?? l.actionType ?? l.eventType,
      filterType: 'enum',
      enumOptions: ACTION_TYPES.map((a) => ACTION_LABELS[a] ?? a),
      width: '130px',
      render: (l) =>
        l.actionType ? (
          <span className={`status-badge ${ACTION_BADGE[l.actionType] ?? 'status-default'}`}>{ACTION_LABELS[l.actionType] ?? l.actionType}</span>
        ) : (
          <span>{l.eventType}</span>
        ),
    },
    { key: 'entity', header: 'Nesne', accessor: (l) => l.relatedEntity ?? '-', filterType: 'text', width: '120px' },
    { key: 'message', header: 'Mesaj', accessor: (l) => l.message, filterType: 'text', width: 'minmax(220px, 2fr)' },
    {
      key: 'severity',
      header: 'Şüphe Seviyesi',
      accessor: (l) => SEVERITY_LABELS[l.severity] ?? l.severity,
      filterType: 'enum',
      enumOptions: Object.values(SEVERITY_LABELS),
      width: '120px',
      render: (l) => <span className={`status-badge ${SEVERITY_BADGE[l.severity] ?? 'status-default'}`}>{SEVERITY_LABELS[l.severity] ?? l.severity}</span>,
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Kullanıcı Yönetimi', 'İşlemler', 'Denetim İzi ve Güvenlik Hareket Logları']}
        title="Denetim İzi ve Güvenlik Hareket Logları"
        subtitle="Değiştirilemez (append-only) sistem/güvenlik hareket günlüğü."
        badge={{ icon: History, text: `Son ${logs.length} Kayıt` }}
      />
      <DataTable
        rows={logs}
        columns={columns}
        getRowId={(l) => l.id}
        searchPlaceholder="Log ara..."
        actionsWidth="90px"
        renderRowActions={(l) =>
          l.entityBefore || l.entityAfter ? (
            <button type="button" title="Değişiklik Detayını Gör" onClick={() => setDiffLog(l)}>
              Detay
            </button>
          ) : null
        }
      />

      {diffLog && (
        <AuditDiffModal
          title={`Değişiklik Detayı - ${ACTION_LABELS[diffLog.actionType ?? ''] ?? diffLog.eventType} (${diffLog.relatedEntity ?? ''})`}
          before={diffLog.entityBefore}
          after={diffLog.entityAfter}
          onClose={() => setDiffLog(null)}
        />
      )}
    </div>
  )
}
