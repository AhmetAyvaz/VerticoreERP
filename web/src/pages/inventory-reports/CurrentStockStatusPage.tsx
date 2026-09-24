import { useEffect, useMemo, useState } from 'react'
import { apiClient } from '../../api/client'
import type { Category, CurrentStockStatusRow, Warehouse } from '../../api/types'
import { AlertTriangle, CheckCircle2, Coins, Package, X } from 'lucide-react'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { MultiSelectDropdown } from '../../components/MultiSelectDropdown'
import { PageHeader } from '../../components/PageHeader'
import { ReportActionsMenu } from '../../components/ReportActionsMenu'
import { SummaryToggleButton } from '../../components/SummaryToggleButton'
import { exportRowsAsCsv, formatMoney } from '../../utils/reportExport'
import { useUnitLabel } from '../../hooks/useUnitLabel'

/**
 * bkz. "STOK RAPORLARI UI/UX VE REFACTORING" + "UI/UX Standardizasyonu" madde D2 - Global UI
 * standardı: PageHeader ("İşlemler" + "Özeti Göster") + camsı ANLIK filtre çubuğu (Getir/Temizle
 * yok) + ortak `DataTable` (sütun-başlığı popover filtreleme).
 */
export function CurrentStockStatusPage() {
  const unitLabel = useUnitLabel()
  const [rows, setRows] = useState<CurrentStockStatusRow[]>([])
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [categories, setCategories] = useState<Category[]>([])
  const [loading, setLoading] = useState(false)
  const [summaryCollapsed, setSummaryCollapsed] = useState(true)

  const [warehouseIds, setWarehouseIds] = useState<number[]>([])
  const [categoryId, setCategoryId] = useState('')
  const [stockState, setStockState] = useState<'ALL' | 'NEGATIVE' | 'POSITIVE'>('ALL')

  useEffect(() => {
    setLoading(true)
    apiClient
      .get<CurrentStockStatusRow[]>('/api/inventory/reports/current-status')
      .then((res) => setRows(res.data))
      .finally(() => setLoading(false))
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((res) => setWarehouses(res.data))
    apiClient.get<Category[]>('/api/inventory/categories').then((res) => setCategories(res.data))
  }, [])

  const clearFilters = () => {
    setWarehouseIds([])
    setCategoryId('')
    setStockState('ALL')
  }

  const filteredRows = useMemo(() => {
    return rows.filter((r) => {
      if (warehouseIds.length && !(r.warehouseId != null && warehouseIds.includes(r.warehouseId))) return false
      if (categoryId && String(r.categoryId ?? '') !== categoryId) return false
      if (stockState === 'NEGATIVE' && r.qtyAvailable >= 0) return false
      if (stockState === 'POSITIVE' && r.qtyAvailable < 0) return false
      return true
    })
  }, [rows, warehouseIds, categoryId, stockState])

  const kpi = useMemo(
    () => ({
      totalValue: filteredRows.reduce((sum, r) => sum + (r.totalValue ?? 0), 0),
      itemCount: filteredRows.length,
      totalAvailable: filteredRows.reduce((sum, r) => sum + (r.qtyAvailable ?? 0), 0),
      riskyCount: filteredRows.filter((r) => r.qtyAvailable < 0).length,
    }),
    [filteredRows],
  )

  const qty = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 0, maximumFractionDigits: 3 })

  const exportCsv = () =>
    exportRowsAsCsv(
      `anlik_stok_durumu_${new Date().toISOString().slice(0, 10)}.csv`,
      ['Stok Kodu', 'Ürün Adı', 'Birim', 'Depo', 'Fiziki Miktar', 'Rezerve', 'Kullanılabilir', 'Ort. Maliyet', 'Toplam Değer'],
      filteredRows.map((r) => [
        r.stockCode ?? '', r.productName, unitLabel(r.unit), r.warehouseName ?? '',
        r.qtyPhysical, r.qtyReserved, r.qtyAvailable, r.costAvg, r.totalValue,
      ]),
    )

  const columns: ColumnDef<CurrentStockStatusRow>[] = [
    { key: 'stockCode', header: 'Stok Kodu', accessor: (r) => r.stockCode ?? '-', filterType: 'text', searchable: true, width: '150px' },
    { key: 'productName', header: 'Ürün Adı', accessor: (r) => r.productName, filterType: 'text', searchable: true },
    { key: 'warehouseName', header: 'Depo', accessor: (r) => r.warehouseName ?? '-', filterType: 'text', width: '150px' },
    { key: 'qtyPhysical', header: 'Fiziki Miktar', accessor: (r) => r.qtyPhysical, filterType: 'numberRange', render: (r) => <span style={{ display: 'block', textAlign: 'right' }}>{qty(r.qtyPhysical)}</span>, width: '120px' },
    { key: 'qtyReserved', header: 'Rezerve', accessor: (r) => r.qtyReserved, filterType: 'numberRange', render: (r) => <span style={{ display: 'block', textAlign: 'right' }}>{qty(r.qtyReserved)}</span>, width: '110px' },
    {
      key: 'qtyAvailable', header: 'Kullanılabilir', accessor: (r) => r.qtyAvailable, filterType: 'numberRange', width: '120px',
      render: (r) => <span style={{ display: 'block', textAlign: 'right' }} className={r.qtyAvailable < 0 ? 'cell-danger' : undefined}>{qty(r.qtyAvailable)}</span>,
    },
    { key: 'costAvg', header: 'Ort. Maliyet', accessor: (r) => r.costAvg ?? 0, filterType: 'numberRange', render: (r) => <span style={{ display: 'block', textAlign: 'right' }}>{formatMoney(r.costAvg)}</span>, width: '130px' },
    { key: 'totalValue', header: 'Toplam Değer', accessor: (r) => r.totalValue ?? 0, filterType: 'numberRange', render: (r) => <span style={{ display: 'block', textAlign: 'right' }}><strong>{formatMoney(r.totalValue)}</strong></span>, width: '140px' },
  ]

  const hasFilter = warehouseIds.length > 0 || categoryId !== '' || stockState !== 'ALL'

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yönetimi', 'Raporlar', 'Anlık Stok Durumu']}
        title="Anlık Stok Durumu Raporu"
        badge={{ icon: Package, text: 'Rapor' }}
        actions={
          <div className="no-print" style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <ReportActionsMenu onExcel={exportCsv} />
            <SummaryToggleButton collapsed={summaryCollapsed} onToggle={() => setSummaryCollapsed((v) => !v)} />
          </div>
        }
      />

      <div className="report-toolbar">
        <label>
          Depo Seçimi
          <MultiSelectDropdown
            options={warehouses.map((w) => ({ value: w.id!, label: w.warehouseName }))}
            value={warehouseIds}
            onChange={setWarehouseIds}
          />
        </label>
        <label>
          Ürün Kategorisi
          <select value={categoryId} onChange={(e) => setCategoryId(e.target.value)}>
            <option value="">Tümü</option>
            {categories.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
          </select>
        </label>
        <label>
          Stok Durumu
          <select value={stockState} onChange={(e) => setStockState(e.target.value as typeof stockState)}>
            <option value="ALL">Tümü</option>
            <option value="NEGATIVE">Sadece Ekside Olanlar</option>
            <option value="POSITIVE">Sadece Pozitif</option>
          </select>
        </label>
        {hasFilter && (
          <button type="button" className="btn btn-secondary" onClick={clearFilters} title="Filtreleri Temizle">
            <X size={14} /> Temizle
          </button>
        )}
        {loading && <span className="form-hint">Yükleniyor…</span>}
      </div>

      {!summaryCollapsed && (
        <div className="kpi-grid">
          <div className="kpi-card">
            <div className="kpi-card-label"><span className="kpi-card-icon kpi-card-icon-purple"><Coins size={13} /></span> Toplam Stok Değeri</div>
            <div className="kpi-card-value">{formatMoney(kpi.totalValue)} TRY</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label"><span className="kpi-card-icon kpi-card-icon-blue"><Package size={13} /></span> Toplam Ürün Kalemi</div>
            <div className="kpi-card-value">{kpi.itemCount}</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label"><span className="kpi-card-icon kpi-card-icon-green"><CheckCircle2 size={13} /></span> Kullanılabilir Stok</div>
            <div className="kpi-card-value">{qty(kpi.totalAvailable)}</div>
          </div>
          <div className="kpi-card kpi-card-danger">
            <div className="kpi-card-label"><AlertTriangle size={12} /> Riskli / Eksiye Düşen Stok</div>
            <div className="kpi-card-value">{kpi.riskyCount}</div>
          </div>
        </div>
      )}

      <DataTable
        rows={filteredRows}
        columns={columns}
        getRowId={(r) => `${r.productId}-${r.warehouseId ?? 'x'}`}
        searchPlaceholder="Stok kodu veya ürün adı ara…"
        storageKey="table_current_stock_status_v1"
        emptyMessage="Kayıt bulunamadı."
      />
    </div>
  )
}
