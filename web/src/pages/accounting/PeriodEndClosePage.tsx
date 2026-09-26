import { confirmDialog } from '../../components/ConfirmDialog'
import { useEffect, useMemo, useState } from 'react'
import { CalendarCheck, Undo2, Zap } from 'lucide-react'
import { apiClient } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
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

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe Yönetimi', 'İşlemler', 'Dönem Sonu Kapatma (7/A → 7/B)']}
        title="Dönem Sonu Kapatma (7/A → 7/B)"
        badge={{ icon: CalendarCheck, text: '632 / 771 / 690' }}
      />

      <div className="card">
        <div className="report-toolbar">
          <label>Yıl<input type="number" value={year} onChange={(e) => setYear(Number(e.target.value))} style={{ width: '90px' }} /></label>
          <label>Ay<input type="number" min={1} max={12} value={month} onChange={(e) => setMonth(Number(e.target.value))} style={{ width: '70px' }} /></label>
          <button type="button" className="btn btn-secondary" onClick={loadPreview}>7/A Gider Bakiyelerini Getir</button>
          <button type="button" className="btn btn-primary" onClick={() => act('reflect', 'Gider Yansıtma (7/A → 632)')}>
            <Zap size={14} /> Yansıtma Fişi
          </button>
          <button type="button" className="btn btn-primary" onClick={() => act('transfer-result', 'Sonuç Aktarımı (→ 690)')}>
            <Zap size={14} /> Sonuç Aktarım Fişi
          </button>
        </div>

        {preview && (
          <div className="report-table-scroll">
            <table className="items-table">
              <thead>
                <tr><th>Hesap</th><th style={{ textAlign: 'right' }}>Dönem Borç Bakiyesi</th></tr>
              </thead>
              <tbody>
                {previewRows.length === 0 && (
                  <tr><td colSpan={2} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Bu dönemde yansıtılacak 7/A gider bakiyesi yok.</td></tr>
                )}
                {previewRows.map(([acc, amt]) => (
                  <tr key={acc}><td>{acc}</td><td style={{ textAlign: 'right' }}>{formatMoney(amt)}</td></tr>
                ))}
                {previewRows.length > 0 && (
                  <tr><td><strong>TOPLAM</strong></td><td style={{ textAlign: 'right' }}><strong>{formatMoney(preview.total)}</strong></td></tr>
                )}
              </tbody>
            </table>
          </div>
        )}

        <h4 style={{ marginTop: 'var(--space-5)' }}>Geçmiş Kapanış Koşuları</h4>
        <div className="report-table-scroll">
          <table className="items-table">
            <thead>
              <tr>
                <th>Dönem</th><th>Tür</th><th style={{ textAlign: 'right' }}>Tutar</th>
                <th style={{ textAlign: 'center' }}>Durum</th><th style={{ textAlign: 'center' }}>Yevmiye</th><th className="no-print"></th>
              </tr>
            </thead>
            <tbody>
              {runs.length === 0 && (
                <tr><td colSpan={6} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Henüz kapanış koşusu yok.</td></tr>
              )}
              {runs.map((r) => (
                <tr key={r.id}>
                  <td>{r.periodYear}-{String(r.periodMonth).padStart(2, '0')}</td>
                  <td>{r.kind === 'REFLECTION' ? 'Gider Yansıtma' : 'Sonuç Aktarımı'}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(r.totalAmount)}</td>
                  <td style={{ textAlign: 'center' }}>
                    <span className={`status-badge ${r.status === 'POSTED' ? 'status-approved' : 'status-rejected'}`}>{r.status === 'POSTED' ? 'AKTİF' : 'GERİ ALINDI'}</span>
                  </td>
                  <td style={{ textAlign: 'center' }}>#{r.journalEntryId}</td>
                  <td className="no-print">
                    {r.status === 'POSTED' && (
                      <button type="button" className="btn btn-secondary btn-sm" onClick={() => reverse(r.id)}>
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
