import { confirmDialog } from '../../components/ConfirmDialog'
import { useEffect, useState } from 'react'
import { Percent, Zap, Undo2 } from 'lucide-react'
import { apiClient } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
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

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe Yönetimi', 'İşlemler', 'Senet Reeskontu']}
        title="Senet Reeskontu (VUK 281 / 285)"
        badge={{ icon: Percent, text: '657 / 647 · 122 / 322' }}
      />

      <div className="card">
        <div className="report-toolbar">
          <label>
            Değerleme Tarihi
            <DateField value={valuationDate} onChange={(e) => setValuationDate(e.target.value)} />
          </label>
          <label>
            Yıllık Faiz Oranı (%)
            <input
              type="number"
              step="0.01"
              placeholder="Parametre varsayılanı"
              value={rate}
              onChange={(e) => setRate(e.target.value)}
              style={{ width: '10rem' }}
            />
          </label>
          <button type="button" className="btn btn-primary" onClick={runPreview} disabled={busy}>
            {busy ? 'Hesaplanıyor…' : 'Reeskonta Tabi Senetleri Getir'}
          </button>
          {preview && preview.lines.length > 0 && (
            <button type="button" className="btn btn-primary" onClick={createAndPost} disabled={busy}>
              <Zap size={14} /> Reeskont Fişi Oluştur
            </button>
          )}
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

            <div className="report-table-scroll">
              <table className="items-table">
                <thead>
                  <tr>
                    <th>Yön</th>
                    <th>Senet</th>
                    <th style={{ textAlign: 'right' }}>Nominal</th>
                    <th style={{ textAlign: 'right' }}>Vadeye Gün</th>
                    <th style={{ textAlign: 'right' }}>Reeskont Tutarı</th>
                  </tr>
                </thead>
                <tbody>
                  {preview.lines.length === 0 && (
                    <tr>
                      <td colSpan={5} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                        Bu tarihte reeskonta tabi (vadesi ileri) senet yok.
                      </td>
                    </tr>
                  )}
                  {preview.lines.map((l, i) => (
                    <tr key={i}>
                      <td>{l.direction === 'ALINAN' ? 'Alacak Senedi' : 'Borç Senedi'}</td>
                      <td>{l.referenceLabel}</td>
                      <td style={{ textAlign: 'right' }}>{formatMoney(l.nominalAmount)}</td>
                      <td style={{ textAlign: 'right' }}>{l.daysToMaturity}</td>
                      <td style={{ textAlign: 'right' }}>{formatMoney(l.rediscountAmount)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </>
        )}

        <h4 style={{ marginTop: 'var(--space-5)' }}>Geçmiş Reeskont Koşuları</h4>
        <div className="report-table-scroll">
          <table className="items-table">
            <thead>
              <tr>
                <th>Tarih</th>
                <th style={{ textAlign: 'right' }}>Faiz %</th>
                <th style={{ textAlign: 'right' }}>Alacak Sen.</th>
                <th style={{ textAlign: 'right' }}>Borç Sen.</th>
                <th style={{ textAlign: 'center' }}>Durum</th>
                <th className="no-print" style={{ textAlign: 'center' }}>
                  İşlem
                </th>
              </tr>
            </thead>
            <tbody>
              {runs.length === 0 && (
                <tr>
                  <td colSpan={6} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                    Henüz reeskont yapılmadı.
                  </td>
                </tr>
              )}
              {runs.map((r) => (
                <tr key={r.id}>
                  <td>{r.valuationDate}</td>
                  <td style={{ textAlign: 'right' }}>{r.annualRatePct}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(r.totalReceivable)}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(r.totalPayable)}</td>
                  <td style={{ textAlign: 'center' }}>
                    <span
                      className={`status-badge ${
                        r.status === 'POSTED' ? 'status-approved' : r.status === 'REVERSED' ? 'status-rejected' : 'status-pending'
                      }`}
                    >
                      {r.status === 'POSTED' ? 'AKTARILDI' : r.status === 'REVERSED' ? 'GERİ ALINDI' : 'TASLAK'}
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
