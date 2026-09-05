import { FileSpreadsheet, Lock, Printer, Receipt } from 'lucide-react'
import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type {
  PosReceiptRow,
  PosReconciliationRow,
  PosSalesAnalysisResponse,
  PosTerminalOption,
  StoreOption,
  UserLookupOption,
} from '../../api/types'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { todayLocalDate } from '../../utils/date'
import { exportRowsAsCsv, formatMoney } from '../../utils/reportExport'
import { DateField } from '../../components/DateField'

type ViewTab = 'A' | 'B' | 'C'
const PAYMENT_TYPE_LABELS: Record<string, string> = {
  NAKIT: 'Nakit',
  KREDI_KARTI: 'Kredi Kartı',
  YEMEK_KARTI: 'Yemek Kartı',
  HEDIYE_CEKI: 'Hediye Çeki',
  HAVALE: 'Havale',
}

/**
 * bkz. PROGRESS.md madde 69 - GÖREV "Rapor 3: Sıcak Satış ve POS Kasa Raporu"
 * (/reports/pos-sales-analysis). "Gece Vardiyası Guard" ve Görünüm B'nin vardiya
 * penceresinden bağımsız (tam takvim günü) çalışması için bkz. PosSalesAnalysisService
 * (backend) sınıf yorumu.
 */
