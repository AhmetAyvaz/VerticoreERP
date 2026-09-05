import { useEffect, useMemo, useState } from 'react'
import { apiClient } from '../../api/client'
import type { Category, CurrentStockStatusRow, Warehouse } from '../../api/types'
import { AlertTriangle, CheckCircle2, Coins, FileSpreadsheet, Package, Printer } from 'lucide-react'
import { MultiSelectDropdown } from '../../components/MultiSelectDropdown'
import { PageHeader } from '../../components/PageHeader'
import { exportRowsAsCsv, formatMoney } from '../../utils/reportExport'

/**
 * bkz. "STOK RAPORLARI UI/UX VE REFACTORING GELİŞTİRMESİ" master prompt bölüm 1/2.A - Ekran 1
 * (Anlık Stok Durumu), önceki maddede (78) DataTable tabanlı CRUD-liste görünümünden bu ERP'nin
 * KENDİ, önceden kurulu "kurumsal rapor sayfası" desenine (`.kpi-grid`/`.report-toolbar`/
 * `.report-table-scroll` - bkz. AgingAnalysisPage.tsx/B2bSalesAnalysisPage.tsx, madde 69)
 * TAŞINDI. GÖREV'in Tailwind sınıfları (`bg-slate-50`, `grid-cols-4` vb.) BİREBİR kopyalanmadı -
 * bu proje Tailwind KULLANMIYOR (bkz. index.css `.report-toolbar` yorumu, madde 69/72'de AYNI
 * ilkeyle ZATEN belgelenmiş bir kapsam kararı) - GÖRSEL KARŞILIĞI mevcut tasarım sistemi
 * (CSS token'ları) ile uygulanır. Excel/PDF butonları da AYNI şekilde madde 69'da kurulan
 * `exportRowsAsCsv`/`window.print()` desenini kullanır (yeni bir xlsx/pdf kütüphanesi
 * EKLENMEDİ).
 */
export function CurrentStockStatusPage() {
  const [rows, setRows] = useState<CurrentStockStatusRow[]>([])
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [categories, setCategories] = useState<Category[]>([])
  const [loading, setLoading] = useState(false)

  const [search, setSearch] = useState('')
  const [warehouseIds, setWarehouseIds] = useState<number[]>([])
  const [categoryId, setCategoryId] = useState('')
  const [stockState, setStockState] = useState<'ALL' | 'NEGATIVE' | 'POSITIVE'>('ALL')

  const load = () => {
    setLoading(true)
    apiClient
      .get<CurrentStockStatusRow[]>('/api/inventory/reports/current-status')
      .then((res) => setRows(res.data))
      .finally(() => setLoading(false))
  }

  useEffect(() => {
    load()
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((res) => setWarehouses(res.data))
    apiClient.get<Category[]>('/api/inventory/categories').then((res) => setCategories(res.data))
  }, []) // eslint-disable-line react-hooks/exhaustive-deps

  const clearFilters = () => {
    setSearch('')
    setWarehouseIds([])
    setCategoryId('')
    setStockState('ALL')
  }

  const filteredRows = useMemo(() => {
    const term = search.trim().toLowerCase()
    return rows.filter((r) => {
      if (term && !(r.stockCode?.toLowerCase().includes(term) || r.productName.toLowerCase().includes(term))) return false
      if (warehouseIds.length && !(r.warehouseId != null && warehouseIds.includes(r.warehouseId))) return false
      if (categoryId && String(r.categoryId ?? '') !== categoryId) return false
      if (stockState === 'NEGATIVE' && r.qtyAvailable >= 0) return false
      if (stockState === 'POSITIVE' && r.qtyAvailable < 0) return false
      return true
    })
  }, [rows, search, warehouseIds, categoryId, stockState])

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
        r.stockCode ?? '',
        r.productName,
        r.unit ?? '',
        r.warehouseName ?? '',
        r.qtyPhysical,
        r.qtyReserved,
        r.qtyAvailable,
        r.costAvg,
        r.totalValue,
      ]),
    )

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yönetimi', 'Raporlar', 'Anlik Stok Durumu']}
        title="Anlik Stok Durumu Raporu"
        badge={{ icon: Package, text: 'Rapor' }}
      />

      <div className="card">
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
            Urun Kategorisi
            <select value={categoryId} onChange={(e) => setCategoryId(e.target.value)}>
              <option value="">Tumu</option>
              {categories.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.name}
                </option>
              ))}
            </select>
          </label>
          <label>
            Stok Durumu
            <select value={stockState} onChange={(e) => setStockState(e.target.value as typeof stockState)}>
              <option value="ALL">Tumu</option>
              <option value="NEGATIVE">Sadece Ekside Olanlar</option>
              <option value="POSITIVE">Sadece Pozitif</option>
            </select>
          </label>
          <button type="button" className="btn btn-primary" onClick={load} disabled={loading}>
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
              <span className="kpi-card-icon kpi-card-icon-purple">
                <Coins size={13} />
              </span>
              Toplam Stok Degeri
            </div>
            <div className="kpi-card-value">{formatMoney(kpi.totalValue)} TRY</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-blue">
                <Package size={13} />
              </span>
              Toplam Urun Kalemi
            </div>
            <div className="kpi-card-value">{kpi.itemCount}</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-green">
                <CheckCircle2 size={13} />
              </span>
              Kullanilabilir Stok
            </div>
            <div className="kpi-card-value">{qty(kpi.totalAvailable)}</div>
          </div>
          <div className="kpi-card kpi-card-danger">
            <div className="kpi-card-label">
              <AlertTriangle size={12} /> Riskli / Eksiye Dusen Stok
            </div>
            <div className="kpi-card-value">{kpi.riskyCount}</div>
          </div>
        </div>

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
                <th style={{ textAlign: 'right' }}>Ort. Maliyet</th>
                <th style={{ textAlign: 'right' }}>Toplam Deger</th>
              </tr>
            </thead>
            <tbody>
              {filteredRows.length === 0 && (
                <tr>
                  <td colSpan={8} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                    Kayit bulunamadi.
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
                  <td style={{ textAlign: 'right' }} className={r.qtyAvailable < 0 ? 'cell-danger' : undefined}>
                    {qty(r.qtyAvailable)}
                  </td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(r.costAvg)}</td>
                  <td style={{ textAlign: 'right' }}>
                    <strong>{formatMoney(r.totalValue)}</strong>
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
