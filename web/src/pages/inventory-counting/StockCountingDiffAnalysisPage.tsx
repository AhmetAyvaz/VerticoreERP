import { confirmDialog } from '../../components/ConfirmDialog'
import { AlertOctagon, CheckCircle2, ChevronDown, ChevronRight, ClipboardCheck, Hourglass, TrendingDown, TrendingUp, Users, Zap } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import { useNotification } from '../../layout/NotificationContext'
import type { StockCounting, StockCountingLine, StockCountingParticipantItem } from '../../api/types'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { SummaryToggleButton } from '../../components/SummaryToggleButton'
import { formatMoney } from '../../utils/reportExport'
import { UnitText } from '../../hooks/useUnitLabel'

type LineStatus = 'EKSIK' | 'FAZLA' | 'ESIT'

function diffOf(line: StockCountingLine): number {
  return line.countedQuantity - (line.systemQuantity ?? 0)
}

function statusOf(diff: number): LineStatus {
  if (diff < 0) return 'EKSIK'
  if (diff > 0) return 'FAZLA'
  return 'ESIT'
}

const STATUS_LABELS: Record<LineStatus, string> = { EKSIK: '🚨 Eksik', FAZLA: '🟢 Fazla', ESIT: '✅ Eşit' }
const STATUS_BADGE: Record<LineStatus, string> = { EKSIK: 'status-cancelled', FAZLA: 'status-approved', ESIT: 'status-default' }

/**
 * bkz. "ÇOKLU PERSONEL DESTEKLİ STOK SAYIM MODÜLÜ" master prompt bölüm 3 (Sayfa 3 - Sayım Fark
 * ve Onay Ekranı, `/inventory/counting/diff-analysis/:id` - [Sidebar'da Gizli]). Rota artık
 * `:id` alır (madde 87'nin "en son COMPLETED sayım" varsayımı kaldırıldı) - liste ekranından
 * (`ONAY_BEKLIYOR`/`TAMAMLANDI` durumundaki fişler için) "📊 Fark & Analiz" butonuyla açılır.
 *
 * <p>"Sayım modu ne olursa olsun bu ekranda... karşılaştırılır" - backend zaten HER ZAMAN
 * dondurulmuş sistem stoğunu döner (bkz. StockCountingService#resolveSystemQuantities), bu
 * sayfa Kör/Açık ayrımını HİÇ dikkate almaz.
 */