export function PosSalesAnalysisPage() {
  const [businessDate, setBusinessDate] = useState(() => todayLocalDate())
  const [startTime, setStartTime] = useState('00:00')
  const [endTime, setEndTime] = useState('23:59')
  const [stores, setStores] = useState<StoreOption[]>([])
  const [terminals, setTerminals] = useState<PosTerminalOption[]>([])
  const [cashiers, setCashiers] = useState<UserLookupOption[]>([])
  const [storeId, setStoreId] = useState('')
  const [posTerminalId, setPosTerminalId] = useState('')
  const [paymentType, setPaymentType] = useState('')
  const [cashierUserId, setCashierUserId] = useState('')
  const [data, setData] = useState<PosSalesAnalysisResponse | null>(null)
  const [loading, setLoading] = useState(false)
  const [tab, setTab] = useState<ViewTab>('A')
  const [countedInputs, setCountedInputs] = useState<Record<number, string>>({})
  const [receiptsFor, setReceiptsFor] = useState<{ terminalId: number; terminalName: string | null } | null>(null)
  const [receipts, setReceipts] = useState<PosReceiptRow[]>([])

  useEffect(() => {
    apiClient.get<StoreOption[]>('/api/reports/pos-sales-analysis/stores').then((res) => setStores(res.data))
    apiClient.get<UserLookupOption[]>('/api/reports/pos-sales-analysis/cashiers').then((res) => setCashiers(res.data))
  }, [])

  useEffect(() => {
    apiClient
      .get<PosTerminalOption[]>('/api/reports/pos-sales-analysis/terminals', {
        params: { storeId: storeId || undefined },
      })
      .then((res) => setTerminals(res.data))
  }, [storeId])

  const load = () => {
    setLoading(true)
    apiClient
      .get<PosSalesAnalysisResponse>('/api/reports/pos-sales-analysis', {
        params: {
          businessDate,
          startTime,
          endTime,
          storeId: storeId || undefined,
          posTerminalId: posTerminalId || undefined,
          paymentType: paymentType || undefined,
          cashierUserId: cashierUserId || undefined,
        },
      })
      .then((res) => setData(res.data))
      .finally(() => setLoading(false))
  }

  useEffect(load, [])

  const openReceipts = (terminalId: number, terminalName: string | null) => {
    setReceiptsFor({ terminalId, terminalName })
    apiClient
      .get<PosReceiptRow[]>(`/api/reports/pos-sales-analysis/terminals/${terminalId}/receipts`, { params: { businessDate } })
      .then((res) => setReceipts(res.data))
  }

  const saveReconciliation = (row: PosReconciliationRow, confirm: boolean) => {
    const raw = countedInputs[row.posTerminalId] ?? (row.countedCashAmount != null ? String(row.countedCashAmount) : '')
    const counted = raw === '' ? null : Number(raw)
    apiClient
      .post('/api/reports/pos-sales-analysis/reconciliation', {
        posTerminalId: row.posTerminalId,
        businessDate,
        countedCashAmount: counted,
        confirm,
      })
      .then(load)
  }

  const confirmDayLock = () => {
    apiClient.post('/api/reports/pos-sales-analysis/day-lock/confirm', null, { params: { businessDate } }).then(load)
  }

  const exportCsv = () => {
    if (!data) return
    exportRowsAsCsv(
      `pos-sicak-satis_${businessDate}.csv`,
      ['Şube', 'Kasa/Terminal', 'Kasiyer', 'Fiş Sayısı', 'Nakit', 'Kredi Kartı', 'Yemek Kartı', 'Net Ciro'],
      data.terminalSummary.map((r) => [r.storeName, r.terminalName, r.cashierName, r.receiptCount, r.nakit, r.krediKarti, r.yemekKarti, r.netCiro]),
    )
  }

  const kpi = data?.kpi
  const maxHourRevenue = Math.max(1, ...(data?.hourly ?? []).map((h) => h.revenue))

  return (
    <div>
      <PageHeader breadcrumb={['Raporlar']} title="Sıcak Satış ve POS Kasa Raporu" badge={{ icon: Receipt, text: 'Rapor' }} />

      <div className="card">
        <div className="report-toolbar">
          <label>
            Tarih
            <DateField value={businessDate} onChange={(e) => setBusinessDate(e.target.value)} />
          </label>
          <label>
            Başlangıç Saati
            <input type="time" value={startTime} onChange={(e) => setStartTime(e.target.value)} />
          </label>
          <label>
            Bitiş Saati
            <input type="time" value={endTime} onChange={(e) => setEndTime(e.target.value)} />
          </label>
          <label>
            Şube
            <select
              value={storeId}
              onChange={(e) => {
                setStoreId(e.target.value)
                setPosTerminalId('')
              }}
            >
              <option value="">Tümü</option>
              {stores.map((s) => (
                <option key={s.id} value={s.id}>
                  {s.storeName}
                </option>
              ))}
            </select>
          </label>
          <label>
            Kasa/Terminal
            <select value={posTerminalId} onChange={(e) => setPosTerminalId(e.target.value)}>
              <option value="">Tümü</option>
              {terminals.map((t) => (
                <option key={t.id} value={t.id}>
                  {t.terminalName}
                </option>
              ))}
            </select>
          </label>
          <label>
            Ödeme Tipi
            <select value={paymentType} onChange={(e) => setPaymentType(e.target.value)}>
              <option value="">Tümü</option>
              {Object.entries(PAYMENT_TYPE_LABELS).map(([code, label]) => (
                <option key={code} value={code}>
                  {label}
                </option>
              ))}
            </select>
          </label>
          <label>
            Kasiyer
            <select value={cashierUserId} onChange={(e) => setCashierUserId(e.target.value)}>
              <option value="">Tümü</option>
              {cashiers.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.fullName ?? `#${c.id}`}
                </option>
              ))}
            </select>
          </label>
          <button type="button" className="btn btn-primary" onClick={load} disabled={loading}>
            {loading ? 'Yükleniyor…' : 'Getir'}
          </button>
          <div className="report-toolbar-actions no-print">
            <button type="button" className="btn btn-secondary" onClick={exportCsv} title="Excel (CSV)">
              <FileSpreadsheet size={14} /> Excel
            </button>
            <button type="button" className="btn btn-secondary" onClick={() => window.print()} title="PDF olarak kaydet">
              <Printer size={14} /> PDF
            </button>
            <button type="button" className="btn btn-secondary" onClick={() => window.print()}>
              <Printer size={14} /> Yazdır
            </button>
          </div>
        </div>

        <div className="kpi-grid">
          <div className="kpi-card">
            <div className="kpi-card-label">Toplam Sıcak Satış Cirosu</div>
            <div className="kpi-card-value">{formatMoney(kpi?.totalRevenue)} TRY</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">Toplam İşlem/Fiş Sayısı</div>
            <div className="kpi-card-value">{kpi?.totalTransactions ?? 0}</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">Ortalama Sepet Tutarı</div>
            <div className="kpi-card-value">{formatMoney(kpi?.averageBasket)} TRY</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">Tahsilat Dağılımı</div>
            <div style={{ display: 'flex', flexDirection: 'column', gap: 4, marginTop: 4 }}>
              {Object.entries(kpi?.paymentDistribution ?? {}).map(([type, amount]) => (
                <div key={type} style={{ fontSize: '0.78rem' }}>
                  {PAYMENT_TYPE_LABELS[type] ?? type}: <strong>{formatMoney(amount)}</strong>
                </div>
              ))}
            </div>
          </div>
        </div>

        <div className="report-toolbar no-print" style={{ marginBottom: 'var(--space-3)' }}>
          <button type="button" className={`btn ${tab === 'A' ? 'btn-primary' : 'btn-secondary'}`} onClick={() => setTab('A')}>
            Görünüm A - Kasa/Terminal Özeti
          </button>
          <button type="button" className={`btn ${tab === 'B' ? 'btn-primary' : 'btn-secondary'}`} onClick={() => setTab('B')}>
            Görünüm B - Kasa Mutabakatı
          </button>
          <button type="button" className={`btn ${tab === 'C' ? 'btn-primary' : 'btn-secondary'}`} onClick={() => setTab('C')}>
            Görünüm C - Saatlik Yoğunluk
          </button>
          <div className="report-toolbar-actions">
            <button
              type="button"
              className="btn btn-primary"
              disabled={!data?.allReconciled || data?.dayLocked}
              onClick={confirmDayLock}
              title={data?.dayLocked ? 'Bu gün zaten kilitlendi' : !data?.allReconciled ? 'Tüm kasaların mutabakatı onaylanmadan kilitlenemez' : undefined}
            >
              <Lock size={14} /> {data?.dayLocked ? 'Gün Kilitlendi' : 'Gün Sonu Kasa Mutabakatını Onayla'}
            </button>
          </div>
        </div>

        {tab === 'A' && (
          <div className="report-table-scroll">
            <table className="items-table">
              <thead>
                <tr>
                  <th>Şube</th>
                  <th>Kasa/Terminal</th>
                  <th>Kasiyer</th>
                  <th>Fiş Sayısı</th>
                  <th>Nakit</th>
                  <th>Kredi Kartı</th>
                  <th>Yemek Kartı</th>
                  <th>Net Ciro</th>
                </tr>
              </thead>
              <tbody>
                {(data?.terminalSummary ?? []).map((row, idx) => (
                  <tr key={idx} style={{ cursor: 'pointer' }} onClick={() => openReceipts(row.posTerminalId, row.terminalName)}>
                    <td>{row.storeName}</td>
                    <td>{row.terminalName}</td>
                    <td>{row.cashierName}</td>
                    <td>{row.receiptCount}</td>
                    <td>{formatMoney(row.nakit)}</td>
                    <td>{formatMoney(row.krediKarti)}</td>
                    <td>{formatMoney(row.yemekKarti)}</td>
                    <td>
                      <strong>{formatMoney(row.netCiro)}</strong>
                    </td>
                  </tr>
                ))}
                {(!data || data.terminalSummary.length === 0) && (
                  <tr>
                    <td colSpan={8} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                      Kayıt bulunamadı.
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
        )}

        {tab === 'B' && (
          <div className="report-table-scroll">
            <table className="items-table">
              <thead>
                <tr>
                  <th>Şube</th>
                  <th>Kasa/Terminal</th>
                  <th>Sistem Nakit</th>
                  <th>Fiziksel Sayılan Nakit</th>
                  <th>Kasa Fazlası/Açığı</th>
                  <th>Durum</th>
                  <th className="no-print">İşlemler</th>
                </tr>
              </thead>
              <tbody>
                {(data?.reconciliation ?? []).map((row) => (
                  <tr key={row.posTerminalId}>
                    <td>{row.storeName}</td>
                    <td>{row.terminalName}</td>
                    <td>{formatMoney(row.systemCashAmount)}</td>
                    <td>
                      <input
                        type="number"
                        step="0.01"
                        disabled={row.status === 'CONFIRMED' || data?.dayLocked}
                        value={countedInputs[row.posTerminalId] ?? (row.countedCashAmount != null ? String(row.countedCashAmount) : '')}
                        onChange={(e) => setCountedInputs((prev) => ({ ...prev, [row.posTerminalId]: e.target.value }))}
                        style={{ width: 120 }}
                      />
                    </td>
                    <td className={row.differenceAmount != null && row.differenceAmount !== 0 ? 'cell-danger' : undefined}>
                      {row.differenceAmount != null ? formatMoney(row.differenceAmount) : '-'}
                    </td>
                    <td>
                      <span className={`status-badge ${row.status === 'CONFIRMED' ? 'status-approved' : 'status-draft'}`}>
                        {row.status === 'CONFIRMED' ? 'Onaylandı' : 'Taslak'}
                      </span>
                    </td>
                    <td className="no-print">
                      <button
                        type="button"
                        className="btn btn-secondary"
                        disabled={row.status === 'CONFIRMED' || data?.dayLocked}
                        onClick={() => saveReconciliation(row, false)}
                      >
                        Taslak Kaydet
                      </button>{' '}
                      <button
                        type="button"
                        className="btn btn-primary"
                        disabled={row.status === 'CONFIRMED' || data?.dayLocked}
                        onClick={() => saveReconciliation(row, true)}
                      >
                        Onayla
                      </button>
                    </td>
                  </tr>
                ))}
                {(!data || data.reconciliation.length === 0) && (
                  <tr>
                    <td colSpan={7} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                      Kayıt bulunamadı.
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
        )}

        {tab === 'C' && (
          <div className="report-table-scroll">
            <table className="items-table">
              <thead>
                <tr>
                  <th>Saat</th>
                  <th>Fiş Sayısı</th>
                  <th>Ciro</th>
                  <th>Yoğunluk</th>
                </tr>
              </thead>
              <tbody>
                {(data?.hourly ?? []).map((h) => (
                  <tr key={h.hour}>
                    <td>{String(h.hour).padStart(2, '0')}:00</td>
                    <td>{h.receiptCount}</td>
                    <td>{formatMoney(h.revenue)}</td>
                    <td style={{ minWidth: 160 }}>
                      <div style={{ background: 'var(--color-primary)', height: 10, borderRadius: 4, width: `${(h.revenue / maxHourRevenue) * 100}%` }} />
                    </td>
                  </tr>
                ))}
                {(!data || data.hourly.length === 0) && (
                  <tr>
                    <td colSpan={4} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                      Kayıt bulunamadı.
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {receiptsFor && (
        <Modal title={`${receiptsFor.terminalName ?? 'Kasa'} - Fiş/Satış Belgeleri (${businessDate})`} onClose={() => setReceiptsFor(null)}>
          <table className="items-table">
            <thead>
              <tr>
                <th>Fiş No</th>
                <th>Tarih/Saat</th>
                <th>Ödeme Tipi</th>
                <th>Tutar</th>
              </tr>
            </thead>
            <tbody>
              {receipts.map((r) => (
                <tr key={r.id}>
                  <td>{r.receiptNumber}</td>
                  <td>{r.saleDatetime.replace('T', ' ')}</td>
                  <td>{PAYMENT_TYPE_LABELS[r.paymentType] ?? r.paymentType}</td>
                  <td>{formatMoney(r.grossAmount)}</td>
                </tr>
              ))}
              {receipts.length === 0 && (
                <tr>
                  <td colSpan={4} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                    Bu gün için fiş bulunamadı.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </Modal>
      )}
    </div>
  )
}
