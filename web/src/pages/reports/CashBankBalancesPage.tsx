import { useEffect, useMemo, useState } from 'react'
import { apiClient } from '../../api/client'
import type { CashBankBalanceRow } from '../../api/types'
import { Building2, CreditCard, FileSpreadsheet, Printer, Vault, Wallet } from 'lucide-react'
import { PageHeader } from '../../components/PageHeader'
import { SummaryToggleButton } from '../../components/SummaryToggleButton'
import { exportRowsAsCsv, formatMoney } from '../../utils/reportExport'

/**
 * bkz. "FİNANS MODÜLÜ RAPORLARI VE REFACTORING" master prompt bölüm 2.C (Ekran 3 - Kasa &
 * Banka Anlık Bakiye Raporu). "POS Teminat / Bloke" KPI'ı - bu ERP'de POS hesaplarının valor
 * süresi dolana kadar bekleyen tahsilatları ayrı bir sayaçta İZLEMİYOR (yalnızca tek bir
 * `currentBalance` tutuyor - bkz. `CashBankAccount` sınıf yorumu); bu KPI, POS tipi
 * hesapların GÜNCEL TRY karşılığı toplamını gösterir - bu ERP'nin gerçek veri modelinde
 * "bloke POS tutarı"nın en yakın karşılığı (POS bakiyesi doğası gereği bankaya henüz
 * transfer edilmemiş/valor bekleyen tutardır).
 */
