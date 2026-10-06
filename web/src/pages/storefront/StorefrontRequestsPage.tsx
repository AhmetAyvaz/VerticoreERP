import { useEffect, useState } from 'react'
import { ShoppingCart } from 'lucide-react'
import { apiClient } from '../../api/client'
import { promptDialog } from '../../components/ConfirmDialog'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'

/** bkz. PROGRESS Faz T / T3 - siparişler Satış Siparişleri ekranına taşındı; burada yalnız bayi teklif talepleri, iade talepleri ve vitrin özeti kaldı. */
interface ReturnReq { id: number; orderNo: string; status: string; reason: string; decisionNote?: string | null }
const RETURN_LABELS: Record<string, string> = { REQUESTED: 'Bekliyor', APPROVED: 'Onaylandı', REJECTED: 'Reddedildi', REFUNDED: 'Geri ödendi' }

interface QuoteReq { id: number; customerId: number; status: string; note?: string | null; salesOfferId?: number | null }
const QUOTE_LABELS: Record<string, string> = { REQUESTED: 'Yeni talep', OFFERED: 'Teklif gönderildi', COUNTERED: 'Karşı teklif geldi' }

interface StoreReport { days: number; orders: number; revenue: number; averageOrder: number; abandonedCarts: number; topProducts: { name: string; quantity: number; revenueNet: number }[] }
interface StorefrontOpt { id: number; name: string }

const money = (n: number, c: string) => `${Number(n).toLocaleString('tr-TR', { minimumFractionDigits: 2 })} ${c}`

export function StorefrontRequestsPage() {
  const { showNotification } = useNotification()
  const fail = (err: unknown) => {
    const e = err as { response?: { data?: { message?: string } } }
    showNotification({ type: 'error', title: 'İşlem başarısız', message: e.response?.data?.message ?? 'Hata' })
  }

  const [report, setReport] = useState<StoreReport | null>(null)
  useEffect(() => {
    apiClient.get<StorefrontOpt[]>('/api/storefront/storefronts').then((r) => (r.data[0] ? apiClient.get<StoreReport>('/api/storefront/orders/report', { params: { storefrontId: r.data[0].id } }).then((x) => setReport(x.data)) : null)).catch(() => undefined)
  }, [])

  const [quotes, setQuotes] = useState<QuoteReq[]>([])
  const loadQuotes = () => apiClient.get<QuoteReq[]>('/api/storefront/orders/quotes').then((r) => setQuotes(r.data.filter((x) => ['REQUESTED', 'OFFERED', 'COUNTERED'].includes(x.status))))
  useEffect(() => { loadQuotes() }, [])
  const quoteAct = async (id: number, path: string, body?: unknown) => {
    try {
      const r = await apiClient.post<{ salesOfferId?: number }>(`/api/storefront/orders/quotes/${id}/${path}`, body)
      if (r.data.salesOfferId) showNotification({ type: 'success', title: 'Teklif taslağı oluşturuldu', message: `Satış > Teklifler ekranında #${r.data.salesOfferId} numaralı taslağı düzenleyip gönderin.` })
      loadQuotes()
    } catch (err) { fail(err) }
  }

  const [returns, setReturns] = useState<ReturnReq[]>([])
  const loadReturns = () => apiClient.get<ReturnReq[]>('/api/storefront/orders/returns').then((r) => setReturns(r.data.filter((x) => ['REQUESTED', 'APPROVED'].includes(x.status))))
  useEffect(() => { loadReturns() }, [])
  const returnAct = async (id: number, path: string, body?: unknown) => {
    try {
      await apiClient.post(`/api/storefront/orders/returns/${id}/${path}`, body)
      loadReturns()
    } catch (err) { fail(err) }
  }

  return (
    <div>
      <PageHeader breadcrumb={['E-Ticaret', 'Vitrin Talepleri']} title="Vitrin Talepleri" badge={{ icon: ShoppingCart, text: 'Teklif / İade / Özet' }} />
      <p className="form-hint">Vitrin siparişleri Satış &gt; Siparişler ekranındadır (kaynak sütunu, ödeme bekleyenler ve sorunlu sekmeleri).</p>
      {report && (
        <div className="card">
          <strong>Son {report.days} gün (ilk vitrin, test siparişleri hariç)</strong>
          <p>Sipariş: {report.orders} · Ciro: {money(report.revenue, 'TRY')} · Ortalama sepet: {money(report.averageOrder, 'TRY')} · Terk edilen sepet: {report.abandonedCarts}</p>
          {report.topProducts.length > 0 && <p>En çok satan: {report.topProducts.slice(0, 5).map((t) => `${t.name} (${t.quantity})`).join(', ')}</p>}
        </div>
      )}
      <div className="card">
        <strong>Bayi teklif talepleri ({quotes.length})</strong>
        {quotes.length === 0 && <p className="form-hint">Bekleyen teklif talebi yok.</p>}
        <ul>
          {quotes.map((q) => (
            <li key={q.id}>
              #{q.id} · cari {q.customerId} — {QUOTE_LABELS[q.status]}{q.note ? ` — ${q.note}` : ''}{' '}
              {!q.salesOfferId && <button type="button" className="btn btn-primary btn-sm" onClick={() => quoteAct(q.id, 'create-offer')}>ERP teklifi oluştur</button>}
              {q.salesOfferId && <span>(ERP teklif #{q.salesOfferId})</span>}{' '}
              <button type="button" className="btn btn-secondary btn-sm" onClick={async () => { const m = await promptDialog('Bayiye mesajınız?'); if (m) quoteAct(q.id, 'reply', { message: m }) }}>Mesaj yaz</button>
            </li>
          ))}
        </ul>
      </div>
      <div className="card">
        <strong>İade talepleri ({returns.length})</strong>
        {returns.length === 0 && <p className="form-hint">Bekleyen iade talebi yok.</p>}
        <ul>
          {returns.map((r) => (
            <li key={r.id}>
              {r.orderNo} — {RETURN_LABELS[r.status]} — {r.reason}{' '}
              {r.status === 'REQUESTED' && <><button type="button" className="btn btn-primary btn-sm" onClick={() => returnAct(r.id, 'decide', { decision: 'APPROVE' })}>Onayla</button>{' '}<button type="button" className="btn btn-danger btn-sm" onClick={async () => { const note = await promptDialog('Ret nedeni?'); if (note) returnAct(r.id, 'decide', { decision: 'REJECT', note }) }}>Reddet</button></>}
              {r.status === 'APPROVED' && <button type="button" className="btn btn-primary btn-sm" onClick={() => returnAct(r.id, 'refund')}>Ürün teslim alındı — geri ödeme yap</button>}
            </li>
          ))}
        </ul>
      </div>
    </div>
  )
}
