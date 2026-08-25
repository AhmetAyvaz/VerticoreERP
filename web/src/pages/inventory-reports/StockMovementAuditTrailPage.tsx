import { useEffect, useMemo, useState } from 'react'
import { apiClient } from '../../api/client'
import type { StockMovementLogRow, Warehouse } from '../../api/types'
import { ArrowDownLeft, ArrowUpRight, FileSpreadsheet, History, Printer, Scale } from 'lucide-react'
import { MultiSelectDropdown } from '../../components/MultiSelectDropdown'
import { PageHeader } from '../../components/PageHeader'
import { todayLocalDate } from '../../utils/date'
import { exportRowsAsCsv, formatMoney } from '../../utils/reportExport'

type Preset = 'ALL_TIME' | 'THIS_MONTH' | 'LAST_3_MONTHS' | 'THIS_YEAR' | 'CUSTOM'

/** bkz. B2bSalesAnalysisPage.tsx `presetRange` ile AYNI desen ("Hızlı Tarih" - GÖREV bölüm 2.C). */
function presetRange(preset: Preset): { from: string; to: string } {
  const now = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')
  const year = now.getFullYear()
  const month = now.getMonth()
  switch (preset) {
    case 'LAST_3_MONTHS': {
      const d = new Date(year, month - 2, 1)
      return { from: `${d.getFullYear()}-${pad(d.getMonth() + 1)}-01`, to: todayLocalDate() }
    }
    case 'THIS_YEAR':
      return { from: `${year}-01-01`, to: todayLocalDate() }
    case 'THIS_MONTH':
      return { from: `${year}-${pad(month + 1)}-01`, to: todayLocalDate() }
    case 'ALL_TIME':
    default:
      return { from: '', to: '' }
  }
}

const MOVEMENT_TYPE_LABELS: Record<string, string> = {
  FATURA_GIRIS: 'Fatura Girişi',
  FATURA_CIKIS: 'Fatura Çıkışı',
  FATURA_IPTAL: 'Fatura İptali',
  IRSALIYE_GIRIS: 'İrsaliye Girişi',
  IRSALIYE_CIKIS: 'İrsaliye Çıkışı',
  IRSALIYE_IPTAL: 'İrsaliye İptali',
  IRSALIYE_RED_KARANTINA: 'İrsaliye Red (Karantina)',
  KISMI_KABUL_KARANTINA: 'Kısmi Kabul (Karantina)',
  IADE_GIRIS: 'İade Girişi',
  IADE_CIKIS: 'İade Çıkışı',
  ACILIS: 'Açılış Fişi',
  MANUEL: 'Manuel',
  TRANSFER: 'Depo Transferi',
  SAYIM: 'Sayım',
  ARAC_YUKLEME: 'Araç Yükleme',
  ARAC_SATIS: 'Araç Satışı',
  ARAC_MUTABAKAT_DUZELTME: 'Araç Mutabakat Düzeltme',
}

/**
 * bkz. "STOK RAPORLARI UI/UX VE REFACTORING GELİŞTİRMESİ" master prompt bölüm 1/2.C (Ekran 3 -
 * Stok Hareket Logu) - bkz. CurrentStockStatusPage.tsx sınıf yorumundaki AYNI "rapor sayfası"
 * geçiş açıklaması. "Hızlı Tarih" B2bSalesAnalysisPage.tsx'teki desenin AYNISI + varsayılan
 * "Tüm Zamanlar" seçeneği (bu ekranın önceki, madde 78'deki halinin varsayılan davranışıyla
 * geriye dönük TUTARLI - filtre girilmezse tüm geçmiş döner).
 */
