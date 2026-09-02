import { useEffect, useMemo, useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { ReorderAlertRow, Warehouse } from '../../api/types'
import {
  AlertOctagon,
  ChevronDown,
  ChevronsDownUp,
  ChevronsUpDown,
  FileSpreadsheet,
  Printer,
  ShoppingCart,
  Truck,
  Warehouse as WarehouseIcon,
  X,
} from 'lucide-react'
import { MultiSelectDropdown } from '../../components/MultiSelectDropdown'
import { PageHeader } from '../../components/PageHeader'
import { PortalMenu } from '../../components/PortalMenu'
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

  const [search, setSearch] = useState('')
  const [warehouseIds, setWarehouseIds] = useState<number[]>([])
  // bkz. PROGRESS madde 124 bölüm 5 - ek filtreler + daraltılabilir özet + İşlemler dropdown.
  const [belowLimitFilter, setBelowLimitFilter] = useState<'ALL' | 'BELOW'>('ALL')
  const [onWayFilter, setOnWayFilter] = useState<'ALL' | 'ON_WAY' | 'NOT_ON_WAY'>('ALL')
  // bkz. PROGRESS madde 125 bölüm 2 - özet kutuları VARSAYILAN KAPALI gelir.
  const [summaryCollapsed, setSummaryCollapsed] = useState(true)
  const [actionsOpen, setActionsOpen] = useState(false)
  const actionsRef = useRef<HTMLButtonElement>(null)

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
  }, []) // eslint-disable-line react-hooks/exhaustive-deps

  const clearFilters = () => {
    setSearch('')
    setWarehouseIds([])
    setBelowLimitFilter('ALL')
    setOnWayFilter('ALL')
  }

  const filteredRows = useMemo(() => {
    const term = search.trim().toLowerCase()
    return rows.filter((r) => {
      if (term && !(r.stockCode?.toLowerCase().includes(term) || r.productName.toLowerCase().includes(term))) return false
      if (warehouseIds.length && !(r.warehouseId != null && warehouseIds.includes(r.warehouseId))) return false
      if (belowLimitFilter === 'BELOW' && !(r.qtyAvailable < r.minLimit)) return false
      if (onWayFilter === 'ON_WAY' && !(r.qtyOnWay > 0)) return false
      if (onWayFilter === 'NOT_ON_WAY' && r.qtyOnWay > 0) return false
      return true
    })
  }, [rows, search, warehouseIds, belowLimitFilter, onWayFilter])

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
        breadcrumb={['Stok Yonetimi', 'Raporlar', 'Kritik Stok Alarmi']}
        title="Kritik Stok Alarmi Raporu"
        badge={{ icon: AlertOctagon, text: 'Rapor' }}
        actions={
          <div className="no-print" style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <button ref={actionsRef} type="button" className="btn btn-secondary" onClick={() => setActionsOpen((v) => !v)}>
              İşlemler <ChevronDown size={14} />
            </button>
            <PortalMenu open={actionsOpen} anchorRef={actionsRef} onClose={() => setActionsOpen(false)} align="right" minWidth={200}>
              <button type="button" className="dropdown-item" onClick={() => { setActionsOpen(false); exportCsv() }}>
                <FileSpreadsheet size={14} /> Excel'e Aktar
              </button>
              <button type="button" className="dropdown-item" onClick={() => { setActionsOpen(false); window.print() }}>
                <Printer size={14} /> PDF İndir
              </button>
              <button type="button" className="dropdown-item" onClick={() => { setActionsOpen(false); window.print() }}>
                <Printer size={14} /> Yazdır
              </button>
            </PortalMenu>
            <button type="button" className="btn btn-primary" onClick={() => setSummaryCollapsed((v) => !v)}>
              {summaryCollapsed ? <ChevronsUpDown size={15} /> : <ChevronsDownUp size={15} />}
              {summaryCollapsed ? ' Özeti Göster' : ' Özeti Gizle'}
            </button>
          </div>
        }
      />

      <div className="card">
        {/* bkz. PROGRESS madde 125 bölüm 2 - camsı filtre barı; "Getir" butonu KALDIRILDI, filtreleme
            anlık (client-side `filteredRows`). Ürün Ara / Depo / Kritik Limit / Yolda / Temizle. */}
        <div className="report-toolbar">
          <label>
            Urun Ara
            <input type="text" placeholder="Stok kodu veya urun adi..." value={search} onChange={(e) => setSearch(e.target.value)} />
          </label>
          <label>
            Depo Secimi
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
          <button type="button" className="btn btn-secondary" onClick={clearFilters} title="Filtreleri Temizle">
            <X size={14} /> Filtreleri Temizle
          </button>
          {loading && <span className="form-hint">Yükleniyor…</span>}
        </div>

        {!summaryCollapsed && (
        <div className="kpi-grid" style={{ marginTop: '0.75rem' }}>
          <div className="kpi-card kpi-card-danger">
            <div className="kpi-card-label">
              <AlertOctagon size={12} /> Kritik Seviyedeki Urunler
            </div>
            <div className="kpi-card-value">{kpi.criticalCount}</div>
          </div>
          <div className="kpi-card kpi-card-warning">
            <div className="kpi-card-label">
              <ShoppingCart size={12} /> Acil Siparis Edilmeli
            </div>
            <div className="kpi-card-value">{qty(kpi.totalShortage)}</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-blue">
                <Truck size={13} />
              </span>
              Yolda Olan Siparisler
            </div>
            <div className="kpi-card-value">{qty(kpi.totalOnWay)}</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <WarehouseIcon size={13} /> Kritik Depo Sayisi
            </div>
            <div className="kpi-card-value">{kpi.warehouseCount}</div>
          </div>
        </div>
        )}

        <div className="report-table-scroll">
          <table className="items-table">
            <thead>
              <tr>
                <th>Stok Kodu</th>
                <th>Urun Adi</th>
                <th>Depo</th>
                <th style={{ textAlign: 'right' }}>Fiziki Miktar</th>
                <th style={{ textAlign: 'right' }}>Rezerve</th>
                <th style={{ textAlign: 'right' }}>Kullanilabilir Stok</th>
                <th style={{ textAlign: 'right' }}>Kritik Limit</th>
                <th style={{ textAlign: 'center' }}>Yolda</th>
                <th style={{ textAlign: 'right' }}>Eksik Miktar</th>
                <th className="no-print" style={{ textAlign: 'center' }}>
                  Islemler
                </th>
              </tr>
            </thead>
            <tbody>
              {filteredRows.length === 0 && (
                <tr>
                  <td colSpan={10} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                    Kritik seviyede urun bulunamadi.
                  </td>
                </tr>
              )}
              {filteredRows.map((r) => (
                <tr key={r.productId}>
                  <td>{r.stockCode ?? '-'}</td>
                  <td>{r.productName}</td>
                  <td>{r.warehouseName ?? '-'}</td>
                  <td style={{ textAlign: 'right' }}>{qty(r.qtyPhysical)}</td>
                  <td style={{ textAlign: 'right' }}>{qty(r.qtyReserved)}</td>
                  <td className="cell-danger" style={{ textAlign: 'right' }}>
                    {qty(r.qtyAvailable)}
                  </td>
                  <td style={{ textAlign: 'right' }}>{qty(r.minLimit)}</td>
                  <td style={{ textAlign: 'center' }}>
                    {r.qtyOnWay > 0 ? (
                      <span className="status-badge status-approved">{qty(r.qtyOnWay)}</span>
                    ) : (
                      <span className="status-badge status-cancelled">YOLDA DEGIL</span>
                    )}
                  </td>
                  <td className="cell-danger" style={{ textAlign: 'right' }}>
                    {qty(r.shortageQty)}
                  </td>
                  <td className="no-print" style={{ textAlign: 'center' }}>
                    {/* bkz. PROGRESS madde 123 bölüm 4 - eskiden "Sipariş Oluştur" metni + yanlışlıkla
                     * Alış Faturası ekranına (`/purchases/invoices/form`) yönlendiriyordu. Artık şık,
                     * ikon-only buton doğrudan Satın Alma Siparişi formuna eksik miktar önceden
                     * doldurulmuş olarak gider (bkz. OrderFormPage `?productId=&quantity=`). */}
                    <button
                      type="button"
                      className="icon-btn"
                      title="Satın Alma Siparişi Oluştur"
                      onClick={() =>
                        navigate(
                          `/purchases/orders/new?productId=${r.productId}&quantity=${Math.max(0, r.shortageQty ?? 0)}`,
                        )
                      }
                    >
                      <ShoppingCart size={16} />
                    </button>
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
