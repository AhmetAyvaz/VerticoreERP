import { confirmDialog } from '../../components/ConfirmDialog'
import { useEffect, useMemo, useState } from 'react'
import { Building, Zap } from 'lucide-react'
import { apiClient } from '../../api/client'
import type { ChartOfAccount } from '../../api/types'
import { AccountOrTokenPicker } from '../../components/AccountOrTokenPicker'
import { PageHeader } from '../../components/PageHeader'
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
 * Amortisman Tablosu + Dönem Sonu Amortisman Fişi.
 */
export function FixedAssetsPage() {
  const { showNotification } = useNotification()
  const [assets, setAssets] = useState<FixedAsset[]>([])
  const [accounts, setAccounts] = useState<ChartOfAccount[]>([])
  const [form, setForm] = useState<FixedAsset>(emptyAsset)
  const [editingId, setEditingId] = useState<number | null>(null)
  const [schedule, setSchedule] = useState<ScheduleRow[]>([])
  const [scheduleFor, setScheduleFor] = useState<number | null>(null)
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

  const resetForm = () => {
    setForm(emptyAsset)
    setEditingId(null)
  }

  const submit = async () => {
    setSaving(true)
    try {
      if (editingId) await apiClient.put(`/api/accounting/fixed-assets/${editingId}`, form)
      else await apiClient.post('/api/accounting/fixed-assets', form)
      showNotification({ type: 'success', title: 'Kaydedildi', message: `${form.name} demirbaşı ve amortisman planı güncellendi.` })
      resetForm()
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: e.response?.data?.message ?? 'Demirbaş kaydedilemedi' })
    } finally {
      setSaving(false)
    }
  }

  const editAsset = (a: FixedAsset) => {
    setForm({ ...a })
    setEditingId(a.id ?? null)
  }

  const showSchedule = async (id: number) => {
    if (scheduleFor === id) {
      setScheduleFor(null)
      return
    }
    const r = await apiClient.get<ScheduleRow[]>(`/api/accounting/fixed-assets/${id}/schedule`)
    setSchedule(r.data)
    setScheduleFor(id)
  }

  const runDepreciation = async () => {
    if (!await confirmDialog(`${runYear}-${String(runMonth).padStart(2, '0')} dönemi amortisman fişi oluşturulsun mu?`)) return
    try {
      const r = await apiClient.post<{ journalEntryId: number; entryNumber: string }>(
        '/api/accounting/fixed-assets/depreciation-run',
        { year: runYear, month: runMonth },
      )
      showNotification({ type: 'success', title: 'Amortisman Fişi Oluşturuldu', message: `Yevmiye fişi ${r.data.entryNumber || '#' + r.data.journalEntryId}` })
      load()
      if (scheduleFor) showSchedule(scheduleFor)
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

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe Yönetimi', 'İşlemler', 'Duran Varlık & Amortisman']}
        title="Duran Varlık & Amortisman"
        badge={{ icon: Building, text: '252-257' }}
      />

      <div className="card">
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

        <h4>{editingId ? 'Demirbaş Düzenle' : 'Yeni Demirbaş'}</h4>
        <div className="form-grid-2">
          <label>Demirbaş Kodu<input value={form.assetCode} onChange={(e) => setForm({ ...form, assetCode: e.target.value })} /></label>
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
        </div>

        <h4 style={{ marginTop: 'var(--space-4)' }}>Hesaplar (opsiyonel)</h4>
        <div className="form-grid-2">
          <label>
            Varlık Hesabı (255.xx)
            <AccountOrTokenPicker
              accounts={accounts}
              tokens={[]}
              value={form.assetAccount ?? ''}
              onChange={(code) => setForm({ ...form, assetAccount: code })}
              placeholder="Varsayılan: 255.01"
            />
          </label>
          <label>
            Birikmiş Amortisman Hesabı (257.xx)
            <AccountOrTokenPicker
              accounts={accounts}
              tokens={[]}
              value={form.accumDeprAccount ?? ''}
              onChange={(code) => setForm({ ...form, accumDeprAccount: code })}
              placeholder="Varsayılan: 257.01"
            />
          </label>
          <label>
            Amortisman Gideri Hesabı (770.xx)
            <AccountOrTokenPicker
              accounts={accounts}
              tokens={[]}
              value={form.expenseAccount ?? ''}
              onChange={(code) => setForm({ ...form, expenseAccount: code })}
              placeholder="Varsayılan: 770.20"
            />
          </label>
        </div>
        <div style={{ marginTop: 'var(--space-3)' }}>
          <button type="button" className="btn btn-primary" onClick={submit} disabled={saving || !form.assetCode || !form.name}>
            {editingId ? 'Güncelle' : 'Ekle'}
          </button>
          {editingId && <button type="button" className="btn btn-secondary" style={{ marginLeft: '0.5rem' }} onClick={resetForm}>İptal</button>}
        </div>

        <h4 style={{ marginTop: 'var(--space-5)' }}>Duran Varlıklar</h4>
        <div className="report-table-scroll">
          <table className="items-table">
            <thead>
              <tr>
                <th>Kod</th><th>Ad</th><th>Aktife Giriş</th><th style={{ textAlign: 'right' }}>Maliyet</th>
                <th>Yöntem</th><th style={{ textAlign: 'right' }}>Birikmiş Amort.</th><th style={{ textAlign: 'right' }}>Net Defter</th>
                <th>Durum</th><th className="no-print"></th>
              </tr>
            </thead>
            <tbody>
              {assets.length === 0 && (
                <tr><td colSpan={9} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Kayıtlı demirbaş yok.</td></tr>
              )}
              {assets.map((a) => (
                <tr key={a.id}>
                  <td>{a.assetCode}</td>
                  <td>{a.name}</td>
                  <td>{a.acquisitionDate}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(a.acquisitionCost)}</td>
                  <td>{a.method === 'STRAIGHT_LINE' ? 'Eşit Tutarlı' : 'Azalan Bakiyeler'}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(a.accumulatedDepreciation ?? 0)}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(a.bookValue ?? a.acquisitionCost)}</td>
                  <td>{a.status}</td>
                  <td className="no-print">
                    <button type="button" className="btn btn-secondary btn-sm" onClick={() => editAsset(a)}>Düzenle</button>{' '}
                    <button type="button" className="btn btn-secondary btn-sm" onClick={() => a.id && showSchedule(a.id)}>
                      {scheduleFor === a.id ? 'Planı Gizle' : 'Plan'}
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>

        {scheduleFor && (
          <div className="report-table-scroll" style={{ marginTop: 'var(--space-3)' }}>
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
          </div>
        )}

        <h4 style={{ marginTop: 'var(--space-5)' }}>Dönem Sonu Amortisman Fişi</h4>
        <div className="report-toolbar">
          <label>Yıl<input type="number" value={runYear} onChange={(e) => setRunYear(Number(e.target.value))} style={{ width: '90px' }} /></label>
          <label>Ay<input type="number" min={1} max={12} value={runMonth} onChange={(e) => setRunMonth(Number(e.target.value))} style={{ width: '70px' }} /></label>
          <button type="button" className="btn btn-primary" onClick={runDepreciation}>
            <Zap size={14} /> Amortisman Fişi Oluştur
          </button>
        </div>
      </div>
    </div>
  )
}
