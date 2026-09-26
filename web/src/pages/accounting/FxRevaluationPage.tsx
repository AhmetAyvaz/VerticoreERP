import { confirmDialog } from '../../components/ConfirmDialog'
import { useEffect, useMemo, useState } from 'react'
import { Coins, Zap, Undo2 } from 'lucide-react'
import { apiClient } from '../../api/client'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { IfPageAction } from '../../components/PermissionGuard'
import { useNotification } from '../../layout/NotificationContext'
import { formatMoney } from '../../utils/reportExport'
import { DateField } from '../../components/DateField'

interface FxLine {
  scope: string
  referenceId?: number
  referenceLabel?: string
  partyAccount: string
  currency: string
  foreignAmount: number
  bookedRate: number
  valuationRate: number
  bookedTry: number
  valuationTry: number
  difference: number
  isGain: boolean
}

interface FxRun {
  id: number
  valuationDate: string
  status: 'DRAFT' | 'POSTED' | 'REVERSED'
  totalGain: number
  totalLoss: number
  postedJournalEntryId?: number
  reversalJournalEntryId?: number
}

/**
 * bkz. PROGRESS madde 132 FAZ A ([TC-MIZAN-004]) - Dönem Sonu Kur Değerleme (VUK 280).
 * Değerleme tarihi seç → açık dövizli AR/AP fatura bakiyeleri değerlenir → "Değerleme Fişi
 * Oluştur" (646/656). Aktarılan koşu "Geri Al" ile ters kayıtla iptal edilir.
 */