export function CashBankBalancesPage() {
  const [summaryCollapsed, setSummaryCollapsed] = useState(true)
  const [rows, setRows] = useState<CashBankBalanceRow[]>([])
  const [loading, setLoading] = useState(false)

  const [accountType, setAccountType] = useState('ALL')
  const [currency, setCurrency] = useState('ALL')
  const [balanceState, setBalanceState] = useState<'ALL' | 'POSITIVE' | 'NEGATIVE'>('ALL')

  const load = () => {
    setLoading(true)
    apiClient
      .get<CashBankBalanceRow[]>('/api/finance/reports/cash-bank-balances')
      .then((res) => setRows(res.data))
      .finally(() => setLoading(false))
  }

  useEffect(load, [])

  const clearFilters = () => {
    setAccountType('ALL')
    setCurrency('ALL')
    setBalanceState('ALL')
  }

  const currencyOptions = useMemo(() => Array.from(new Set(rows.map((r) => r.currency))).sort(), [rows])

  const filteredRows = useMemo(() => {
    return rows.filter((r) => {
      if (accountType !== 'ALL' && r.accountType !== accountType) return false
      if (currency !== 'ALL' && r.currency !== currency) return false
      if (balanceState === 'POSITIVE' && r.tryEquivalent < 0) return false
      if (balanceState === 'NEGATIVE' && r.tryEquivalent >= 0) return false
      return true
    })
  }, [rows, accountType, currency, balanceState])

  const kpi = useMemo(() => {
    const sumOf = (type: string) => filteredRows.filter((r) => r.accountType === type).reduce((sum, r) => sum + r.tryEquivalent, 0)
    return {
      totalLiquidity: filteredRows.reduce((sum, r) => sum + r.tryEquivalent, 0),
      totalBank: sumOf('BANKA'),
      totalCash: sumOf('KASA'),
      totalPos: sumOf('POS'),
    }
  }, [filteredRows])

  const exportCsv = () =>
    exportRowsAsCsv(
      `kasa_banka_bakiye_${new Date().toISOString().slice(0, 10)}.csv`,
      ['Hesap Adı', 'Hesap Kodu', 'IBAN/Detay', 'Orijinal Bakiye', 'Döviz Cinsi', 'TCMB Kuru', 'TRY Karşılığı'],
      filteredRows.map((r) => [r.accountName, r.accountCode ?? '', r.detail ?? '', r.originalBalance, r.currency, r.exchangeRate, r.tryEquivalent]),
    )

  return (
    <div>
      <PageHeader
        breadcrumb={['Finans Yönetimi', 'Raporlar', 'Kasa & Banka Anlık Bakiye Raporu']}
        title="Kasa & Banka Anlık Bakiye Raporu"
        badge={{ icon: Wallet, text: 'Rapor' }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <SummaryToggleButton collapsed={summaryCollapsed} onToggle={() => setSummaryCollapsed((v) => !v)} />
            <button type="button" className="btn btn-primary" onClick={load} disabled={loading}>
          {loading ? 'Yükleniyor…' : 'Getir'}
        </button>
          </div>
        }
      />

      <div className="report-toolbar">
        <label>
          Hesap Tipi
          <select value={accountType} onChange={(e) => setAccountType(e.target.value)}>
            <option value="ALL">Tümü</option>
            <option value="KASA">Kasalar</option>
            <option value="BANKA">Bankalar</option>
            <option value="POS">POS</option>
          </select>
        </label>
        <label>
          Döviz Cinsi
          <select value={currency} onChange={(e) => setCurrency(e.target.value)}>
            <option value="ALL">Tümü</option>
            {currencyOptions.map((c) => (
              <option key={c} value={c}>
                {c}
              </option>
            ))}
          </select>
        </label>
        <label>
          Bakiye Durumu
          <select value={balanceState} onChange={(e) => setBalanceState(e.target.value as typeof balanceState)}>
            <option value="ALL">Tümü</option>
            <option value="POSITIVE">Pozitif</option>
            <option value="NEGATIVE">Negatif</option>
          </select>
        </label>
        <button type="button" className="btn btn-secondary" onClick={clearFilters}>
          Filtreleri Temizle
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

      <div className="card">

        {!summaryCollapsed && (
        <div className="kpi-grid">
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-green">
                <Wallet size={13} />
              </span>
              Toplam Konsolide Likidite
            </div>
            <div className="kpi-card-value">{formatMoney(kpi.totalLiquidity)} TRY</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-blue">
                <Building2 size={13} />
              </span>
              Toplam Banka Varlığı
            </div>
            <div className="kpi-card-value">{formatMoney(kpi.totalBank)} TRY</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-purple">
                <Vault size={13} />
              </span>
              Toplam Kasa Varlığı
            </div>
            <div className="kpi-card-value">{formatMoney(kpi.totalCash)} TRY</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-yellow">
                <CreditCard size={13} />
              </span>
              POS Teminat / Bloke
            </div>
            <div className="kpi-card-value">{formatMoney(kpi.totalPos)} TRY</div>
          </div>
        </div>
        )}

        <div className="report-table-scroll">
          <table className="items-table">
            <thead>
              <tr>
                <th>Hesap Adı</th>
                <th>Hesap Kodu</th>
                <th>IBAN / Detay</th>
                <th style={{ textAlign: 'right' }}>Orijinal Bakiye</th>
                <th style={{ textAlign: 'center' }}>Döviz Cinsi</th>
                <th style={{ textAlign: 'right' }}>TCMB Kuru</th>
                <th style={{ textAlign: 'right' }}>Konsolide TRY Karşılığı</th>
              </tr>
            </thead>
            <tbody>
              {filteredRows.length === 0 && (
                <tr>
                  <td colSpan={7} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                    Kayıt bulunamadı.
                  </td>
                </tr>
              )}
              {filteredRows.map((r) => (
                <tr key={r.accountId}>
                  <td>{r.accountName}</td>
                  <td>{r.accountCode ?? '-'}</td>
                  <td>{r.detail ?? '-'}</td>
                  <td className={r.originalBalance < 0 ? 'cell-danger' : undefined} style={{ textAlign: 'right' }}>
                    {formatMoney(r.originalBalance)}
                  </td>
                  <td style={{ textAlign: 'center' }}>
                    <span className="status-badge status-default">{r.currency}</span>
                  </td>
                  <td style={{ textAlign: 'right' }}>{r.exchangeRate.toLocaleString('tr-TR', { minimumFractionDigits: 4, maximumFractionDigits: 4 })}</td>
                  <td className={r.tryEquivalent < 0 ? 'cell-danger' : undefined} style={{ textAlign: 'right' }}>
                    <strong>{formatMoney(r.tryEquivalent)} TRY</strong>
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
