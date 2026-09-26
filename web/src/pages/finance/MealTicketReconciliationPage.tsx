import { confirmDialog } from '../../components/ConfirmDialog'
import { useEffect, useState } from 'react'
import { CreditCard, Undo2, Zap } from 'lucide-react'
import { apiClient } from '../../api/client'
import type { CashBankAccount } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { DateField } from '../../components/DateField'
import { LookupField } from '../../components/LookupField'
import { cashBankAccountLookupColumns, cashBankAccountDisplayLabel, cashBankAccountSearchText } from '../../components/lookupColumns'
import { PageHeader } from '../../components/PageHeader'
import { SummaryToggleButton } from '../../components/SummaryToggleButton'
import { ReportActionsMenu } from '../../components/ReportActionsMenu'
import { useNotification } from '../../layout/NotificationContext'
import { exportRowsAsCsv, formatMoney } from '../../utils/reportExport'

interface Provider { id: number; name: string; isActive: boolean }

interface Preview {
  providerId: number
  providerName: string
  paymentCount: number
  grossAmount: number
  commissionAmount: number
  commissionVat: number
  netAmount: number
}

interface Settlement {
  id: number
  providerId: number
  periodFrom: string
  periodTo: string
  grossAmount: number
  commissionAmount: number
  commissionVat: number
  netAmount: number
  status: 'POSTED' | 'REVERSED'
}

const firstOfMonth = () => {
  const d = new Date()
  return new Date(d.getFullYear(), d.getMonth(), 1).toISOString().slice(0, 10)
}

/**
 * bkz. PROGRESS madde 134 FAZ C ([TC-FIN-008] / [TC-POS-004]) + "UI/UX Standardizasyonu" madde F.
 * Yalnızca DÖNEM MUTABAKATI: firma seç + dönem + hakediş bankası → Önizleme → "Mutabakat Fişi Kes".
 * Firma CRUD ayrı sayfada (`/finance/meal-tickets`). Mutabakat fişi: Banka + 653.02 + 191 BORÇ / 108.02 ALACAK.
 */
