import { useCallback, useEffect, useState } from 'react'
import { Landmark } from 'lucide-react'
import { apiClient } from '../../api/client'
import type { CashBankAccount } from '../../api/types'
import { promptDialog } from '../../components/ConfirmDialog'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'

/** bkz. PROGRESS Faz T / T4b - banka ekstresindeki havaleleri vitrin siparişleriyle eşleştirir. */
interface StatementLine {
  id: number
  accountName: string
  txDate: string
  amount: number
  description?: string | null
  senderName?: string | null
  reference?: string | null
  status: string
  channelOrderNo?: string | null
  matchMethod?: string | null
  note?: string | null
}
interface Suggestion { channelOrderId: number; orderNo: string; total: number; customerName?: string | null; nameScore: number; createdAt: string }
interface ImportResult { total: number; imported: number; duplicates: number; matched: number; unmatched: number }

type Tab = 'UNMATCHED' | 'MATCHED' | 'IGNORED'
const TAB_LABELS: Record<Tab, string> = { UNMATCHED: 'Eşleşmeyenler', MATCHED: 'Eşleşenler', IGNORED: 'Yok Sayılanlar' }
const money = (n: number) => `${Number(n).toLocaleString('tr-TR', { minimumFractionDigits: 2 })}`
const errMessage = (err: unknown) => (err as { response?: { data?: { message?: string } } }).response?.data?.message ?? 'İşlem yapılamadı.'