export function FxRevaluationPage() {
  const { showNotification } = useNotification()
  const [valuationDate, setValuationDate] = useState(new Date().toISOString().slice(0, 10))
  const [preview, setPreview] = useState<{ lines: FxLine[]; totalGain: number; totalLoss: number } | null>(null)
  const [runs, setRuns] = useState<FxRun[]>([])
  const [busy, setBusy] = useState(false)
  const [open, setOpen] = useState(false)

  const loadRuns = () => apiClient.get<FxRun[]>('/api/accounting/fx-revaluation/runs').then((r) => setRuns(r.data))

  useEffect(() => {
    loadRuns()
  }, [])

  const runPreview = () => {
    setBusy(true)
    apiClient
      .get<{ lines: FxLine[]; totalGain: number; totalLoss: number }>('/api/accounting/fx-revaluation/preview', {
        params: { valuationDate },
      })
      .then((r) => setPreview(r.data))
      .catch((err) => {
        const e = err as { response?: { data?: { message?: string } } }
        showNotification({ type: 'error', title: 'Önizleme Başarısız', message: e.response?.data?.message ?? 'Kur önizlemesi alınamadı' })
      })
      .finally(() => setBusy(false))
  }

  const createAndPost = async () => {
    if (!await confirmDialog(`${valuationDate} degerleme fişi oluşturulup finansa aktarılsın mi?`)) return
    setBusy(true)
    try {
      const created = await apiClient.post<FxRun>('/api/accounting/fx-revaluation/runs', { valuationDate })
      const posted = await apiClient.post<FxRun>(`/api/accounting/fx-revaluation/runs/${created.data.id}/post`)
      showNotification({
        type: 'success',
        title: 'Değerleme Fişi Oluşturuldu',
        message: `Kambiyo Kari ${formatMoney(posted.data.totalGain)} / Zarar ${formatMoney(posted.data.totalLoss)} TL`,
      })
      setPreview(null)
      setOpen(false)
      loadRuns()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Aktarılamadı', message: e.response?.data?.message ?? 'Değerleme fişi oluşturulamadı' })
    } finally {
      setBusy(false)
    }
  }

  const reverse = async (runId: number) => {
    if (!await confirmDialog('Bu degerleme koşusu ters kayıtla geri alınsın mi?')) return
    try {
      await apiClient.post(`/api/accounting/fx-revaluation/runs/${runId}/reverse`)
      showNotification({ type: 'success', title: 'Geri Alındı', message: 'Ters degerleme fişi oluşturuldu.' })
      loadRuns()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Geri Alınamadı', message: e.response?.data?.message ?? 'Geri alınamadı' })
    }
  }

  const totals = useMemo(() => {
    if (!preview) return { gain: 0, loss: 0, net: 0 }
    return { gain: preview.totalGain, loss: preview.totalLoss, net: preview.totalGain - preview.totalLoss }
  }, [preview])

  const scopeLabel = (scope: string) =>
    scope === 'AR' ? 'Alacak (120)' : scope === 'AP' ? 'Borç (320)' : scope === 'CASH_BANK' ? 'Kasa/Banka' : scope === 'CHECK_NOTE' ? 'Cek/Senet' : scope

  const runLabel = (s: FxRun['status']) => (s === 'POSTED' ? 'Aktarıldı' : s === 'REVERSED' ? 'Geri Alındı' : 'Taslak')

  const columns: ColumnDef<FxRun>[] = [
    { key: 'valuationDate', header: 'Değerleme Tarihi', accessor: (r) => r.valuationDate, filterType: 'dateRange', render: (r) => <span className="doc-number-badge">{r.valuationDate}</span> },
    { key: 'totalGain', header: 'Kambiyo Karı (646)', accessor: (r) => r.totalGain, filterType: 'numberRange', render: (r) => formatMoney(r.totalGain) },
    { key: 'totalLoss', header: 'Kambiyo Zararı (656)', accessor: (r) => r.totalLoss, filterType: 'numberRange', render: (r) => formatMoney(r.totalLoss) },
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

  const lineColumns: ColumnDef<FxLine>[] = [
    { key: 'scope', header: 'Kapsam', accessor: (l) => scopeLabel(l.scope), filterType: 'text' },
    { key: 'referenceLabel', header: 'Belge', accessor: (l) => l.referenceLabel ?? '', filterType: 'text', render: (l) => (l.referenceLabel ? <span className="doc-number-badge">{l.referenceLabel}</span> : '-') },
    { key: 'partyAccount', header: 'Hesap', accessor: (l) => l.partyAccount, filterType: 'text' },
    { key: 'currency', header: 'Döviz', accessor: (l) => l.currency, filterType: 'text' },
    { key: 'foreignAmount', header: 'Döviz Tutarı', accessor: (l) => l.foreignAmount, filterType: 'numberRange', render: (l) => formatMoney(l.foreignAmount) },
    { key: 'bookedRate', header: 'Defter Kuru', accessor: (l) => l.bookedRate, filterType: 'numberRange' },
    { key: 'valuationRate', header: 'Değerleme Kuru', accessor: (l) => l.valuationRate, filterType: 'numberRange' },
    { key: 'bookedTry', header: 'Defter TL', accessor: (l) => l.bookedTry, filterType: 'numberRange', render: (l) => formatMoney(l.bookedTry) },
    { key: 'valuationTry', header: 'Değerleme TL', accessor: (l) => l.valuationTry, filterType: 'numberRange', render: (l) => formatMoney(l.valuationTry) },
    { key: 'difference', header: 'Fark', accessor: (l) => l.difference, filterType: 'numberRange', render: (l) => <span className={l.isGain ? 'cell-success' : 'cell-danger'}>{formatMoney(l.difference)}</span> },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe Yönetimi', 'İşlemler', 'Dönem Sonu Kur Değerleme']}
        title="Dönem Sonu Kur Değerleme (VUK 280)"
        badge={{ icon: Coins, text: 'Kambiyo 646 / 656' }}
        actions={
          <IfPageAction action="CREATE">
            <button type="button" className="btn btn-primary" onClick={() => { setPreview(null); setOpen(true) }}>
              + Yeni Değerleme
            </button>
          </IfPageAction>
        }
      />

      <DataTable
        rows={runs}
        columns={columns}
        getRowId={(r) => r.id}
        searchPlaceholder="Değerleme ara..."
        storageKey="table_fx_revaluation_runs_v1"
        emptyMessage="Henüz değerleme yapılmadı."
        renderRowActions={(r) =>
          r.status === 'POSTED' ? (
            <button type="button" title="Geri Al (ters kayıt)" onClick={() => reverse(r.id)}>
              <Undo2 size={16} />
            </button>
          ) : null
        }
      />

      {open && (
        <Modal title="Yeni Kur Değerleme" onClose={() => setOpen(false)} wide>
          <div className="report-toolbar">
            <label>
              Değerleme Tarihi
              <DateField value={valuationDate} onChange={(e) => setValuationDate(e.target.value)} />
            </label>
            <button type="button" className="btn btn-secondary" onClick={runPreview} disabled={busy}>
              {busy ? 'Hesaplanıyor…' : 'Açık Dövizli Bakiyeleri Getir'}
            </button>
          </div>

          {preview && (
            <>
              <div className="kpi-grid">
                <div className="kpi-card">
                  <div className="kpi-card-label">Kambiyo Karı (646)</div>
                  <div className="kpi-card-value">{formatMoney(totals.gain)} TL</div>
                </div>
                <div className="kpi-card kpi-card-warning">
                  <div className="kpi-card-label">Kambiyo Zararı (656)</div>
                  <div className="kpi-card-value">{formatMoney(totals.loss)} TL</div>
                </div>
                <div className="kpi-card">
                  <div className="kpi-card-label">Net Etki</div>
                  <div className="kpi-card-value">{formatMoney(totals.net)} TL</div>
                </div>
              </div>
              <DataTable
                rows={preview.lines}
                columns={lineColumns}
                getRowId={(l) => `${l.scope}-${l.referenceId ?? ''}-${l.referenceLabel ?? ''}-${l.partyAccount}-${l.currency}`}
                searchPlaceholder="Kalem ara..."
                emptyMessage="Bu tarihte değerlenecek açık dövizli bakiye yok."
              />
            </>
          )}

          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={() => setOpen(false)}>Vazgeç</button>
            <button type="button" className="btn btn-primary" onClick={createAndPost} disabled={busy || !preview || preview.lines.length === 0}>
              <Zap size={14} /> Değerleme Fişi Oluştur
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}
