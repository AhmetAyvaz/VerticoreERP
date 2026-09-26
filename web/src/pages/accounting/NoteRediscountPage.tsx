import { confirmDialog } from '../../components/ConfirmDialog'
import { useEffect, useState } from 'react'
import { Percent, Zap, Undo2 } from 'lucide-react'
import { apiClient } from '../../api/client'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { IfPageAction } from '../../components/PermissionGuard'
import { useNotification } from '../../layout/NotificationContext'
import { formatMoney } from '../../utils/reportExport'
import { DateField } from '../../components/DateField'

interface RediscountLine {
  checkNoteId: number
  direction: 'ALINAN' | 'VERILEN'
  referenceLabel?: string
  nominalAmount: number
  daysToMaturity: number
  rediscountAmount: number
}

interface RediscountRun {
  id: number
  valuationDate: string
  annualRatePct: number
  status: 'DRAFT' | 'POSTED' | 'REVERSED'
  totalReceivable: number
  totalPayable: number
}

/**
 * bkz. PROGRESS madde 134 FAZ C ([TC-FIN-008]) - Senet Reeskontu (VUK 281/285). Vadesi
 * değerleme gününden sonra olan portföydeki senetler iç iskonto ile bugünkü değerine indirgenir;
 * alacak senetleri 657/122.01, borç senetleri 322.01/647. Ertesi dönem ters kayıtla iptal.
 */
