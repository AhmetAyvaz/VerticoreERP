import { useEffect, useMemo, useState } from 'react'
import { AlertTriangle, CreditCard, LayoutDashboard, Moon, Printer, ReceiptText, Store, Wallet } from 'lucide-react'
import { apiClient } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { IfPageAction } from '../../components/PermissionGuard'
import { SummaryToggleButton } from '../../components/SummaryToggleButton'
import { formatMoney } from '../../utils/reportExport'
import type { PosReceipt } from '../../api/types'
import { PosReceiptsPage } from './PosReceiptsPage'
import { PosShiftPage } from './PosShiftPage'
import { OkcPage } from './OkcPage'

interface Register { id: number; code: string; name: string; isActive: boolean; openShiftId?: number }
interface Shift { id: number; status: 'OPEN' | 'CLOSED'; difference?: number; expectedCash?: number; openingFloat: number; cardTotal: number }

const money = (n: number) => `${formatMoney(n)} TL`
const isToday = (s?: string) => !!s && s.slice(0, 10) === new Date().toISOString().slice(0, 10)

type Tab = 'hot' | 'shifts' | 'okc'

/**
 * bkz. PROGRESS madde 136 MODÜL 1 - POS Operasyon & Kasa Yönetimi Konsolu. Eski 3 ayrı sayfa
 * (Sıcak Satış Fişleri + Vardiya/Z-Raporu + ÖKC Mutabakatı) 3 canlı KPI widget + 3 sekmeli tek
 * ekranda birleştirildi. Alt-bileşenler mevcut sayfaların `embedded` modudur (kod silinmedi).
 */
export function PosOperationsConsolePage() {
  const [tab, setTab] = useState<Tab>('hot')
  const [summaryCollapsed, setSummaryCollapsed] = useState(true)
  const [dayEndSignal, setDayEndSignal] = useState(0)
  const [receipts, setReceipts] = useState<PosReceipt[]>([])
  const [registers, setRegisters] = useState<Register[]>([])
  const [shifts, setShifts] = useState<Shift[]>([])

  useEffect(() => {
    apiClient.get<PosReceipt[]>('/api/sales/pos-receipts').then((r) => setReceipts(r.data))
    apiClient.get<Register[]>('/api/pos/registers').then((r) => setRegisters(r.data))
    apiClient.get<Shift[]>('/api/pos/shifts').then((r) => setShifts(r.data))
  }, [])

  const kpi = useMemo(() => {
    const todaySold = receipts.filter((r) => r.status === 'SATILDI' && isToday(r.saleDatetime))
    const openShifts = shifts.filter((s) => s.status === 'OPEN')
    return {
      revenue: todaySold.reduce((s, r) => s + (r.grandTotal ?? 0), 0),
      receiptCount: todaySold.length,
      openRegisters: registers.filter((r) => r.openShiftId).length,
      cash: todaySold.reduce((s, r) => s + (r.cashAmount ?? 0), 0),
      card: todaySold.reduce((s, r) => s + (r.cardAmount ?? 0), 0),
      meal: 0,
      countingDiff: openShifts.reduce((s, sh) => s + (sh.difference ?? 0), 0),
      pending: receipts.filter((r) => r.status === 'SATILDI' && r.invoiceStatus === 'FATURALANMADI' && !r.corporateEinvoice).length,
      invoiced: receipts.filter((r) => r.invoiceStatus === 'FATURALANDI' && !r.corporateEinvoice).length,
      directEinvoice: receipts.filter((r) => r.corporateEinvoice).length,
    }
  }, [receipts, registers, shifts])

  return (
    <div>
      <PageHeader
        breadcrumb={['Satış Yönetimi', 'İşlemler', 'POS Operasyon & Kasa Yönetimi']}
        title="POS Operasyon & Kasa Yönetimi"
        badge={{ icon: LayoutDashboard, text: `${kpi.openRegisters} açık kasa` }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <SummaryToggleButton collapsed={summaryCollapsed} onToggle={() => setSummaryCollapsed((v) => !v)} />
            <IfPageAction action="CREATE">
              <button type="button" className="btn btn-primary" onClick={() => { setTab('hot'); setDayEndSignal((n) => n + 1) }}>
                <Moon size={14} /> Gün Sonu Yap ve Faturalandır
              </button>
            </IfPageAction>
          </div>
        }
      />

      {!summaryCollapsed && (
      <div className="kpi-grid">
        {/* Widget 1 — Canlı Satış & Hacim */}
        <div className="kpi-card">
          <div className="kpi-card-label"><span className="kpi-card-icon kpi-card-icon-blue"><ReceiptText size={18} /></span> Canlı Satış & Hacim</div>
          <div className="kpi-card-value">{money(kpi.revenue)}</div>
          <div className="kpi-card-sub">{kpi.receiptCount} fiş · {kpi.openRegisters} açık kasa</div>
        </div>
        {/* Widget 2 — Kasa & Tahsilat Dağılımı */}
        <div className="kpi-card">
          <div className="kpi-card-label"><span className="kpi-card-icon kpi-card-icon-green"><Wallet size={18} /></span> Kasa & Tahsilat Dağılımı</div>
          <div className="kpi-card-value" style={{ fontSize: '1rem' }}>
            Nakit {money(kpi.cash)} · Kart {money(kpi.card)}
          </div>
          <div className="kpi-card-sub">
            Anlık Kasa Farkı:{' '}
            <span className={kpi.countingDiff === 0 ? '' : kpi.countingDiff > 0 ? 'text-success' : 'text-danger'}>
              {kpi.countingDiff > 0 ? `+${money(kpi.countingDiff)} (fazla)` : kpi.countingDiff < 0 ? `${money(kpi.countingDiff)} (açık)` : 'Denk'}
            </span>
          </div>
        </div>
        {/* Widget 3 — Faturalaşma & GİB Durumu */}
        <div className="kpi-card">
          <div className="kpi-card-label">
            <span className={`kpi-card-icon ${kpi.pending > 0 ? 'kpi-card-icon-orange' : 'kpi-card-icon-purple'}`}>
              {kpi.pending > 0 ? <AlertTriangle size={18} /> : <CreditCard size={18} />}
            </span>
            Faturalaşma & GİB Durumu
          </div>
          <div className="kpi-card-value" style={{ fontSize: '1rem' }}>
            <span className={kpi.pending > 0 ? 'text-danger' : ''}>{kpi.pending} bekleyen</span> · {kpi.invoiced} faturalaşan · {kpi.directEinvoice} münferit e-Fatura
          </div>
        </div>
      </div>
      )}

      <div className="pill-tabs" style={{ marginBottom: 'var(--space-4)' }}>
          <button type="button" className={`pill-tab${tab === 'hot' ? ' pill-tab-active' : ''}`} onClick={() => setTab('hot')}>
            <ReceiptText size={14} /> Sıcak Satış & Fiş İcmali
          </button>
          <button type="button" className={`pill-tab${tab === 'shifts' ? ' pill-tab-active' : ''}`} onClick={() => setTab('shifts')}>
            <Store size={14} /> Vardiya & Çoklu Kasa
          </button>
          <button type="button" className={`pill-tab${tab === 'okc' ? ' pill-tab-active' : ''}`} onClick={() => setTab('okc')}>
            <Printer size={14} /> ÖKC & Yazarkasa Mutabakatı
          </button>
      </div>

      {tab === 'hot' && <PosReceiptsPage embedded dayEndSignal={dayEndSignal} />}
      {tab === 'shifts' && <PosShiftPage embedded />}
      {tab === 'okc' && <OkcPage embedded />}
    </div>
  )
}
