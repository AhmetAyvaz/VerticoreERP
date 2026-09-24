import { useEffect, useMemo, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { ReorderAlertRow, SystemParameter, Warehouse } from '../../api/types'
import { AlertOctagon, ShoppingCart, Truck, Warehouse as WarehouseIcon, X } from 'lucide-react'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { MultiSelectDropdown } from '../../components/MultiSelectDropdown'
import { PageHeader } from '../../components/PageHeader'
import { ReportActionsMenu } from '../../components/ReportActionsMenu'
import { SummaryToggleButton } from '../../components/SummaryToggleButton'
import { exportRowsAsCsv } from '../../utils/reportExport'

/**
 * bkz. "STOK RAPORLARI UI/UX VE REFACTORING GELİŞTİRMESİ" master prompt bölüm 1/2.B (Ekran 2 -
 * Kritik Stok Alarmı) - bkz. CurrentStockStatusPage.tsx sınıf yorumundaki AYNI "rapor sayfası"
 * geçiş açıklaması.
 *
 * **Kapsam kararı - "Tedarikçi (Select)" filtresi KALDIRILDI:** bu ERP'nin veri modelinde
 * `Product`in bir tedarikçiyle (varsayılan/tercih edilen) FK ilişkisi hiç YOK (grep ile
 * doğrulandı - Purchase Invoice/Supplier ilişkisi yalnızca FATURA seviyesinde var, ürün
 * seviyesinde değil). Bu filtreyi eklemek YENİ bir şema alanı + Ürün Kartı formuna yeni bir
 * seçim UI'ı gerektirirdi - bu, "UI/UX raporlama refactoring"i kapsamının AÇIKÇA dışında,
 * ayrı bir veri modeli görevi olurdu (madde 69'daki "Fason" filtresinin AYNI gerekçeyle
 * kaldırılmasıyla TUTARLI bir kapsam kararı).
 */
export function ReorderAlertsPage() {
  const navigate = useNavigate()
  const [rows, setRows] = useState<ReorderAlertRow[]>([])
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [loading, setLoading] = useState(false)

  const [warehouseIds, setWarehouseIds] = useState<number[]>([])
  // bkz. PROGRESS madde 124 bölüm 5 - ek filtreler + daraltılabilir özet + İşlemler dropdown.
  const [belowLimitFilter, setBelowLimitFilter] = useState<'ALL' | 'BELOW'>('ALL')
  const [onWayFilter, setOnWayFilter] = useState<'ALL' | 'ON_WAY' | 'NOT_ON_WAY'>('ALL')
  // bkz. PROGRESS madde 125 bölüm 2 - özet kutuları VARSAYILAN KAPALI gelir.
  const [summaryCollapsed, setSummaryCollapsed] = useState(true)
  // bkz. PROGRESS madde 209 - canlı bulgu: rapor `INV_CRITICAL_STOCK_ALERT_ENABLED=false` iken
  // sessizce boş dönüyordu, kullanıcı bunu "gerçekten kritik ürün yok" sanıyordu - ayırt etmek
  // için parametreyi ayrıca okuyup devre-dışı durumunu AÇIKÇA gösteriyoruz.
  const [alertDisabled, setAlertDisabled] = useState(false)

  const load = () => {
    setLoading(true)
    apiClient
      .get<ReorderAlertRow[]>('/api/inventory/reports/reorder-alerts')
      .then((res) => setRows(res.data))
      .finally(() => setLoading(false))
  }

  useEffect(() => {
    load()
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((res) => setWarehouses(res.data))
    apiClient.get<SystemParameter[]>('/api/settings/parameters', { params: { module: 'INVENTORY' } }).then((res) => {
      const param = res.data.find((p) => p.paramKey === 'INV_CRITICAL_STOCK_ALERT_ENABLED')
      setAlertDisabled(param != null && param.paramValue !== 'true')
    })
  }, []) // eslint-disable-line react-hooks/exhaustive-deps

  const clearFilters = () => {
    setWarehouseIds([])
    setBelowLimitFilter('ALL')
    setOnWayFilter('ALL')
  }

  const filteredRows = useMemo(() => {
    return rows.filter((r) => {
      if (warehouseIds.length && !(r.warehouseId != null && warehouseIds.includes(r.warehouseId))) return false
      if (belowLimitFilter === 'BELOW' && !(r.qtyAvailable < r.minLimit)) return false
      if (onWayFilter === 'ON_WAY' && !(r.qtyOnWay > 0)) return false
      if (onWayFilter === 'NOT_ON_WAY' && r.qtyOnWay > 0) return false
      return true
    })
  }, [rows, warehouseIds, belowLimitFilter, onWayFilter])

  const kpi = useMemo(
    () => ({
      criticalCount: filteredRows.length,
      totalShortage: filteredRows.reduce((sum, r) => sum + (r.shortageQty ?? 0), 0),
      totalOnWay: filteredRows.reduce((sum, r) => sum + (r.qtyOnWay ?? 0), 0),
      warehouseCount: new Set(filteredRows.map((r) => r.warehouseId).filter((id) => id != null)).size,
    }),
    [filteredRows],
  )

  const qty = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 0, maximumFractionDigits: 3 })

  const columns: ColumnDef<ReorderAlertRow>[] = [
    { key: 'stockCode', header: 'Stok Kodu', accessor: (r) => r.stockCode ?? '-', filterType: 'text', searchable: true, width: '150px' },
    { key: 'productName', header: 'Ürün Adı', accessor: (r) => r.productName, filterType: 'text', searchable: true },
    { key: 'warehouseName', header: 'Depo', accessor: (r) => r.warehouseName ?? '-', filterType: 'text', width: '150px' },
    { key: 'qtyPhysical', header: 'Fiziki Miktar', accessor: (r) => r.qtyPhysical, filterType: 'numberRange', render: (r) => <span style={{ display: 'block', textAlign: 'right' }}>{qty(r.qtyPhysical)}</span>, width: '120px' },
    { key: 'qtyReserved', header: 'Rezerve', accessor: (r) => r.qtyReserved, filterType: 'numberRange', render: (r) => <span style={{ display: 'block', textAlign: 'right' }}>{qty(r.qtyReserved)}</span>, width: '110px' },
    { key: 'qtyAvailable', header: 'Kullanılabilir', accessor: (r) => r.qtyAvailable, filterType: 'numberRange', render: (r) => <span className="cell-danger" style={{ display: 'block', textAlign: 'right' }}>{qty(r.qtyAvailable)}</span>, width: '120px' },
    { key: 'minLimit', header: 'Kritik Limit', accessor: (r) => r.minLimit, filterType: 'numberRange', render: (r) => <span style={{ display: 'block', textAlign: 'right' }}>{qty(r.minLimit)}</span>, width: '110px' },
    {
      key: 'qtyOnWay', header: 'Yolda', accessor: (r) => (r.qtyOnWay > 0 ? 'Yolda' : 'Yolda Değil'),
      filterType: 'enum', enumOptions: ['Yolda', 'Yolda Değil'], width: '110px',
      render: (r) => r.qtyOnWay > 0
        ? <span className="status-badge status-approved">{qty(r.qtyOnWay)}</span>
        : <span className="status-badge status-cancelled">YOLDA DEĞİL</span>,
    },
    { key: 'shortageQty', header: 'Eksik Miktar', accessor: (r) => r.shortageQty ?? 0, filterType: 'numberRange', render: (r) => <span className="cell-danger" style={{ display: 'block', textAlign: 'right' }}>{qty(r.shortageQty)}</span>, width: '120px' },
  ]

  const exportCsv = () =>
    exportRowsAsCsv(
      `kritik_stok_alarmi_${new Date().toISOString().slice(0, 10)}.csv`,
      ['Stok Kodu', 'Ürün Adı', 'Depo', 'Fiziki Miktar', 'Rezerve', 'Kullanılabilir', 'Kritik Limit', 'Yolda', 'Eksik Miktar'],
      filteredRows.map((r) => [
        r.stockCode ?? '',
        r.productName,
        r.warehouseName ?? '',
        r.qtyPhysical,
        r.qtyReserved,
        r.qtyAvailable,
        r.minLimit,
        r.qtyOnWay,
        r.shortageQty,
      ]),
    )

  return (
    <div>
      {/* bkz. PROGRESS madde 125 bölüm 2 - Fatura Listesi header deseni: sol başlık, sağ üstte
          "İşlemler" dropdown + primary "Özeti Göster/Gizle" butonu. */}
      <PageHeader
        breadcrumb={['Stok Yönetimi', 'Raporlar', 'Kritik Stok Alarmı']}
        title="Kritik Stok Alarmı Raporu"
        badge={{ icon: AlertOctagon, text: 'Rapor' }}
        actions={
          <div className="no-print" style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <ReportActionsMenu onExcel={exportCsv} />
            <SummaryToggleButton collapsed={summaryCollapsed} onToggle={() => setSummaryCollapsed((v) => !v)} />
          </div>
        }
      />

      {/* bkz. PROGRESS madde 209 - rapor devre dışıyken "veri yok" ile karıştırılmasın. */}
      {alertDisabled && (
        <div className="card" style={{ marginBottom: 'var(--space-4)', display: 'flex', alignItems: 'center', gap: '0.75rem' }}>
          <AlertOctagon size={18} style={{ color: 'var(--color-warning)', flexShrink: 0 }} />
          <span>
            Bu rapor şu anda <strong>kapalı</strong> (Kritik Stok Uyarısı parametresi devre dışı) - aşağıdaki
            liste bu yüzden boş görünüyor.{' '}
            <Link to="/system/control-panel">Sistem Ayarları&apos;ndan açabilirsiniz.</Link>
          </span>
        </div>
      )}

      {/* bkz. PROGRESS madde 125 / yönerge madde 1.3 - camsı ANLIK filtre barı; tablo dışında/üstünde. */}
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
          Kritik Limit Altında Kalanlar
          <select value={belowLimitFilter} onChange={(e) => setBelowLimitFilter(e.target.value as 'ALL' | 'BELOW')}>
            <option value="ALL">Tümü</option>
            <option value="BELOW">Yalnızca limit altındakiler</option>
          </select>
        </label>
        <label>
          Yolda Olanlar
          <select value={onWayFilter} onChange={(e) => setOnWayFilter(e.target.value as 'ALL' | 'ON_WAY' | 'NOT_ON_WAY')}>
            <option value="ALL">Tümü</option>
            <option value="ON_WAY">Yolda olanlar</option>
            <option value="NOT_ON_WAY">Yolda olmayanlar</option>
          </select>
        </label>
        {(warehouseIds.length > 0 || belowLimitFilter !== 'ALL' || onWayFilter !== 'ALL') && (
          <button type="button" className="btn btn-secondary" onClick={clearFilters} title="Filtreleri Temizle">
            <X size={14} /> Temizle
          </button>
        )}
        {loading && <span className="form-hint">Yükleniyor…</span>}
      </div>

      {!summaryCollapsed && (
        <div className="kpi-grid">
          <div className="kpi-card kpi-card-danger">
            <div className="kpi-card-label">
              <AlertOctagon size={12} /> Kritik Seviyedeki Ürünler
            </div>
            <div className="kpi-card-value">{kpi.criticalCount}</div>
          </div>
          <div className="kpi-card kpi-card-warning">
            <div className="kpi-card-label">
              <ShoppingCart size={12} /> Acil Sipariş Edilmeli
            </div>
            <div className="kpi-card-value">{qty(kpi.totalShortage)}</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-blue">
                <Truck size={13} />
              </span>
              Yolda Olan Siparişler
            </div>
            <div className="kpi-card-value">{qty(kpi.totalOnWay)}</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <WarehouseIcon size={13} /> Kritik Depo Sayısı
            </div>
            <div className="kpi-card-value">{kpi.warehouseCount}</div>
          </div>
        </div>
      )}

      <DataTable
        rows={filteredRows}
        columns={columns}
        getRowId={(r) => `${r.productId}-${r.warehouseId ?? 'x'}`}
        searchPlaceholder="Stok kodu veya ürün adı ara…"
        storageKey="table_reorder_alerts_v1"
        emptyMessage="Kritik seviyede ürün bulunamadı."
        actionsWidth="80px"
        renderRowActions={(r) => (
          <button
            type="button"
            className="icon-btn"
            title="Satın Alma Siparişi Oluştur"
            onClick={() =>
              navigate(`/purchases/orders/new?productId=${r.productId}&quantity=${Math.max(0, r.shortageQty ?? 0)}`)
            }
          >
            <ShoppingCart size={16} />
          </button>
        )}
      />
    </div>
  )
}