export function NoteRediscountPage() {
  const { showNotification } = useNotification()
  const [valuationDate, setValuationDate] = useState(new Date().toISOString().slice(0, 10))
  const [rate, setRate] = useState('')
  const [preview, setPreview] = useState<{ lines: RediscountLine[]; totalReceivable: number; totalPayable: number } | null>(null)
  const [runs, setRuns] = useState<RediscountRun[]>([])
  const [busy, setBusy] = useState(false)
  const [open, setOpen] = useState(false)

  const loadRuns = () => apiClient.get<RediscountRun[]>('/api/accounting/note-rediscount/runs').then((r) => setRuns(r.data))

  useEffect(() => {
    loadRuns()
  }, [])

  const runPreview = () => {
    setBusy(true)
    apiClient
      .get<{ lines: RediscountLine[]; totalReceivable: number; totalPayable: number }>('/api/accounting/note-rediscount/preview', {
        params: { valuationDate, annualRatePct: rate || undefined },
      })
      .then((r) => setPreview(r.data))
      .catch((err) => {
        const e = err as { response?: { data?: { message?: string } } }
        showNotification({ type: 'error', title: 'Önizleme Başarısız', message: e.response?.data?.message ?? 'Reeskont önizlemesi alınamadı' })
      })
      .finally(() => setBusy(false))
  }

  const createAndPost = async () => {
    if (!await confirmDialog(`${valuationDate} reeskont fişi oluşturulup finansa aktarılsın mı?`)) return
    setBusy(true)
    try {
      const created = await apiClient.post<RediscountRun>('/api/accounting/note-rediscount/runs', {
        valuationDate,
        annualRatePct: rate || undefined,
      })
      const posted = await apiClient.post<RediscountRun>(`/api/accounting/note-rediscount/runs/${created.data.id}/post`)
      showNotification({
        type: 'success',
        title: 'Reeskont Fişi Oluşturuldu',
        message: `Alacak senetleri ${formatMoney(posted.data.totalReceivable)} / Borç senetleri ${formatMoney(posted.data.totalPayable)} TL`,
      })
      setPreview(null)
      setOpen(false)
      loadRuns()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Aktarılamadı', message: e.response?.data?.message ?? 'Reeskont fişi oluşturulamadı' })
    } finally {
      setBusy(false)
    }
  }

  const reverse = async (runId: number) => {
    if (!await confirmDialog('Bu reeskont koşusu ters kayıtla (ertesi gün) geri alınsın mı?')) return
    try {
      await apiClient.post(`/api/accounting/note-rediscount/runs/${runId}/reverse`)
      showNotification({ type: 'success', title: 'Geri Alındı', message: 'Ters reeskont fişi oluşturuldu.' })
      loadRuns()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Geri Alınamadı', message: e.response?.data?.message ?? 'Geri alınamadı' })
    }
  }

  const runLabel = (s: RediscountRun['status']) => (s === 'POSTED' ? 'Aktarıldı' : s === 'REVERSED' ? 'Geri Alındı' : 'Taslak')

  const columns: ColumnDef<RediscountRun>[] = [
    { key: 'valuationDate', header: 'Değerleme Tarihi', accessor: (r) => r.valuationDate, filterType: 'dateRange', render: (r) => <span className="doc-number-badge">{r.valuationDate}</span> },
    { key: 'annualRatePct', header: 'Faiz %', accessor: (r) => r.annualRatePct, filterType: 'numberRange' },
    { key: 'totalReceivable', header: 'Alacak Senetleri', accessor: (r) => r.totalReceivable, filterType: 'numberRange', render: (r) => formatMoney(r.totalReceivable) },
    { key: 'totalPayable', header: 'Borç Senetleri', accessor: (r) => r.totalPayable, filterType: 'numberRange', render: (r) => formatMoney(r.totalPayable) },
    {
      key: 'status',
      header: 'Durum',
      accessor: (r) => runLabel(r.status),
      filterType: 'enum',
      enumOptions: ['Taslak', 'Aktarıldı', 'Geri Alındı'],
      render: (r) => (
        <span className={`status-badge ${r.status === 'POSTED' ? 'status-approved' : r.status === 'REVERSED' ? 'status-rejected' : 'status-pending'}`}>{runLabel(r.status).toUpperCase()}</span>
      ),
    },
  ]

  const lineColumns: ColumnDef<RediscountLine>[] = [
    { key: 'direction', header: 'Yön', accessor: (l) => (l.direction === 'ALINAN' ? 'Alacak Senedi' : 'Borç Senedi'), filterType: 'enum', enumOptions: ['Alacak Senedi', 'Borç Senedi'] },
    { key: 'referenceLabel', header: 'Senet', accessor: (l) => l.referenceLabel ?? '', filterType: 'text', render: (l) => (l.referenceLabel ? <span className="doc-number-badge">{l.referenceLabel}</span> : '-') },
    { key: 'nominalAmount', header: 'Nominal', accessor: (l) => l.nominalAmount, filterType: 'numberRange', render: (l) => formatMoney(l.nominalAmount) },
    { key: 'daysToMaturity', header: 'Vadeye Gün', accessor: (l) => l.daysToMaturity, filterType: 'numberRange' },
    { key: 'rediscountAmount', header: 'Reeskont Tutarı', accessor: (l) => l.rediscountAmount, filterType: 'numberRange', render: (l) => formatMoney(l.rediscountAmount) },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe Yönetimi', 'İşlemler', 'Senet Reeskontu']}
        title="Senet Reeskontu (VUK 281 / 285)"
        badge={{ icon: Percent, text: '657 / 647 · 122 / 322' }}
        actions={
          <IfPageAction action="CREATE">
            <button type="button" className="btn btn-primary" onClick={() => { setPreview(null); setOpen(true) }}>
              + Yeni Reeskont
            </button>
          </IfPageAction>
        }
      />

      <DataTable
        rows={runs}
        columns={columns}
        getRowId={(r) => r.id}
        searchPlaceholder="Reeskont ara..."
        storageKey="table_note_rediscount_runs_v1"
        emptyMessage="Henüz reeskont yapılmadı."
        renderRowActions={(r) =>
          r.status === 'POSTED' ? (
            <button type="button" title="Geri Al (ters kayıt)" onClick={() => reverse(r.id)}>
              <Undo2 size={16} />
            </button>
          ) : null
        }
      />

      {open && (
        <Modal title="Yeni Senet Reeskontu" onClose={() => setOpen(false)} wide>
          <div className="report-toolbar">
            <label>
              Değerleme Tarihi
              <DateField value={valuationDate} onChange={(e) => setValuationDate(e.target.value)} />
            </label>
            <label>
              Yıllık Faiz Oranı (%)
              <input type="number" step="0.01" placeholder="Parametre varsayılanı" value={rate} onChange={(e) => setRate(e.target.value)} />
            </label>
            <button type="button" className="btn btn-secondary" onClick={runPreview} disabled={busy}>
              {busy ? 'Hesaplanıyor…' : 'Reeskonta Tabi Senetleri Getir'}
            </button>
          </div>

          {preview && (
            <>
              <div className="kpi-grid">
                <div className="kpi-card">
                  <div className="kpi-card-label">Alacak Sen. Reeskontu (657 gider)</div>
                  <div className="kpi-card-value">{formatMoney(preview.totalReceivable)} TL</div>
                </div>
                <div className="kpi-card">
                  <div className="kpi-card-label">Borç Sen. Reeskontu (647 gelir)</div>
                  <div className="kpi-card-value">{formatMoney(preview.totalPayable)} TL</div>
                </div>
              </div>
              <DataTable
                rows={preview.lines}
                columns={lineColumns}
                getRowId={(l) => l.checkNoteId}
                searchPlaceholder="Senet ara..."
                emptyMessage="Bu tarihte reeskonta tabi (vadesi ileri) senet yok."
              />
            </>
          )}

          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={() => setOpen(false)}>Vazgeç</button>
            <button type="button" className="btn btn-primary" onClick={createAndPost} disabled={busy || !preview || preview.lines.length === 0}>
              <Zap size={14} /> Reeskont Fişi Oluştur
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}
