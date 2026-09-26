import { confirmDialog } from '../../components/ConfirmDialog'
import { Ban, CalendarSearch, Coins, History, RefreshCw, Settings } from 'lucide-react'
import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Drawer } from '../../components/Drawer'
import { HeaderActionsMenu } from '../../components/HeaderActionsMenu'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { useSystemSettings } from '../../layout/SystemSettingsContext'
import { DateField } from '../../components/DateField'
import { displayCellText, todayLocalDate } from '../../utils/date'
import { IfPageAction } from '../../components/PermissionGuard'

interface CurrencyRow {
  id: number
  code: string
  name: string
  symbol?: string
  tracked: boolean
  systemCurrency: boolean
  rateDate?: string
  forexSelling?: number
  forexBuying?: number
  banknoteBuying?: number
  banknoteSelling?: number
}

interface HistoryRow {
  id?: number
  currencyCode: string
  rateDate: string
  sellingRate: number
  buyingRate?: number
  effectiveBuying?: number
  effectiveSelling?: number
}

const fmt = (n?: number) => (n == null ? '-' : n.toLocaleString('tr-TR', { minimumFractionDigits: 4, maximumFractionDigits: 4 }))

/**
 * bkz. PROGRESS madde 135 ([TC-DOVIZ-002/003/008]) + madde 144/2 - Dinamik Döviz Kur Yönetimi.
 * Manuel kur girişi KALDIRILDI: kurlar %100 TCMB otomasyonu ile gelir (scheduler 15:30 + 00:01,
 * + "Şimdi Senkronize Et"). Bu ekran takip edilen para birimlerini yönetir (ekle / pasife al)
 * ve güncel + geçmiş kurları gösterir.
 */
