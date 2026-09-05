import { useEffect, useMemo, useState } from 'react'
import { Coins, Zap, Undo2 } from 'lucide-react'
import { apiClient } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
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
        showNotification({ type: 'error', title: 'Onizleme Basarisiz', message: e.response?.data?.message ?? 'Kur onizlemesi alinamadi' })
      })
      .finally(() => setBusy(false))
  }

  const createAndPost = async () => {
    if (!window.confirm(`${valuationDate} degerleme fisi olusturulup finansa aktarilsin mi?`)) return
    setBusy(true)
    try {
      const created = await apiClient.post<FxRun>('/api/accounting/fx-revaluation/runs', { valuationDate })
      const posted = await apiClient.post<FxRun>(`/api/accounting/fx-revaluation/runs/${created.data.id}/post`)
      showNotification({
        type: 'success',
        title: 'Degerleme Fisi Olusturuldu',
        message: `Kambiyo Kari ${formatMoney(posted.data.totalGain)} / Zarar ${formatMoney(posted.data.totalLoss)} TL`,
      })
      setPreview(null)
      loadRuns()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Aktarilamadi', message: e.response?.data?.message ?? 'Degerleme fisi olusturulamadi' })
    } finally {
      setBusy(false)
    }
  }

  const reverse = async (runId: number) => {
    if (!window.confirm('Bu degerleme kosusu ters kayitla geri alinsin mi?')) return
    try {
      await apiClient.post(`/api/accounting/fx-revaluation/runs/${runId}/reverse`)
      showNotification({ type: 'success', title: 'Geri Alindi', message: 'Ters degerleme fisi olusturuldu.' })
      loadRuns()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Geri Alinamadi', message: e.response?.data?.message ?? 'Geri alinamadi' })
    }
  }

  const totals = useMemo(() => {
    if (!preview) return { gain: 0, loss: 0, net: 0 }
    return { gain: preview.totalGain, loss: preview.totalLoss, net: preview.totalGain - preview.totalLoss }
  }, [preview])

  return (
    <div>
      <PageHeader
        breadcrumb={['Genel Muhasebe', 'İşlemler', 'Dönem Sonu Kur Değerleme']}
        title="Donem Sonu Kur Degerleme (VUK 280)"
        badge={{ icon: Coins, text: 'Kambiyo 646 / 656' }}
      />

      <div className="card">
        <div className="report-toolbar">
          <label>
            Degerleme Tarihi
            <DateField value={valuationDate} onChange={(e) => setValuationDate(e.target.value)} />
          </label>
          <button type="button" className="btn btn-primary" onClick={runPreview} disabled={busy}>
            {busy ? 'Hesaplaniyor…' : 'Acik Dovizli Bakiyeleri Getir'}
          </button>
          {preview && preview.lines.length > 0 && (
            <button type="button" className="btn btn-primary" onClick={createAndPost} disabled={busy}>
              <Zap size={14} /> Degerleme Fisi Olustur
            </button>
          )}
        </div>

        {preview && (
          <>
            <div className="kpi-grid">
              <div className="kpi-card">
                <div className="kpi-card-label">Kambiyo Kari (646)</div>
                <div className="kpi-card-value">{formatMoney(totals.gain)} TL</div>
              </div>
              <div className="kpi-card kpi-card-warning">
                <div className="kpi-card-label">Kambiyo Zarari (656)</div>
                <div className="kpi-card-value">{formatMoney(totals.loss)} TL</div>
              </div>
              <div className="kpi-card">
                <div className="kpi-card-label">Net Etki</div>
                <div className="kpi-card-value">{formatMoney(totals.net)} TL</div>
              </div>
            </div>

            <div className="report-table-scroll">
              <table className="items-table">
                <thead>
                  <tr>
                    <th>Kapsam</th>
                    <th>Belge</th>
                    <th>Hesap</th>
                    <th>Doviz</th>
                    <th style={{ textAlign: 'right' }}>Doviz Tutari</th>
                    <th style={{ textAlign: 'right' }}>Defter Kuru</th>
                    <th style={{ textAlign: 'right' }}>Degerleme Kuru</th>
                    <th style={{ textAlign: 'right' }}>Defter TL</th>
                    <th style={{ textAlign: 'right' }}>Degerleme TL</th>
                    <th style={{ textAlign: 'right' }}>Fark</th>
                  </tr>
                </thead>
                <tbody>
                  {preview.lines.length === 0 && (
                    <tr>
                      <td colSpan={10} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                        Bu tarihte degerlenecek acik dovizli bakiye yok.
                      </td>
                    </tr>
                  )}
                  {preview.lines.map((l, i) => (
                    <tr key={i}>
                      <td>
                        {l.scope === 'AR'
                          ? 'Alacak (120)'
                          : l.scope === 'AP'
                            ? 'Borc (320)'
                            : l.scope === 'CASH_BANK'
                              ? 'Kasa/Banka'
                              : l.scope === 'CHECK_NOTE'
                                ? 'Cek/Senet'
                                : l.scope}
                      </td>
                      <td>{l.referenceLabel}</td>
                      <td>{l.partyAccount}</td>
                      <td>{l.currency}</td>
                      <td style={{ textAlign: 'right' }}>{formatMoney(l.foreignAmount)}</td>
                      <td style={{ textAlign: 'right' }}>{l.bookedRate}</td>
                      <td style={{ textAlign: 'right' }}>{l.valuationRate}</td>
                      <td style={{ textAlign: 'right' }}>{formatMoney(l.bookedTry)}</td>
                      <td style={{ textAlign: 'right' }}>{formatMoney(l.valuationTry)}</td>
                      <td style={{ textAlign: 'right' }} className={l.isGain ? 'cell-success' : 'cell-danger'}>
                        {formatMoney(l.difference)}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </>
        )}

        <h4 style={{ marginTop: 'var(--space-5)' }}>Gecmis Degerleme Kosulari</h4>
        <div className="report-table-scroll">
          <table className="items-table">
            <thead>
              <tr>
                <th>Tarih</th>
                <th style={{ textAlign: 'right' }}>Kambiyo Kari</th>
                <th style={{ textAlign: 'right' }}>Kambiyo Zarari</th>
                <th style={{ textAlign: 'center' }}>Durum</th>
                <th className="no-print" style={{ textAlign: 'center' }}>
                  Islem
                </th>
              </tr>
            </thead>
            <tbody>
              {runs.length === 0 && (
                <tr>
                  <td colSpan={5} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                    Henuz degerleme yapilmadi.
                  </td>
                </tr>
              )}
              {runs.map((r) => (
                <tr key={r.id}>
                  <td>{r.valuationDate}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(r.totalGain)}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(r.totalLoss)}</td>
                  <td style={{ textAlign: 'center' }}>
                    <span
                      className={`status-badge ${
                        r.status === 'POSTED' ? 'status-approved' : r.status === 'REVERSED' ? 'status-rejected' : 'status-pending'
                      }`}
                    >
                      {r.status === 'POSTED' ? 'AKTARILDI' : r.status === 'REVERSED' ? 'GERI ALINDI' : 'TASLAK'}
                    </span>
                  </td>
                  <td className="no-print" style={{ textAlign: 'center' }}>
                    {r.status === 'POSTED' && (
                      <button type="button" className="btn btn-secondary" onClick={() => reverse(r.id)}>
                        <Undo2 size={14} /> Geri Al
                      </button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  )
}
