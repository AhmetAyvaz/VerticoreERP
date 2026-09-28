import { confirmDialog } from '../../components/ConfirmDialog'
import { useEffect, useMemo, useState } from 'react'
import { Building, CalendarRange, Zap } from 'lucide-react'
import { apiClient } from '../../api/client'
import type { ChartOfAccount } from '../../api/types'
import { AccountOrTokenPicker } from '../../components/AccountOrTokenPicker'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Drawer } from '../../components/Drawer'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { IfPageAction } from '../../components/PermissionGuard'
import { SummaryToggleButton } from '../../components/SummaryToggleButton'
import { useNotification } from '../../layout/NotificationContext'
import { formatMoney } from '../../utils/reportExport'
import { DateField } from '../../components/DateField'

interface FixedAsset {
  id?: number
  assetCode: string
  name: string
  category?: string
  acquisitionDate: string
  acquisitionCost: number
  salvageValue: number
  usefulLifeYears: number
  method: 'STRAIGHT_LINE' | 'DECLINING_BALANCE'
  decliningRate?: number | null
  proRataFirstYear?: boolean
  depreciationBasis?: 'VUK' | 'TFRS'
  // bkz. PROGRESS madde 239 FAZ 1 - bu 3 alan backend'de (FixedAsset entity) ZATEN vardı ve
  // DepreciationService#postPeriod artık BUNLARI okuyor (madde 235/238'in "hesaba göre merge"
  // deseniyle) - ama form bugüne kadar bunları hiç GÖSTERMİYORDU, kullanıcı fiilen hiçbir zaman
  // değiştiremiyordu. Boş bırakılırsa backend kendi varsayılanını (255.01/257.01/770.20) kullanır.
  assetAccount?: string
  accumDeprAccount?: string
  expenseAccount?: string
  accumulatedDepreciation?: number
  bookValue?: number
  status?: string
}

interface ScheduleRow {
  periodYear: number
  periodMonth: number
  depreciationAmount: number
  accumulatedAfter: number
  bookValueAfter: number
  posted: boolean
}

const emptyAsset: FixedAsset = {
  assetCode: '',
  name: '',
  acquisitionDate: new Date().toISOString().slice(0, 10),
  acquisitionCost: 0,
  salvageValue: 0,
  usefulLifeYears: 5,
  method: 'STRAIGHT_LINE',
  proRataFirstYear: false,
}

/**
 * bkz. PROGRESS madde 133 FAZ B ([TC-MIZAN-008 / TC-EKRAN-008]) - Duran Varlık Kartları +
 * Amortisman Tablosu + Dönem Sonu Amortisman Fişi. Ekran standardı (docs/EKRAN_STANDARDI.md):
 * liste + başlık eylemleri; ekleme/düzenleme ve dönem sonu fişi modalda, amortisman planı çekmecede.
 */