export function ExchangeRatesPage() {
  const { showNotification } = useNotification()
  const [currencies, setCurrencies] = useState<CurrencyRow[]>([])
  const [history, setHistory] = useState<HistoryRow[]>([])
  const [syncing, setSyncing] = useState(false)
  const [addOpen, setAddOpen] = useState(false)
  const [historyOpen, setHistoryOpen] = useState(false)
  const [policyOpen, setPolicyOpen] = useState(false)
  const [addCode, setAddCode] = useState('')
  // bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm H - "Belirli Tarih İçin Çek".
  const [dateSyncOpen, setDateSyncOpen] = useState(false)
  const [dateSyncDate, setDateSyncDate] = useState(() => todayLocalDate())
  const [dateSyncing, setDateSyncing] = useState(false)

  const load = () => {
    apiClient.get<CurrencyRow[]>('/api/exchange-rates/currencies').then((r) => setCurrencies(r.data))
    apiClient.get<HistoryRow[]>('/api/exchange-rates', { params: { days: 90 } }).then((r) => setHistory(r.data))
  }
  useEffect(() => { load() }, [])

  const tracked = currencies.filter((c) => c.tracked)
  const untracked = currencies.filter((c) => !c.tracked && !c.systemCurrency)

  const syncNow = async () => {
    setSyncing(true)
    try {
      const { data } = await apiClient.post<{ message?: string }>('/api/exchange-rates/sync')
      showNotification({ type: 'success', title: 'Senkronizasyon', message: data.message ?? 'TCMB kurları güncellendi.' })
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Senkronize edilemedi' })
    } finally {
      setSyncing(false)
    }
  }

  const addTracked = async () => {
    if (!addCode) return
    try {
      const { data } = await apiClient.post<{ sync?: string }>(`/api/exchange-rates/currencies/${addCode}/track`)
      showNotification({ type: 'success', title: 'Eklendi', message: `${addCode} takibe alındı. ${data.sync ?? ''}` })
      setAddOpen(false); setAddCode(''); load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Eklenemedi' })
    }
  }

  const syncForDate = async () => {
    if (!dateSyncDate) return
    setDateSyncing(true)
    try {
      const { data } = await apiClient.post<{ message?: string }>(`/api/exchange-rates/sync/${dateSyncDate}`)
      showNotification({ type: 'success', title: 'Senkronizasyon', message: data.message ?? `${dateSyncDate} için TCMB kurları güncellendi.` })
      setDateSyncOpen(false)
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Senkronize edilemedi' })
    } finally {
      setDateSyncing(false)
    }
  }

  const untrack = async (c: CurrencyRow) => {
    if (!await confirmDialog(`${c.code} (${c.name}) kullanımdan kaldırılsın mı? Geçmiş kayıtlar korunur.`)) return
    try {
      const { data } = await apiClient.post<{ message?: string }>(`/api/exchange-rates/currencies/${c.code}/untrack`)
      showNotification({ type: 'info', title: 'Pasife Alındı', message: data.message ?? 'Para birimi pasife alındı.' })
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Kaldırılamadı' })
    }
  }

  const trackedRows = tracked.filter((c) => c.code.toUpperCase() !== 'TRY')
  const rows: CurrencyRow[] = [
    { id: 0, code: 'TRY', name: 'Türk Lirası (sistem)', tracked: true, systemCurrency: true, forexBuying: 1, forexSelling: 1, banknoteBuying: 1, banknoteSelling: 1 },
    ...trackedRows,
  ]

  const columns: ColumnDef<CurrencyRow>[] = [
    { key: 'code', header: 'Kod', accessor: (c) => c.code, filterType: 'text', width: '110px', render: (c) => <span className="doc-number-badge">{c.code}</span> },
    { key: 'name', header: 'Para Birimi', accessor: (c) => c.name, filterType: 'text' },
    {
      key: 'rateDate',
      header: 'Kur Tarihi',
      accessor: (c) => c.rateDate ?? '',
      filterType: 'dateRange',
      render: (c) => (c.systemCurrency ? '-' : c.rateDate ? displayCellText(c.rateDate) : <span style={{ color: 'var(--color-text-muted)' }}>henüz çekilmedi</span>),
    },
    { key: 'forexBuying', header: 'Döviz Alış', accessor: (c) => c.forexBuying ?? 0, filterType: 'numberRange', render: (c) => fmt(c.forexBuying) },
    { key: 'forexSelling', header: 'Döviz Satış', accessor: (c) => c.forexSelling ?? 0, filterType: 'numberRange', render: (c) => fmt(c.forexSelling) },
    { key: 'banknoteBuying', header: 'Efektif Alış', accessor: (c) => c.banknoteBuying ?? 0, filterType: 'numberRange', render: (c) => fmt(c.banknoteBuying) },
    { key: 'banknoteSelling', header: 'Efektif Satış', accessor: (c) => c.banknoteSelling ?? 0, filterType: 'numberRange', render: (c) => fmt(c.banknoteSelling) },
  ]

  const historyColumns: ColumnDef<HistoryRow>[] = [
    { key: 'rateDate', header: 'Tarih', accessor: (r) => r.rateDate, filterType: 'dateRange', render: (r) => displayCellText(r.rateDate) },
    { key: 'currencyCode', header: 'Döviz', accessor: (r) => r.currencyCode, filterType: 'text', render: (r) => <span className="doc-number-badge">{r.currencyCode}</span> },
    { key: 'buyingRate', header: 'Döviz Alış', accessor: (r) => r.buyingRate ?? 0, filterType: 'numberRange', render: (r) => fmt(r.buyingRate) },
    { key: 'sellingRate', header: 'Döviz Satış', accessor: (r) => r.sellingRate, filterType: 'numberRange', render: (r) => fmt(r.sellingRate) },
    { key: 'effectiveBuying', header: 'Efektif Alış', accessor: (r) => r.effectiveBuying ?? 0, filterType: 'numberRange', render: (r) => fmt(r.effectiveBuying) },
    { key: 'effectiveSelling', header: 'Efektif Satış', accessor: (r) => r.effectiveSelling ?? 0, filterType: 'numberRange', render: (r) => fmt(r.effectiveSelling) },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Sistem', 'Kurulum', 'Döviz Kurları']}
        title="Döviz Kurları"
        badge={{ icon: Coins, text: 'TCMB Otomasyonu · Günlük 15:30 & 00:01' }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <HeaderActionsMenu
              items={[
                { key: 'sync', label: syncing ? 'Senkronize ediliyor…' : 'Kurları Şimdi Senkronize Et', icon: <RefreshCw size={14} />, onClick: syncNow, disabled: syncing },
                { key: 'date', label: 'Belirli Tarih İçin Çek', icon: <CalendarSearch size={14} />, onClick: () => setDateSyncOpen(true) },
                { key: 'history', label: 'Kur Geçmişi (Son 90 Gün)', icon: <History size={14} />, onClick: () => setHistoryOpen(true) },
                { key: 'policy', label: 'Kur Politikası', icon: <Settings size={14} />, onClick: () => setPolicyOpen(true) },
              ]}
            />
            <IfPageAction action="CREATE">
              <button type="button" className="btn btn-primary" onClick={() => setAddOpen(true)}>
                + Para Birimi Ekle
              </button>
            </IfPageAction>
          </div>
        }
      />

      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(c) => c.code}
        searchPlaceholder="Para birimi ara..."
        storageKey="table_exchange_rates_v1"
        emptyMessage="Takip edilen döviz yok. Yukarıdan ekleyin."
        renderRowActions={(c) =>
          c.systemCurrency ? null : (
            <button type="button" title="Pasife Al / Kullanımdan Kaldır" onClick={() => untrack(c)}>
              <Ban size={16} />
            </button>
          )
        }
      />

      {dateSyncOpen && (
        <Modal title="Belirli Tarih İçin Kur Çek" onClose={() => setDateSyncOpen(false)}>
          <label>
            Tarih
            <DateField value={dateSyncDate} onChange={(e) => setDateSyncDate(e.target.value)} required />
          </label>
          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={() => setDateSyncOpen(false)}>Vazgeç</button>
            <button type="button" className="btn btn-primary" onClick={syncForDate} disabled={dateSyncing}>
              {dateSyncing ? 'Çekiliyor…' : 'Bu Tarih İçin Çek'}
            </button>
          </div>
        </Modal>
      )}

      {policyOpen && (
        <Modal title="Kur Politikası" onClose={() => setPolicyOpen(false)}>
          <FxRatePolicySection />
        </Modal>
      )}

      {historyOpen && (
        <Drawer title="Kur Geçmişi (Son 90 Gün)" onClose={() => setHistoryOpen(false)} width="760px">
          <DataTable
            rows={history}
            columns={historyColumns}
            getRowId={(r) => r.id ?? `${r.currencyCode}-${r.rateDate}`}
            searchPlaceholder="Döviz ara..."
            storageKey="table_exchange_rate_history_v1"
            emptyMessage="Kayıt yok."
          />
        </Drawer>
      )}

      {addOpen && (
        <Modal title="Takip Edilecek Para Birimi Ekle" onClose={() => setAddOpen(false)}>
          <p className="form-hint" style={{ marginTop: 0 }}>
            Seçilen para birimi aktifleştirilir ve son TCMB kurları hemen çekilir.
          </p>
          <label>
            Para Birimi
            <select value={addCode} onChange={(e) => setAddCode(e.target.value)}>
              <option value="">Seçiniz…</option>
              {untracked.map((c) => (
                <option key={c.id} value={c.code}>{c.code} — {c.name}</option>
              ))}
            </select>
          </label>
          {untracked.length === 0 && <p className="form-hint">Eklenebilecek tanımlı para birimi kalmadı.</p>}
          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={() => setAddOpen(false)}>Vazgeç</button>
            <button type="button" className="btn btn-primary" onClick={addTracked} disabled={!addCode}>Ekle ve Kurları Çek</button>
          </div>
        </Modal>
      )}
    </div>
  )
}