export function MealTicketReconciliationPage() {
  const [summaryCollapsed, setSummaryCollapsed] = useState(true)
  const { showNotification } = useNotification()
  const [providers, setProviders] = useState<Provider[]>([])
  const [accounts, setAccounts] = useState<CashBankAccount[]>([])
  const [settlements, setSettlements] = useState<Settlement[]>([])

  const [providerId, setProviderId] = useState<number | ''>('')
  const [from, setFrom] = useState(firstOfMonth())
  const [to, setTo] = useState(new Date().toISOString().slice(0, 10))
  const [bankAccountId, setBankAccountId] = useState<number | ''>('')
  const [preview, setPreview] = useState<Preview | null>(null)
  const [busy, setBusy] = useState(false)

  const load = () => {
    apiClient.get<Provider[]>('/api/finance/meal-tickets/providers').then((r) => setProviders(r.data))
    apiClient.get<Settlement[]>('/api/finance/meal-tickets/settlements').then((r) => setSettlements(r.data))
  }

  useEffect(() => {
    load()
    apiClient.get<CashBankAccount[]>('/api/finance/accounts').then((r) => setAccounts(r.data))
  }, [])

  const runPreview = () => {
    if (!providerId) return
    setBusy(true)
    apiClient
      .get<Preview>('/api/finance/meal-tickets/preview', { params: { providerId, from, to } })
      .then((r) => setPreview(r.data))
      .catch((err) => {
        const e = err as { response?: { data?: { message?: string } } }
        showNotification({ type: 'error', title: 'Önizleme Başarısız', message: e.response?.data?.message ?? 'Mutabakat önizlemesi alınamadı' })
      })
      .finally(() => setBusy(false))
  }

  const settle = async () => {
    if (!providerId || !bankAccountId) {
      showNotification({ type: 'error', title: 'Eksik Bilgi', message: 'Firma ve hakediş bankası seçilmelidir.' })
      return
    }
    if (!await confirmDialog(`${from} - ${to} dönemi için mutabakat fişi kesilsin mi?`)) return
    setBusy(true)
    try {
      const r = await apiClient.post<Settlement>('/api/finance/meal-tickets/settle', { providerId, from, to, bankAccountId })
      showNotification({
        type: 'success',
        title: 'Mutabakat Fişi Kesildi',
        message: `Brüt ${formatMoney(r.data.grossAmount)} → Net hakediş ${formatMoney(r.data.netAmount)} TL`,
      })
      setPreview(null)
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Aktarılamadı', message: e.response?.data?.message ?? 'Mutabakat fişi kesilemedi' })
    } finally {
      setBusy(false)
    }
  }

  const reverse = async (id: number) => {
    if (!await confirmDialog('Bu mutabakat ters kayıtla geri alınsın mı? Bileşenler yeniden mutabakata açılır.')) return
    try {
      await apiClient.post(`/api/finance/meal-tickets/settlements/${id}/reverse`)
      showNotification({ type: 'success', title: 'Geri Alındı', message: 'Ters mutabakat fişi oluşturuldu.' })
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Geri Alınamadı', message: e.response?.data?.message ?? 'Geri alınamadı' })
    }
  }

  const providerName = (id: number) => providers.find((p) => p.id === id)?.name ?? `#${id}`

  const exportCsv = () =>
    exportRowsAsCsv(
      `yemek_ceki_mutabakat_${new Date().toISOString().slice(0, 10)}.csv`,
      ['Firma', 'Dönem Başı', 'Dönem Sonu', 'Brüt', 'Komisyon', 'KDV', 'Net', 'Durum'],
      settlements.map((s) => [
        providerName(s.providerId), s.periodFrom, s.periodTo,
        s.grossAmount, s.commissionAmount, s.commissionVat, s.netAmount,
        s.status === 'POSTED' ? 'AKTARILDI' : 'GERİ ALINDI',
      ]),
    )

  const columns: ColumnDef<Settlement>[] = [
    { key: 'provider', header: 'Firma', accessor: (s) => providerName(s.providerId), filterType: 'text', searchable: true },
    { key: 'period', header: 'Dönem', accessor: (s) => `${s.periodFrom} – ${s.periodTo}`, width: '190px' },
    { key: 'gross', header: 'Brüt', accessor: (s) => s.grossAmount, filterType: 'numberRange', render: (s) => <span style={{ display: 'block', textAlign: 'right' }}>{formatMoney(s.grossAmount)}</span>, width: '130px' },
    { key: 'commission', header: 'Komisyon', accessor: (s) => s.commissionAmount, render: (s) => <span style={{ display: 'block', textAlign: 'right' }}>{formatMoney(s.commissionAmount)}</span>, width: '120px' },
    { key: 'vat', header: 'KDV', accessor: (s) => s.commissionVat, render: (s) => <span style={{ display: 'block', textAlign: 'right' }}>{formatMoney(s.commissionVat)}</span>, width: '110px' },
    { key: 'net', header: 'Net', accessor: (s) => s.netAmount, filterType: 'numberRange', render: (s) => <span style={{ display: 'block', textAlign: 'right' }}>{formatMoney(s.netAmount)}</span>, width: '130px' },
    {
      key: 'status', header: 'Durum', accessor: (s) => (s.status === 'POSTED' ? 'AKTARILDI' : 'GERİ ALINDI'),
      filterType: 'enum', enumOptions: ['AKTARILDI', 'GERİ ALINDI'],
      render: (s) => <span className={`status-badge ${s.status === 'POSTED' ? 'status-approved' : 'status-rejected'}`}>{s.status === 'POSTED' ? 'AKTARILDI' : 'GERİ ALINDI'}</span>,
    },
  ]

  const renderRowActions = (s: Settlement) =>
    s.status === 'POSTED' ? (
      <button type="button" className="icon-btn" title="Ters Kayıtla Geri Al" onClick={() => reverse(s.id)}>
        <Undo2 size={16} />
      </button>
    ) : null

  return (
    <div>
      <PageHeader
        breadcrumb={['Finans Yönetimi', 'İşlemler', 'Yemek Çeki Dönem Mutabakatı']}
        title="Yemek Çeki Dönem Mutabakatı / Hakediş"
        badge={{ icon: CreditCard, text: '108.02 · 653.02 · 191' }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <SummaryToggleButton collapsed={summaryCollapsed} onToggle={() => setSummaryCollapsed((v) => !v)} />
            <ReportActionsMenu onExcel={exportCsv} />
            <button type="button" className="btn btn-primary" onClick={runPreview} disabled={busy || !providerId}>
        {busy ? 'Hesaplanıyor…' : 'Tahsilatları Getir'}
      </button>
          </div>
        }
      />

      <div className="report-toolbar">
        <label>
          Firma
          <select value={providerId} onChange={(e) => { setProviderId(e.target.value ? Number(e.target.value) : ''); setPreview(null) }}>
            <option value="">Seçiniz…</option>
            {providers.filter((p) => p.isActive).map((p) => <option key={p.id} value={p.id}>{p.name}</option>)}
          </select>
        </label>
        <label>Başlangıç<DateField value={from} onChange={(e) => setFrom(e.target.value)} /></label>
        <label>Bitiş<DateField value={to} onChange={(e) => setTo(e.target.value)} /></label>
      </div>

      {preview && (
        <div className="card">
          {!summaryCollapsed && (
          <div className="kpi-grid">
            <div className="kpi-card">
              <div className="kpi-card-label">Brüt Tahsilat ({preview.paymentCount} bileşen)</div>
              <div className="kpi-card-value">{formatMoney(preview.grossAmount)} TL</div>
            </div>
            <div className="kpi-card kpi-card-warning">
              <div className="kpi-card-label">Komisyon + KDV</div>
              <div className="kpi-card-value">{formatMoney(preview.commissionAmount + preview.commissionVat)} TL</div>
            </div>
            <div className="kpi-card">
              <div className="kpi-card-label">Net Hakediş</div>
              <div className="kpi-card-value">{formatMoney(preview.netAmount)} TL</div>
            </div>
          </div>
          )}
          <div className="report-toolbar" style={{ marginTop: 'var(--space-4)', marginBottom: 0 }}>
            <label>
              Hakediş Bankası
              <LookupField
                options={accounts}
                getId={(a) => a.id!}
                columns={cashBankAccountLookupColumns}
                getDisplayLabel={cashBankAccountDisplayLabel}
                searchText={cashBankAccountSearchText}
                value={bankAccountId}
                onChange={(id) => setBankAccountId(id)}
                placeholder="Banka hesabı ara..."
              />
            </label>
            <button type="button" className="btn btn-primary" onClick={settle} disabled={busy || preview.grossAmount <= 0}>
              <Zap size={14} /> Mutabakat Fişi Kes
            </button>
          </div>
        </div>
      )}

      <h4 style={{ margin: 'var(--space-5) 0 var(--space-3)' }}>Geçmiş Mutabakatlar</h4>
      <DataTable
        rows={settlements}
        columns={columns}
        getRowId={(s) => s.id}
        renderRowActions={renderRowActions}
        actionsWidth="90px"
        searchPlaceholder="Mutabakat ara…"
        storageKey="table_meal_ticket_settlements_v1"
        emptyMessage="Henüz mutabakat yapılmadı."
      />
    </div>
  )
}