export function StockCountingDiffAnalysisPage() {
  const [summaryCollapsed, setSummaryCollapsed] = useState(true)
  const { id: idParam } = useParams()
  const id = Number(idParam)
  const navigate = useNavigate()
  const [counting, setCounting] = useState<StockCounting | null>(null)
  const { showNotification } = useNotification()
  const [saving, setSaving] = useState(false)
  const [showApproveModal, setShowApproveModal] = useState(false)
  const [expandedUsers, setExpandedUsers] = useState<Set<string>>(new Set())

  const load = () => {
    apiClient.get<StockCounting>(`/api/inventory/counting/${id}`).then((res) => setCounting(res.data))
  }

  useEffect(load, [id])

  const approve = async () => {
    if (!counting) return
    setSaving(true)
    try {
      await apiClient.post(`/api/inventory/counting/${counting.id}/approve`)
      showNotification({
        type: 'success',
        title: 'Sayım Analiz Edildi',
        message: 'Farklar için TASLAK stok fişleri oluşturuldu. Stok Fişleri Konsolundan onaylayarak kesinleştirin.',
      })
      setShowApproveModal(false)
      navigate('/inventory/vouchers')
    } catch (err) {
      const message = (err as { response?: { data?: { message?: string } } })?.response?.data?.message
      showNotification({ type: 'error', title: 'Sayım Onaylanamadı', message: message ?? 'Sayım onaylanamadı' })
      setShowApproveModal(false)
    } finally {
      setSaving(false)
    }
  }

  const cancel = async () => {
    if (!counting) return
    if (!await confirmDialog('Bu sayım iptal edilsin mi?')) return
    await apiClient.post(`/api/inventory/counting/${counting.id}/cancel`)
    navigate('/inventory/counting/list')
  }

  const toggleUser = (userName: string) => {
    setExpandedUsers((prev) => {
      const next = new Set(prev)
      if (next.has(userName)) next.delete(userName)
      else next.add(userName)
      return next
    })
  }

  if (!counting) {
    return <p className="form-hint">Yükleniyor...</p>
  }

  const lines = counting.lines
  const totalCounted = lines.length
  const matchedCount = lines.filter((l) => diffOf(l) === 0).length
  const deficitAmount = lines.filter((l) => diffOf(l) < 0).reduce((sum, l) => sum + diffOf(l) * (l.unitCost ?? 0), 0)
  const excessAmount = lines.filter((l) => diffOf(l) > 0).reduce((sum, l) => sum + diffOf(l) * (l.unitCost ?? 0), 0)

  const breakdownByUser = new Map<string, StockCountingParticipantItem[]>()
  for (const item of counting.participantBreakdown) {
    const list = breakdownByUser.get(item.userName) ?? []
    list.push(item)
    breakdownByUser.set(item.userName, list)
  }

  const canApprove = counting.status === 'ONAY_BEKLIYOR'

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yönetimi', 'İşlemler', 'Sayım Fark ve Onay']}
        title={`Sayım Fark ve Onay Ekrani (${counting.countingNumber})`}
        badge={{ icon: ClipboardCheck, text: `${counting.warehouseName ?? ''} - ${counting.status === 'ONAY_BEKLIYOR' ? 'Onay Bekliyor' : counting.status === 'TAMAMLANDI' ? 'Tamamlandı' : counting.status}` }}
        actions={<SummaryToggleButton collapsed={summaryCollapsed} onToggle={() => setSummaryCollapsed((v) => !v)} />}
      />

      {!summaryCollapsed && (
      <div className="kpi-grid">
        <div className="kpi-card">
          <div className="kpi-card-label">
            <span className="kpi-card-icon kpi-card-icon-blue">
              <Hourglass size={18} />
            </span>
            Toplam Sayılan Kalem
          </div>
          <div className="kpi-card-value">{totalCounted}</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-card-label">
            <span className="kpi-card-icon kpi-card-icon-green">
              <CheckCircle2 size={18} />
            </span>
            Eşleşen Kalem
          </div>
          <div className="kpi-card-value">{matchedCount}</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-card-label">
            <span className="kpi-card-icon kpi-card-icon-red">
              <TrendingDown size={18} />
            </span>
            Eksik Tutarı
          </div>
          <div className="kpi-card-value">{formatMoney(deficitAmount)} TRY</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-card-label">
            <span className="kpi-card-icon kpi-card-icon-orange">
              <TrendingUp size={18} />
            </span>
            Fazla Tutarı
          </div>
          <div className="kpi-card-value">{formatMoney(excessAmount)} TRY</div>
        </div>
      </div>
      )}

      <div className="report-table-scroll">
        <table className="items-table">
          <thead>
            <tr>
              <th>Stok Kodu</th>
              <th>Ürün Adı</th>
              <th style={{ textAlign: 'right' }}>Sistem</th>
              <th style={{ textAlign: 'right' }}>Sayılan</th>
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
                  Kayıt bulunamadı.
                </td>
              </tr>
            )}
            {lines.map((line) => {
              const diff = diffOf(line)
              const status = statusOf(diff)
              const totalDiff = diff * (line.unitCost ?? 0)
              return (
                <tr key={line.productId}>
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

      {/* bkz. GÖREV bölüm 3 "Personel Detayı" - hangi personelin hangi üründen kaç adet
          saydığı, kullanıcı bazlı akordiyon. */}
      <h3 style={{ display: 'flex', alignItems: 'center', gap: '0.4rem', marginTop: 'var(--space-5)' }}>
        <Users size={18} /> Personel Detayı
      </h3>
      <div className="card">
        {breakdownByUser.size === 0 && <p className="form-hint">Personel bazlı kirim bulunamadı.</p>}
        {[...breakdownByUser.entries()].map(([userName, items]) => {
          const isOpen = expandedUsers.has(userName)
          const userTotal = items.reduce((sum, it) => sum + it.quantity, 0)
          return (
            <div key={userName} style={{ borderBottom: '1px solid var(--color-border)' }}>
              <button
                type="button"
                onClick={() => toggleUser(userName)}
                style={{
                  width: '100%',
                  display: 'flex',
                  alignItems: 'center',
                  gap: '0.4rem',
                  padding: '0.6rem 0',
                  background: 'none',
                  border: 'none',
                  cursor: 'pointer',
                  textAlign: 'left',
                  fontWeight: 600,
                }}
              >
                {isOpen ? <ChevronDown size={16} /> : <ChevronRight size={16} />}
                {userName} <span className="form-hint">({items.length} kalem / {userTotal} parca)</span>
              </button>
              {isOpen && (
                <table className="items-table" style={{ marginBottom: '0.75rem' }}>
                  <thead>
                    <tr>
                      <th>Stok Kodu</th>
                      <th>Ürün Adı</th>
                      <th style={{ textAlign: 'center' }}>Birim</th>
                      <th style={{ textAlign: 'right' }}>Sayılan Miktar</th>
                    </tr>
                  </thead>
                  <tbody>
                    {items.map((it) => (
                      <tr key={it.productId}>
                        <td>{it.stockCode}</td>
                        <td>{it.productName}</td>
                        <td style={{ textAlign: 'center' }}><UnitText code={it.unit} fallback="ADET" /></td>
                        <td style={{ textAlign: 'right' }}>{it.quantity}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              )}
            </div>
          )
        })}
      </div>

      {canApprove && (
        <div className="card" style={{ marginTop: 'var(--space-4)', background: '#fffbeb', borderColor: '#fcd34d' }}>
          <p style={{ margin: 0, display: 'flex', alignItems: 'center', gap: '0.4rem' }}>
            <AlertOctagon size={16} /> Analiz edildiginde eksikler icin &quot;Fire/Zayi (Sayim Eksigi)&quot;, fazlalar icin
            &quot;Stok Giris (Sayim Fazlasi)&quot; TASLAK stok fisleri olusturulur; stok/muhasebe duzeltmesi
            Stok Fisleri Konsolundan &quot;Onayla&quot; ile kesinlesir.
          </p>
        </div>
      )}

      {canApprove && (
        <div className="card-actions" style={{ marginTop: 'var(--space-4)' }}>
          <button type="button" className="btn btn-secondary" onClick={cancel}>
            ❌ Sayımı İptal Et
          </button>
          <button type="button" className="btn btn-primary" onClick={() => setShowApproveModal(true)}>
            <Zap size={14} /> Sayımı Bitir ve Fişe Aktar
          </button>
        </div>
      )}

      {showApproveModal && (
        <Modal title="Sayımı Bitir ve Fişe Aktar" onClose={() => setShowApproveModal(false)}>
          <p>Sayım TAMAMLANDI olarak isaretlenecek ve farklar için TASLAK stok fişleri
            oluşturulacak. Stok seviyeleri yalnızca Stok Fişleri Konsolundan onaylandiginda degisir.</p>
          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={() => setShowApproveModal(false)}>
              Vazgeç
            </button>
            <button type="button" className="btn btn-primary" onClick={approve} disabled={saving}>
              Evet, Fişe Aktar
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}