export function FixedAssetsPage() {
  const { showNotification } = useNotification()
  const [assets, setAssets] = useState<FixedAsset[]>([])
  const [accounts, setAccounts] = useState<ChartOfAccount[]>([])
  const [form, setForm] = useState<FixedAsset>(emptyAsset)
  const [editingId, setEditingId] = useState<number | null>(null)
  const [formOpen, setFormOpen] = useState(false)
  const [runOpen, setRunOpen] = useState(false)
  const [summaryCollapsed, setSummaryCollapsed] = useState(true)
  const [schedule, setSchedule] = useState<ScheduleRow[]>([])
  const [scheduleAsset, setScheduleAsset] = useState<FixedAsset | null>(null)
  const now = new Date()
  const [runYear, setRunYear] = useState(now.getFullYear())
  const [runMonth, setRunMonth] = useState(now.getMonth() + 1)
  const [saving, setSaving] = useState(false)

  const load = () => {
    apiClient.get<FixedAsset[]>('/api/accounting/fixed-assets').then((r) => setAssets(r.data))
  }
  useEffect(load, [])
  useEffect(() => {
    apiClient.get<ChartOfAccount[]>('/api/accounting/chart-of-accounts').then((r) => setAccounts(r.data))
  }, [])

  const openNew = () => {
    setForm(emptyAsset)
    setEditingId(null)
    setFormOpen(true)
  }

  const editAsset = (a: FixedAsset) => {
    setForm({ ...a })
    setEditingId(a.id ?? null)
    setFormOpen(true)
  }

  const submit = async () => {
    setSaving(true)
    try {
      if (editingId) await apiClient.put(`/api/accounting/fixed-assets/${editingId}`, form)
      else await apiClient.post('/api/accounting/fixed-assets', form)
      showNotification({ type: 'success', title: 'Kaydedildi', message: `${form.name} demirbaşı ve amortisman planı güncellendi.` })
      setFormOpen(false)
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: e.response?.data?.message ?? 'Demirbaş kaydedilemedi' })
    } finally {
      setSaving(false)
    }
  }

  const openSchedule = async (a: FixedAsset) => {
    if (!a.id) return
    const r = await apiClient.get<ScheduleRow[]>(`/api/accounting/fixed-assets/${a.id}/schedule`)
    setSchedule(r.data)
    setScheduleAsset(a)
  }

  const runDepreciation = async () => {
    if (!await confirmDialog(`${runYear}-${String(runMonth).padStart(2, '0')} dönemi amortisman fişi oluşturulsun mu?`)) return
    try {
      const r = await apiClient.post<{ journalEntryId: number; entryNumber: string }>(
        '/api/accounting/fixed-assets/depreciation-run',
        { year: runYear, month: runMonth },
      )
      showNotification({ type: 'success', title: 'Amortisman Fişi Oluşturuldu', message: `Yevmiye fişi ${r.data.entryNumber || '#' + r.data.journalEntryId}` })
      setRunOpen(false)
      load()
      if (scheduleAsset) openSchedule(scheduleAsset)
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Oluşturulamadı', message: e.response?.data?.message ?? 'Amortisman fişi oluşturulamadı' })
    }
  }

  const kpi = useMemo(() => {
    const totalCost = assets.reduce((s, a) => s + Number(a.acquisitionCost), 0)
    const totalAccum = assets.reduce((s, a) => s + Number(a.accumulatedDepreciation ?? 0), 0)
    return { totalCost, totalAccum, netBook: totalCost - totalAccum }
  }, [assets])

  const columns: ColumnDef<FixedAsset>[] = [
    {
      key: 'assetCode',
      header: 'Kod',
      accessor: (a) => a.assetCode,
      filterType: 'text',
      width: 'minmax(120px, 0.8fr)',
      render: (a) => (
        <button type="button" className="doc-number-badge" onClick={() => editAsset(a)}>
          {a.assetCode}
        </button>
      ),
    },
    { key: 'name', header: 'Ad', accessor: (a) => a.name, filterType: 'text', width: 'minmax(160px, 1.4fr)' },
    { key: 'category', header: 'Kategori', accessor: (a) => a.category ?? '', filterType: 'text' },
    { key: 'acquisitionDate', header: 'Aktife Giriş', accessor: (a) => a.acquisitionDate, filterType: 'dateRange' },
    {
      key: 'acquisitionCost',
      header: 'Maliyet',
      accessor: (a) => a.acquisitionCost,
      filterType: 'numberRange',
      render: (a) => formatMoney(a.acquisitionCost),
    },
    {
      key: 'method',
      header: 'Yöntem',
      accessor: (a) => (a.method === 'STRAIGHT_LINE' ? 'Eşit Tutarlı' : 'Azalan Bakiyeler'),
      filterType: 'enum',
      enumOptions: ['Eşit Tutarlı', 'Azalan Bakiyeler'],
    },
    {
      key: 'accumulatedDepreciation',
      header: 'Birikmiş Amort.',
      accessor: (a) => a.accumulatedDepreciation ?? 0,
      filterType: 'numberRange',
      render: (a) => formatMoney(a.accumulatedDepreciation ?? 0),
    },
    {
      key: 'bookValue',
      header: 'Net Defter',
      accessor: (a) => a.bookValue ?? a.acquisitionCost,
      filterType: 'numberRange',
      render: (a) => formatMoney(a.bookValue ?? a.acquisitionCost),
    },
    {
      key: 'status',
      header: 'Durum',
      accessor: (a) => a.status ?? '',
      filterType: 'enum',
      enumOptions: [...new Set(assets.map((a) => a.status ?? '').filter(Boolean))],
      render: (a) => <span className="status-badge status-default">{a.status}</span>,
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe Yönetimi', 'İşlemler', 'Duran Varlık & Amortisman']}
        title="Duran Varlık & Amortisman"
        badge={{ icon: Building, text: `${assets.length} Demirbaş` }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <SummaryToggleButton collapsed={summaryCollapsed} onToggle={() => setSummaryCollapsed((v) => !v)} />
            <IfPageAction action="CREATE">
              <button type="button" className="btn btn-secondary" onClick={() => setRunOpen(true)}>
                <Zap size={14} /> Dönem Sonu Amortisman Fişi
              </button>
              <button type="button" className="btn btn-primary" onClick={openNew}>
                + Yeni Demirbaş Ekle
              </button>
            </IfPageAction>
          </div>
        }
      />

      {!summaryCollapsed && (
        <div className="kpi-grid">
          <div className="kpi-card">
            <div className="kpi-card-label">Toplam Maliyet</div>
            <div className="kpi-card-value">{formatMoney(kpi.totalCost)} TL</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">Birikmiş Amortisman</div>
            <div className="kpi-card-value">{formatMoney(kpi.totalAccum)} TL</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">Net Defter Değeri</div>
            <div className="kpi-card-value">{formatMoney(kpi.netBook)} TL</div>
          </div>
        </div>
      )}

      <DataTable
        rows={assets}
        columns={columns}
        getRowId={(a) => a.id ?? a.assetCode}
        searchPlaceholder="Demirbaş ara..."
        storageKey="table_fixed_assets_v1"
        emptyMessage="Kayıtlı demirbaş yok."
        onEdit={editAsset}
        renderRowActions={(a) => (
          <button type="button" title="Amortisman Planı" onClick={() => openSchedule(a)}>
            <CalendarRange size={16} />
          </button>
        )}
      />

      {formOpen && (
        <Modal title={editingId ? 'Demirbaş Düzenle' : 'Yeni Demirbaş'} onClose={() => setFormOpen(false)} wide>
          <div className="form-grid-2">
            <label>Demirbaş Kodu<input value={form.assetCode} placeholder="Boşsa otomatik verilir" onChange={(e) => setForm({ ...form, assetCode: e.target.value })} /></label>
            <label>Ad<input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} /></label>
            <label>Kategori<input value={form.category ?? ''} onChange={(e) => setForm({ ...form, category: e.target.value })} /></label>
            <label>Aktife Giriş Tarihi<DateField value={form.acquisitionDate} onChange={(e) => setForm({ ...form, acquisitionDate: e.target.value })} /></label>
            <label>Maliyet Bedeli<input type="number" step="0.01" value={form.acquisitionCost} onChange={(e) => setForm({ ...form, acquisitionCost: Number(e.target.value) })} /></label>
            <label>
              Amortisman Esası
              <select value={form.depreciationBasis ?? 'VUK'} onChange={(e) => setForm({ ...form, depreciationBasis: e.target.value as 'VUK' | 'TFRS' })}>
                <option value="VUK">VUK (yıllık, mali yıl)</option>
                <option value="TFRS">TFRS (aylık kıst)</option>
              </select>
            </label>
            {form.depreciationBasis === 'TFRS' && (
              <label>Hurda Değeri<input type="number" step="0.01" value={form.salvageValue} onChange={(e) => setForm({ ...form, salvageValue: Number(e.target.value) })} /></label>
            )}
            <label>Faydalı Ömür (yıl)<input type="number" min={1} value={form.usefulLifeYears} onChange={(e) => setForm({ ...form, usefulLifeYears: Number(e.target.value) })} /></label>
            <label>
              Yöntem
              <select value={form.method} onChange={(e) => setForm({ ...form, method: e.target.value as FixedAsset['method'] })}>
                <option value="STRAIGHT_LINE">Eşit Tutarlı (Normal)</option>
                <option value="DECLINING_BALANCE">Azalan Bakiyeler</option>
              </select>
            </label>
            {form.method === 'DECLINING_BALANCE' && (
              <label>Azalan Bakiyeler Oranı % (boş = 2×normal, max %50)<input type="number" step="0.001" value={form.decliningRate ?? ''} onChange={(e) => setForm({ ...form, decliningRate: e.target.value === '' ? null : Number(e.target.value) })} /></label>
            )}
            <label>
              Kıst Amortisman (binek oto)
              <select value={form.proRataFirstYear ? '1' : '0'} onChange={(e) => setForm({ ...form, proRataFirstYear: e.target.value === '1' })}>
                <option value="0">Hayır</option>
                <option value="1">Evet</option>
              </select>
            </label>
            <label>
              Varlık Hesabı (255.xx)
              <AccountOrTokenPicker accounts={accounts} tokens={[]} value={form.assetAccount ?? ''} onChange={(code) => setForm({ ...form, assetAccount: code })} placeholder="Varsayılan: 255.01" />
            </label>
            <label>
              Birikmiş Amortisman Hesabı (257.xx)
              <AccountOrTokenPicker accounts={accounts} tokens={[]} value={form.accumDeprAccount ?? ''} onChange={(code) => setForm({ ...form, accumDeprAccount: code })} placeholder="Varsayılan: 257.01" />
            </label>
            <label>
              Amortisman Gideri Hesabı (770.xx)
              <AccountOrTokenPicker accounts={accounts} tokens={[]} value={form.expenseAccount ?? ''} onChange={(code) => setForm({ ...form, expenseAccount: code })} placeholder="Varsayılan: 770.20" />
            </label>
          </div>
          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={() => setFormOpen(false)}>Vazgeç</button>
            <button type="button" className="btn btn-primary" onClick={submit} disabled={saving || !form.name}>
              {editingId ? 'Güncelle' : 'Kaydet'}
            </button>
          </div>
        </Modal>
      )}

      {runOpen && (
        <Modal title="Dönem Sonu Amortisman Fişi" onClose={() => setRunOpen(false)}>
          <div className="form-grid-2">
            <label>Yıl<input type="number" value={runYear} onChange={(e) => setRunYear(Number(e.target.value))} /></label>
            <label>Ay<input type="number" min={1} max={12} value={runMonth} onChange={(e) => setRunMonth(Number(e.target.value))} /></label>
          </div>
          <p className="form-hint">Seçilen dönem için tüm aktif demirbaşların amortisman tutarı tek yevmiye fişi olarak işlenir.</p>
          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={() => setRunOpen(false)}>Vazgeç</button>
            <button type="button" className="btn btn-primary" onClick={runDepreciation}>
              <Zap size={14} /> Fişi Oluştur
            </button>
          </div>
        </Modal>
      )}

      {scheduleAsset && (
        <Drawer title={`Amortisman Planı - ${scheduleAsset.assetCode} ${scheduleAsset.name}`} onClose={() => setScheduleAsset(null)} width="640px">
          <table className="items-table">
            <thead>
              <tr><th>Dönem</th><th style={{ textAlign: 'right' }}>Amortisman</th><th style={{ textAlign: 'right' }}>Birikmiş</th><th style={{ textAlign: 'right' }}>Net Defter</th><th style={{ textAlign: 'center' }}>Durum</th></tr>
            </thead>
            <tbody>
              {schedule.map((r, i) => (
                <tr key={i}>
                  <td>{r.periodYear}-{String(r.periodMonth).padStart(2, '0')}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(r.depreciationAmount)}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(r.accumulatedAfter)}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(r.bookValueAfter)}</td>
                  <td style={{ textAlign: 'center' }}>
                    <span className={`status-badge ${r.posted ? 'status-approved' : 'status-pending'}`}>{r.posted ? 'AKTARILDI' : 'BEKLIYOR'}</span>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </Drawer>
      )}
    </div>
  )
}
