import { AlertOctagon, CheckCircle2, ClipboardCheck, Hourglass, TrendingDown, TrendingUp, Zap } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { StockCounting, StockCountingLine } from '../../api/types'
import { PageHeader } from '../../components/PageHeader'
import { formatMoney } from '../../utils/reportExport'

type LineStatus = 'EKSIK' | 'FAZLA' | 'ESIT'

function diffOf(line: StockCountingLine): number {
  return line.countedQuantity - (line.systemQuantity ?? 0)
}

function statusOf(diff: number): LineStatus {
  if (diff < 0) return 'EKSIK'
  if (diff > 0) return 'FAZLA'
  return 'ESIT'
}

const STATUS_LABELS: Record<LineStatus, string> = { EKSIK: '🚨 Eksik', FAZLA: '🟢 Fazla', ESIT: '✅ Esit' }
const STATUS_BADGE: Record<LineStatus, string> = { EKSIK: 'status-cancelled', FAZLA: 'status-approved', ESIT: 'status-default' }

/**
 * bkz. "BARKODLU STOK SAYIM VE FARK ONAY EKRANLARI" master prompt - Sayfa 2 (Management &
 * Approval, /inventory/counting/diff-analysis - Sayfa 1'deki AYNI `/stock/...` -&gt;
 * `/inventory/...` uyarlama gerekçesi). Rota BİLİNÇLİ olarak id İÇERMEZ - "onay bekleyen sayım"
 * backend'de şirket başına en son COMPLETED kayıt olarak çözülür (bkz.
 * StockCountingService#getPendingApproval).
 *
 * <p>bkz. GÖREV "Otomatik Düzeltme Motoru" - `[⚡ ONAYLA VE GÜNCELLE]` backend'de {@code
 * StockCountingService#approve}yi tetikler (Fark&lt;0 -&gt; "Sayım Fire/Eksiği Fişi", Fark&gt;0
 * -&gt; "Sayım Fazlası Fişi", Fark==0 -&gt; hiçbir işlem) - bu sayfa YALNIZCA hesaplanan
 * farkları GÖSTERİR, hiçbir stok hesaplaması istemci tarafında YAPILMAZ (Sistem/Sayılan/Fark
 * TAMAMEN backend'den gelir).
 */