const POLICY_LABEL: Record<string, string> = {
  SAME_DAY: 'Aynı Gün Kuru',
  PREVIOUS_DAY_FIXED: 'Bir Önceki İş Günü Kuru (Sabit)',
}

/** bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm A - `FX_RATE_POLICY` parametresi.
 * `AccountMappingRuleListPage.tsx`'teki `UnmatchedPartyDefaultsSection` (madde 230) İLE AYNI
 * desen: `useSystemSettings()` paylaşılan önbelleği okur, yoksa materialize eder + PUT eder. */
function FxRatePolicySection() {
  const { parameters, getParam, refresh } = useSystemSettings()
  const { showNotification } = useNotification()
  const [policy, setPolicy] = useState('SAME_DAY')

  useEffect(() => {
    setPolicy(getParam('FX_RATE_POLICY', 'SAME_DAY') ?? 'SAME_DAY')
  }, [parameters]) // eslint-disable-line react-hooks/exhaustive-deps

  const save = async (value: string) => {
    setPolicy(value)
    try {
      if (!parameters.some((p) => p.paramKey === 'FX_RATE_POLICY')) {
        await apiClient.post('/api/settings/parameters', { paramKey: 'FX_RATE_POLICY' })
      }
      await apiClient.put('/api/settings/parameters/FX_RATE_POLICY', { value })
      await refresh()
      showNotification({ type: 'success', title: 'Kaydedildi', message: 'Kur politikası güncellendi.' })
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: e.response?.data?.message ?? 'Kur politikası kaydedilemedi.' })
    }
  }

  return (
    <div>
      <strong>Kur Politikası</strong>
      <p className="form-hint" style={{ marginTop: '0.25rem' }}>
        Bugün tarihli bir belge hangi kuru kullansın? <strong>Aynı Gün Kuru:</strong> TCMB o günün
        kurunu yayınlar yayınlamaz (~15:30) kullanılır - aynı gün sabah/akşam farklı kur
        görülebilir. <strong>Bir Önceki İş Günü Kuru (Sabit):</strong> gün boyunca TÜM belgeler bir
        önceki iş gününün (zaten bilinen, sabit) kurunu kullanır - gün içi tutarsızlık olmaz, önerilen.
      </p>
      <label style={{ maxWidth: '360px', marginTop: '0.5rem' }}>
        Politika
        <select value={policy} onChange={(e) => save(e.target.value)}>
          {Object.entries(POLICY_LABEL).map(([value, label]) => (
            <option key={value} value={value}>{label}</option>
          ))}
        </select>
      </label>
    </div>
  )
}