export function StockMovementAuditTrailPage() {
  const [rows, setRows] = useState<StockMovementLogRow[]>([])
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [loading, setLoading] = useState(false)

  const [preset, setPreset] = useState<Preset>('ALL_TIME')
  const [dateFrom, setDateFrom] = useState('')
  const [dateTo, setDateTo] = useState('')
  const [search, setSearch] = useState('')
  const [movementType, setMovementType] = useState('')
  const [warehouseIds, setWarehouseIds] = useState<number[]>([])

  const load = (from = dateFrom, to = dateTo) => {
    setLoading(true)
    apiClient
      .get<StockMovementLogRow[]>('/api/inventory/reports/audit-trail', {
        params: { dateFrom: from || undefined, dateTo: to || undefined },
      })
      .then((res) => setRows(res.data))
      .finally(() => setLoading(false))
  }

  useEffect(() => {
    load()
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((res) => setWarehouses(res.data))
  }, []) // eslint-disable-line react-hooks/exhaustive-deps

  const onPresetChange = (p: Preset) => {
    setPreset(p)
    const range = presetRange(p)
    setDateFrom(range.from)
    setDateTo(range.to)
    load(range.from, range.to)
  }

  const clearFilters = () => {
    setPreset('ALL_TIME')
    setDateFrom('')
    setDateTo('')
    setSearch('')
    setMovementType('')
    setWarehouseIds([])
    load('', '')
  }

  const filteredRows = useMemo(() => {
    const term = search.trim().toLowerCase()
    return rows.filter((r) => {
      if (term && !(r.stockCode?.toLowerCase().includes(term) || r.productName.toLowerCase().includes(term))) return false
      if (movementType && r.movementType !== movementType) return false
      if (warehouseIds.length && !(r.warehouseId != null && warehouseIds.includes(r.warehouseId))) return false
      return true
    })
  }, [rows, search, movementType, warehouseIds])

  const kpi = useMemo(
    () => ({
      count: filteredRows.length,
      totalIn: filteredRows.reduce((sum, r) => sum + (r.quantityIn ?? 0), 0),
      totalOut: filteredRows.reduce((sum, r) => sum + (r.quantityOut ?? 0), 0),
    }),
    [filteredRows],
  )

  const qty = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 0, maximumFractionDigits: 3 })

  const exportCsv = () =>
    exportRowsAsCsv(
      `stok_hareket_logu_${new Date().toISOString().slice(0, 10)}.csv`,
      ['Tarih', 'Stok Kodu', 'Ürün', 'Depo', 'Hareket Tipi', 'Kaynak Belge No', 'Giriş', 'Çıkış', 'Birim Maliyet', 'Bakiye'],
      filteredRows.map((r) => [
        r.movementDate?.replace('T', ' ').slice(0, 19) ?? '',
        r.stockCode ?? '',
        r.productName,
        r.warehouseName ?? '',
        MOVEMENT_TYPE_LABELS[r.movementType] ?? r.movementType,
        r.sourceDocumentId ?? '',
        r.quantityIn ?? 0,
        r.quantityOut ?? 0,
        r.unitCost ?? '',
        r.runningBalance,
      ]),
    )

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yonetimi', 'Raporlar', 'Stok Hareket Logu']}
        title="Stok Hareket Logu Raporu"
        badge={{ icon: History, text: 'Rapor' }}
      />

      <div className="card">
        <div className="report-toolbar">
          <label>
            Hizli Tarih
            <select value={preset} onChange={(e) => onPresetChange(e.target.value as Preset)}>
              <option value="ALL_TIME">Tum Zamanlar</option>
              <option value="THIS_MONTH">Bu Ay</option>
              <option value="LAST_3_MONTHS">Son 3 Ay</option>
              <option value="THIS_YEAR">Bu Yil</option>
              <option value="CUSTOM">Ozel Tarih Araligi</option>
            </select>
          </label>
          <label>
            Baslangic
            <input
              type="date"
              value={dateFrom}
              onChange={(e) => {
                setDateFrom(e.target.value)
                setPreset('CUSTOM')
              }}
            />
          </label>
          <label>
            Bitis
            <input
              type="date"
              value={dateTo}
              onChange={(e) => {
                setDateTo(e.target.value)
                setPreset('CUSTOM')
              }}
            />
          </label>
          <label>
            Urun Ara
            <input type="text" placeholder="Stok kodu veya urun adi..." value={search} onChange={(e) => setSearch(e.target.value)} />
          </label>
          <label>
            Hareket Tipi
            <select value={movementType} onChange={(e) => setMovementType(e.target.value)}>
              <option value="">Tumu</option>
              {Object.entries(MOVEMENT_TYPE_LABELS).map(([k, label]) => (
                <option key={k} value={k}>
                  {label}
                </option>
              ))}
            </select>
          </label>
          <label>
            Depo Secimi
            <MultiSelectDropdown
              options={warehouses.map((w) => ({ value: w.id!, label: w.warehouseName }))}
              value={warehouseIds}
              onChange={setWarehouseIds}
            />
          </label>
          <button type="button" className="btn btn-primary" onClick={() => load()} disabled={loading}>
            {loading ? 'Yukleniyor…' : 'Getir'}
          </button>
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
              <Printer size={14} /> Yazdir
            </button>
          </div>
        </div>

        <div className="kpi-grid">
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-blue">
                <History size={13} />
              </span>
              Toplam Hareket Adedi
            </div>
            <div className="kpi-card-value">{kpi.count}</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-green">
                <ArrowDownLeft size={13} />
              </span>
              Toplam Stok Girisi
            </div>
            <div className="kpi-card-value">{qty(kpi.totalIn)}</div>
          </div>
          <div className="kpi-card kpi-card-danger">
            <div className="kpi-card-label">
              <ArrowUpRight size={12} /> Toplam Stok Cikisi
            </div>
            <div className="kpi-card-value">{qty(kpi.totalOut)}</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-purple">
                <Scale size={13} />
              </span>
              Net Hareket Dengesi
            </div>
            <div className="kpi-card-value">{qty(kpi.totalIn - kpi.totalOut)}</div>
          </div>
        </div>

        <div className="report-table-scroll">
          <table className="items-table">
            <thead>
              <tr>
                <th style={{ textAlign: 'center' }}>Tarih</th>
                <th>Stok Kodu</th>
                <th>Urun</th>
                <th>Depo</th>
                <th style={{ textAlign: 'center' }}>Hareket Tipi</th>
                <th>Kaynak Belge No</th>
                <th style={{ textAlign: 'right' }}>Giris</th>
                <th style={{ textAlign: 'right' }}>Cikis</th>
                <th style={{ textAlign: 'right' }}>Birim Maliyet</th>
                <th style={{ textAlign: 'right' }}>Bakiye</th>
              </tr>
            </thead>
            <tbody>
              {filteredRows.length === 0 && (
                <tr>
                  <td colSpan={10} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                    Kayit bulunamadi.
                  </td>
                </tr>
              )}
              {filteredRows.map((r) => (
                <tr key={r.id}>
                  <td style={{ textAlign: 'center' }}>{r.movementDate?.replace('T', ' ').slice(0, 19) ?? ''}</td>
                  <td>{r.stockCode ?? '-'}</td>
                  <td>{r.productName}</td>
                  <td>{r.warehouseName ?? '-'}</td>
                  <td style={{ textAlign: 'center' }}>
                    <span className="status-badge status-default">{MOVEMENT_TYPE_LABELS[r.movementType] ?? r.movementType}</span>
                  </td>
                  <td>{r.sourceDocumentId ?? '-'}</td>
                  <td style={{ textAlign: 'right' }}>
                    {r.quantityIn && r.quantityIn > 0 ? <span style={{ color: 'var(--color-success)' }}>+{qty(r.quantityIn)}</span> : '-'}
                  </td>
                  <td style={{ textAlign: 'right' }}>
                    {r.quantityOut && r.quantityOut > 0 ? <span style={{ color: 'var(--color-danger)' }}>-{qty(r.quantityOut)}</span> : '-'}
                  </td>
                  <td style={{ textAlign: 'right' }}>{r.unitCost != null ? formatMoney(r.unitCost) : '-'}</td>
                  <td className={r.runningBalance < 0 ? 'cell-danger' : undefined} style={{ textAlign: 'right' }}>
                    <strong>{qty(r.runningBalance)}</strong>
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