export function StockCountingDiffAnalysisPage() {
  const navigate = useNavigate()
  const [counting, setCounting] = useState<StockCounting | null | undefined>(undefined)
  const [error, setError] = useState('')
  const [saving, setSaving] = useState(false)

  const load = () => {
    apiClient
      .get<StockCounting>('/api/inventory/counting/pending-approval')
      .then((res) => setCounting(res.data))
      .catch((err) => {
        // bkz. StockCountingController#pendingApproval - onay bekleyen sayim yoksa backend
        // 404 doner (belirsiz bos govde yerine).
        if (err.response?.status === 404) {
          setCounting(null)
          return
        }
        throw err
      })
  }

  useEffect(load, [])

  const approve = async () => {
    if (!counting) return
    if (!window.confirm('Farklar onaylanip stok seviyeleri guncellensin mi? Bu islem geri alinamaz.')) return
    setSaving(true)
    setError('')
    try {
      await apiClient.post(`/api/inventory/counting/${counting.id}/approve`)
      navigate('/inventory/products')
    } catch (err) {
      const message = (err as { response?: { data?: { message?: string } } })?.response?.data?.message
      setError(message ?? 'Sayim onaylanamadi')
    } finally {
      setSaving(false)
    }
  }

  const cancel = async () => {
    if (!counting) return
    if (!window.confirm('Bu sayim iptal edilsin mi?')) return
    await apiClient.post(`/api/inventory/counting/${counting.id}/cancel`)
    navigate('/inventory/products')
  }

  if (counting === undefined) {
    return <p className="form-hint">Yukleniyor...</p>
  }

  if (counting === null) {
    return (
      <div>
        <PageHeader breadcrumb={['Stok Yonetimi', 'Islemler', 'Sayim Fark ve Onay']} title="Sayim Fark ve Onay Ekrani" badge={{ icon: ClipboardCheck, text: 'Onay Bekleyen' }} />
        <div className="card">
          <p className="form-hint">Onay bekleyen tamamlanmis bir sayim bulunamadi. Once Barkodlu Stok Sayim ekranindan bir sayim tamamlayin.</p>
        </div>
      </div>
    )
  }

  const lines = counting.lines
  const totalCounted = lines.length
  const matchedCount = lines.filter((l) => diffOf(l) === 0).length
  const deficitAmount = lines.filter((l) => diffOf(l) < 0).reduce((sum, l) => sum + diffOf(l) * (l.unitCost ?? 0), 0)
  const excessAmount = lines.filter((l) => diffOf(l) > 0).reduce((sum, l) => sum + diffOf(l) * (l.unitCost ?? 0), 0)

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yonetimi', 'Islemler', 'Sayim Fark ve Onay']}
        title={`Sayim Fark ve Onay Ekrani (${counting.countingNumber})`}
        badge={{ icon: ClipboardCheck, text: `${counting.warehouseName ?? ''} - ${counting.responsibleName ?? '-'}` }}
      />
      {error && <p className="form-error">{error}</p>}

      <div className="kpi-grid">
        <div className="kpi-card">
          <div className="kpi-card-label">
            <span className="kpi-card-icon kpi-card-icon-blue">
              <Hourglass size={18} />
            </span>
            Toplam Sayilan Kalem
          </div>
          <div className="kpi-card-value">{totalCounted}</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-card-label">
            <span className="kpi-card-icon kpi-card-icon-green">
              <CheckCircle2 size={18} />
            </span>
            Eslesen Kalem
          </div>
          <div className="kpi-card-value">{matchedCount}</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-card-label">
            <span className="kpi-card-icon kpi-card-icon-red">
              <TrendingDown size={18} />
            </span>
            Eksik Tutari
          </div>
          <div className="kpi-card-value">{formatMoney(deficitAmount)} TRY</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-card-label">
            <span className="kpi-card-icon kpi-card-icon-orange">
              <TrendingUp size={18} />
            </span>
            Fazla Tutari
          </div>
          <div className="kpi-card-value">{formatMoney(excessAmount)} TRY</div>
        </div>
      </div>

      <div className="report-table-scroll">
        <table className="items-table">
          <thead>
            <tr>
              <th>Stok Kodu</th>
              <th>Urun Adi</th>
              <th style={{ textAlign: 'right' }}>Sistem</th>
              <th style={{ textAlign: 'right' }}>Sayilan</th>
              <th style={{ textAlign: 'right' }}>Fark</th>
              <th style={{ textAlign: 'right' }}>Birim Fiyat</th>
              <th style={{ textAlign: 'right' }}>Toplam Fark</th>
              <th style={{ textAlign: 'center' }}>Durum</th>
            </tr>
          </thead>
          <tbody>
            {lines.length === 0 && (
              <tr>
                <td colSpan={8} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                  Kayit bulunamadi.
                </td>
              </tr>
            )}
            {lines.map((line) => {
              const diff = diffOf(line)
              const status = statusOf(diff)
              const totalDiff = diff * (line.unitCost ?? 0)
              return (
                <tr key={line.id}>
                  <td>{line.stockCode}</td>
                  <td>{line.productName}</td>
                  <td style={{ textAlign: 'right' }}>{line.systemQuantity ?? 0}</td>
                  <td style={{ textAlign: 'right' }}>{line.countedQuantity}</td>
                  <td style={{ textAlign: 'right' }} className={diff < 0 ? 'cell-danger' : undefined}>
                    {diff > 0 ? `+${diff}` : diff}
                  </td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(line.unitCost)} TRY</td>
                  <td style={{ textAlign: 'right' }} className={totalDiff < 0 ? 'cell-danger' : undefined}>
                    {totalDiff > 0 ? `+${formatMoney(totalDiff)}` : formatMoney(totalDiff)} TRY
                  </td>
                  <td style={{ textAlign: 'center' }}>
                    <span className={`status-badge ${STATUS_BADGE[status]}`}>{STATUS_LABELS[status]}</span>
                  </td>
                </tr>
              )
            })}
          </tbody>
        </table>
      </div>

      <div className="card" style={{ marginTop: 'var(--space-4)', background: '#fffbeb', borderColor: '#fcd34d' }}>
        <p style={{ margin: 0, display: 'flex', alignItems: 'center', gap: '0.4rem' }}>
          <AlertOctagon size={16} /> Onaylandiginda eksikler icin &quot;Sayim Fire/Eksigi Fisi&quot;, fazlalar icin &quot;Sayim Fazlasi Fisi&quot; otomatik kesilecektir.
        </p>
      </div>

      <div className="card-actions" style={{ marginTop: 'var(--space-4)' }}>
        <button type="button" className="btn btn-secondary" onClick={cancel}>
          ❌ Sayimi Iptal Et
        </button>
        <button type="button" className="btn btn-primary" onClick={approve} disabled={saving}>
          <Zap size={14} /> Onayla ve Guncelle
        </button>
      </div>
    </div>
  )
}
