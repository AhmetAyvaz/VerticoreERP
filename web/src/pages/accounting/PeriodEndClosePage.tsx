import { confirmDialog } from '../../components/ConfirmDialog'
import { useEffect, useMemo, useState } from 'react'
import { CalendarCheck, Undo2, Zap } from 'lucide-react'
import { apiClient } from '../../api/client'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { IfPageAction } from '../../components/PermissionGuard'
import { useNotification } from '../../layout/NotificationContext'
import { formatMoney } from '../../utils/reportExport'

interface Run {
  id: number
  periodYear: number
  periodMonth: number
  kind: 'REFLECTION' | 'RESULT_TRANSFER'
  status: 'POSTED' | 'REVERSED'
  journalEntryId?: number
  totalAmount: number
}

/**
 * bkz. PROGRESS madde 134 FAZ C ([TC-MIZAN-005]) - Dönem Sonu Maliyet Aktarımı ve 7/A → 7/B
 * kapatma. REFLECTION: 77x gider → 771 yansıtma → 632 sonuç. RESULT_TRANSFER: tüm gelir/gider
 * → 690 Dönem Kârı/Zararı.
 */
export function PeriodEndClosePage() {
  const { showNotification } = useNotification()
  const now = new Date()
  const [year, setYear] = useState(now.getFullYear())
  const [month, setMonth] = useState(now.getMonth() + 1)
  const [preview, setPreview] = useState<{ byAccount: Record<string, number>; total: number } | null>(null)
  const [runs, setRuns] = useState<Run[]>([])
  const [open, setOpen] = useState(false)

  const loadRuns = () => apiClient.get<Run[]>('/api/accounting/period-end/runs').then((r) => setRuns(r.data))
  useEffect(() => {
    loadRuns()
  }, [])

  const loadPreview = () => {
    apiClient
      .get<{ byAccount: Record<string, number>; total: number }>('/api/accounting/period-end/reflection-preview', { params: { year, month } })
      .then((r) => setPreview(r.data))
  }

  const act = async (path: string, label: string) => {
    if (!await confirmDialog(`${year}-${String(month).padStart(2, '0')} — ${label} fişi oluşturulsun mu?`)) return
    try {
      await apiClient.post(`/api/accounting/period-end/${path}`, { year, month })
      showNotification({ type: 'success', title: 'Oluşturuldu', message: `${label} fişi oluşturuldu.` })
      setPreview(null)
      setOpen(false)
      loadRuns()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Oluşturulamadı', message: e.response?.data?.message ?? 'İşlem başarısız' })
    }
  }

  const reverse = async (id: number) => {
    if (!await confirmDialog('Bu kapanış koşusu ters kayıtla geri alınsın mı?')) return
    try {
      await apiClient.post(`/api/accounting/period-end/runs/${id}/reverse`)
      showNotification({ type: 'success', title: 'Geri Alındı', message: 'Ters kayıt fişi oluşturuldu.' })
      loadRuns()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Geri Alınamadı', message: e.response?.data?.message ?? 'İşlem başarısız' })
    }
  }

  const previewRows = useMemo(() => (preview ? Object.entries(preview.byAccount) : []), [preview])

  const columns: ColumnDef<Run>[] = [
    {
      key: 'period',
      header: 'Dönem',
      accessor: (r) => `${r.periodYear}-${String(r.periodMonth).padStart(2, '0')}`,
      filterType: 'text',
      render: (r) => <span className="doc-number-badge">{r.periodYear}-{String(r.periodMonth).padStart(2, '0')}</span>,
    },
    {
      key: 'kind',
      header: 'Tür',
      accessor: (r) => (r.kind === 'REFLECTION' ? 'Gider Yansıtma' : 'Sonuç Aktarımı'),
      filterType: 'enum',
      enumOptions: ['Gider Yansıtma', 'Sonuç Aktarımı'],
    },
    { key: 'totalAmount', header: 'Tutar', accessor: (r) => r.totalAmount, filterType: 'numberRange', render: (r) => formatMoney(r.totalAmount) },
    {
      key: 'status',
      header: 'Durum',
      accessor: (r) => (r.status === 'POSTED' ? 'Aktif' : 'Geri Alındı'),
      filterType: 'enum',
      enumOptions: ['Aktif', 'Geri Alındı'],
      render: (r) => <span className={`status-badge ${r.status === 'POSTED' ? 'status-approved' : 'status-rejected'}`}>{r.status === 'POSTED' ? 'AKTİF' : 'GERİ ALINDI'}</span>,
    },
    { key: 'journalEntryId', header: 'Yevmiye', accessor: (r) => r.journalEntryId ?? '', render: (r) => (r.journalEntryId ? <span className="doc-number-badge">#{r.journalEntryId}</span> : '-') },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe Yönetimi', 'İşlemler', 'Dönem Sonu Kapatma (7/A → 7/B)']}
        title="Dönem Sonu Kapatma (7/A → 7/B)"
        badge={{ icon: CalendarCheck, text: '632 / 771 / 690' }}
        actions={
          <IfPageAction action="CREATE">
            <button type="button" className="btn btn-primary" onClick={() => { setPreview(null); setOpen(true) }}>
              + Yeni Kapanış
            </button>
          </IfPageAction>
        }
      />

      <DataTable
        rows={runs}
        columns={columns}
        getRowId={(r) => r.id}
        searchPlaceholder="Kapanış ara..."
        storageKey="table_period_end_runs_v1"
        emptyMessage="Henüz kapanış koşusu yok."
        renderRowActions={(r) =>
          r.status === 'POSTED' ? (
            <button type="button" title="Geri Al (ters kayıt)" onClick={() => reverse(r.id)}>
              <Undo2 size={16} />
            </button>
          ) : null
        }
      />

      {open && (
        <Modal title="Yeni Dönem Sonu Kapanışı" onClose={() => setOpen(false)}>
          <div className="report-toolbar">
            <label>Yıl<input type="number" value={year} onChange={(e) => setYear(Number(e.target.value))} /></label>
            <label>Ay<input type="number" min={1} max={12} value={month} onChange={(e) => setMonth(Number(e.target.value))} /></label>
            <button type="button" className="btn btn-secondary" onClick={loadPreview}>7/A Gider Bakiyelerini Getir</button>
          </div>

          {preview && (
            <DataTable
              rows={previewRows.map(([acc, amt]) => ({ acc, amt }))}
              columns={[
                { key: 'acc', header: 'Hesap', accessor: (r: { acc: string; amt: number }) => r.acc, filterType: 'text' },
                { key: 'amt', header: 'Dönem Borç Bakiyesi', accessor: (r: { acc: string; amt: number }) => r.amt, filterType: 'numberRange', render: (r: { acc: string; amt: number }) => formatMoney(r.amt) },
              ]}
              getRowId={(r) => r.acc}
              searchPlaceholder="Hesap ara..."
              emptyMessage="Bu dönemde yansıtılacak 7/A gider bakiyesi yok."
            />
          )}
          {preview && previewRows.length > 0 && <p className="form-hint">Toplam: <strong>{formatMoney(preview.total)}</strong></p>}

          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={() => setOpen(false)}>Vazgeç</button>
            <button type="button" className="btn btn-secondary" onClick={() => act('transfer-result', 'Sonuç Aktarımı (→ 690)')}>
              <Zap size={14} /> Sonuç Aktarım Fişi
            </button>
            <button type="button" className="btn btn-primary" onClick={() => act('reflect', 'Gider Yansıtma (7/A → 632)')}>
              <Zap size={14} /> Yansıtma Fişi
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}