export function TransferMatchingPage() {
  const { showNotification } = useNotification()
  const [accounts, setAccounts] = useState<CashBankAccount[]>([])
  const [accountId, setAccountId] = useState('')
  const [file, setFile] = useState<File | null>(null)
  const [busy, setBusy] = useState(false)
  const [result, setResult] = useState<ImportResult | null>(null)
  const [tab, setTab] = useState<Tab>('UNMATCHED')
  const [rows, setRows] = useState<StatementLine[]>([])
  const [matchFor, setMatchFor] = useState<StatementLine | null>(null)
  const [suggestions, setSuggestions] = useState<Suggestion[] | null>(null)

  useEffect(() => {
    apiClient.get<CashBankAccount[]>('/api/finance/accounts').then((r) => setAccounts(r.data.filter((a) => a.accountType === 'BANKA')))
  }, [])
  const load = useCallback(() => {
    apiClient.get<StatementLine[]>('/api/finance/bank-statements/lines', { params: { status: tab } }).then((r) => setRows(r.data))
  }, [tab])
  useEffect(load, [load])

  const upload = async () => {
    if (!file || !accountId) return
    setBusy(true)
    try {
      const form = new FormData()
      form.append('file', file)
      form.append('accountId', accountId)
      const r = await apiClient.post<ImportResult>('/api/finance/bank-statements/import', form)
      setResult(r.data)
      setFile(null)
      load()
    } catch (err) {
      showNotification({ type: 'error', title: 'Ekstre yüklenemedi', message: errMessage(err) })
    } finally {
      setBusy(false)
    }
  }

  const openMatch = (line: StatementLine) => {
    setMatchFor(line)
    setSuggestions(null)
    apiClient.get<Suggestion[]>(`/api/finance/bank-statements/lines/${line.id}/suggestions`).then((r) => setSuggestions(r.data))
  }
  const confirmMatch = async (line: StatementLine, order: Suggestion) => {
    try {
      await apiClient.post(`/api/finance/bank-statements/lines/${line.id}/match`, { channelOrderId: order.channelOrderId })
      showNotification({ type: 'success', title: 'Eşleştirildi', message: `${order.orderNo}: tahsilat kaydı oluşturuldu, sipariş işleme alındı.` })
      setMatchFor(null)
      load()
    } catch (err) {
      showNotification({ type: 'error', title: 'Eşleştirilemedi', message: errMessage(err) })
    }
  }
  const ignore = async (line: StatementLine) => {
    const note = await promptDialog('Bu satırı yok sayma nedeni:')
    if (!note?.trim()) return
    try {
      await apiClient.post(`/api/finance/bank-statements/lines/${line.id}/ignore`, { note })
      load()
    } catch (err) {
      showNotification({ type: 'error', title: 'İşlem başarısız', message: errMessage(err) })
    }
  }

  const columns: ColumnDef<StatementLine>[] = [
    { key: 'txDate', header: 'Tarih', accessor: (r) => r.txDate, filterType: 'dateRange', width: '120px' },
    { key: 'accountName', header: 'Banka Hesabı', accessor: (r) => r.accountName, filterType: 'text', width: '170px' },
    { key: 'amount', header: 'Tutar', accessor: (r) => Number(r.amount), filterType: 'numberRange', render: (r) => money(r.amount), width: '130px' },
    { key: 'senderName', header: 'Gönderen', accessor: (r) => r.senderName ?? '', filterType: 'text', width: '170px' },
    { key: 'description', header: 'Açıklama', accessor: (r) => r.description ?? '', filterType: 'text' },
    ...(tab === 'MATCHED' ? [{ key: 'channelOrderNo', header: 'Sipariş', accessor: (r: StatementLine) => `${r.channelOrderNo ?? ''}${r.matchMethod === 'AUTO' ? ' (otomatik)' : ''}`, width: '190px' } as ColumnDef<StatementLine>] : []),
    { key: 'note', header: 'Not', accessor: (r) => r.note ?? '' },
  ]

  return (
    <div>
      <PageHeader breadcrumb={['Finans', 'Havale Eşleştirme']} title="Havale Eşleştirme" badge={{ icon: Landmark, text: 'Banka ekstresi' }} />
      <div className="card">
        <strong>Banka ekstresi yükle</strong>
        <p className="form-hint">CSV veya Excel (.xlsx). Dosyada en az Tarih ve Tutar (ya da Alacak) sütunu olmalı; Açıklama ve Gönderen sütunları eşleştirmeyi güçlendirir. Yalnız hesaba giren hareketler alınır; aynı satır ikinci kez eklenmez.</p>
        <div className="form-grid-2">
          <label>Banka hesabı
            <select value={accountId} onChange={(e) => setAccountId(e.target.value)}>
              <option value="">Seçin...</option>
              {accounts.map((a) => <option key={a.id} value={a.id}>{a.accountName}{a.currency ? ` (${a.currency})` : ''}</option>)}
            </select>
          </label>
          <label>Ekstre dosyası
            <input type="file" accept=".csv,.xlsx,.txt" onChange={(e) => setFile(e.target.files?.[0] ?? null)} />
          </label>
        </div>
        <div className="card-actions">
          <button type="button" className="btn btn-primary" disabled={busy || !file || !accountId} onClick={upload}>{busy ? 'Yükleniyor...' : 'Yükle ve Eşleştir'}</button>
        </div>
        {result && (
          <p>Dosyada {result.total} giriş hareketi: <strong>{result.imported}</strong> yeni, {result.duplicates} daha önce yüklenmiş. Yeni satırlardan <strong>{result.matched}</strong> otomatik eşleşti, {result.unmatched} eşleşmeyen kaldı.</p>
        )}
      </div>
      <div className="pill-tabs" style={{ margin: '0.75rem 0' }}>
        {(Object.keys(TAB_LABELS) as Tab[]).map((t) => (
          <button key={t} type="button" className={`pill-tab ${tab === t ? 'pill-tab-active' : ''}`} onClick={() => setTab(t)}>{TAB_LABELS[t]}</button>
        ))}
      </div>
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => r.id}
        searchPlaceholder="Satır ara..."
        storageKey={`table_transfer_matching_${tab.toLowerCase()}_v1`}
        emptyMessage={tab === 'UNMATCHED' ? 'Eşleşmeyen havale yok.' : 'Kayıt yok.'}
        renderRowActions={tab === 'UNMATCHED' ? (r) => (
          <div style={{ display: 'flex', gap: '0.4rem', justifyContent: 'flex-end' }}>
            <button type="button" className="btn btn-primary btn-sm" onClick={() => openMatch(r)}>Eşleştir</button>
            <button type="button" className="btn btn-secondary btn-sm" onClick={() => ignore(r)}>Yok say</button>
          </div>
        ) : undefined}
        actionsWidth="200px"
      />
      {matchFor && (
        <Modal title={`${money(matchFor.amount)} TL — siparişle eşleştir`} onClose={() => setMatchFor(null)}>
          <p className="form-hint">{matchFor.senderName ? `Gönderen: ${matchFor.senderName}. ` : ''}Açıklama: {matchFor.description ?? '—'}</p>
          {suggestions === null && <p>Öneriler yükleniyor...</p>}
          {suggestions?.length === 0 && <p>Bu tutarda ödeme bekleyen havale siparişi yok. Tutar farklıysa tahsilatı Finans &gt; Tahsilat/Ödeme ekranından elle girin, bu satırı da "Yok say" ile kapatın.</p>}
          {suggestions && suggestions.length > 0 && (
            <ul>
              {suggestions.map((s) => (
                <li key={s.channelOrderId}>
                  <strong>{s.orderNo}</strong> — {s.customerName ?? 'müşteri'} — {money(s.total)} TL{s.nameScore > 0 ? ` — ad benzerliği %${s.nameScore}` : ''}{' '}
                  <button type="button" className="btn btn-primary btn-sm" onClick={() => confirmMatch(matchFor, s)}>Bu siparişle eşleştir</button>
                </li>
              ))}
            </ul>
          )}
          <div className="card-actions"><button type="button" className="btn btn-secondary" onClick={() => setMatchFor(null)}>Kapat</button></div>
        </Modal>
      )}
    </div>
  )
}
