import { useCallback, useEffect, useMemo, useState } from 'react'
import { FileCheck2 } from 'lucide-react'
import { apiClient } from '../../api/client'
import { promptDialog } from '../../components/ConfirmDialog'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'

/** bkz. PROGRESS Faz T / T6 - bayinin vitrinde bildirdiği çek/senetleri fotoğrafla inceleyip onaylama. Sipariş bazında gruplanır. */
interface Image { id: number; side: 'FRONT' | 'BACK'; contentType: string }
interface Submission {
  id: number
  channelOrderId: number
  orderNo: string
  customerName?: string | null
  type: 'CEK' | 'SENET'
  number: string
  bankName?: string | null
  branchName?: string | null
  accountNo?: string | null
  drawerName?: string | null
  drawerTaxNo?: string | null
  issueDate?: string | null
  issuePlace?: string | null
  guarantorName?: string | null
  dueDate: string
  amount: number
  status: string
  note?: string | null
  images: Image[]
}
interface OrderGroup { channelOrderId: number; orderNo: string; customerName: string; total: number; count: number; firstDue: string; status: string; items: Submission[] }

type Tab = 'SUBMITTED' | 'APPROVED' | 'RECEIVED' | 'REJECTED'
const TAB_LABELS: Record<Tab, string> = { SUBMITTED: 'Teyit Bekleyenler', APPROVED: 'Teslim Bekleyenler', RECEIVED: 'Teslim Alınanlar', REJECTED: 'Reddedilenler' }
const money = (n: number) => Number(n).toLocaleString('tr-TR', { minimumFractionDigits: 2 })
const errMessage = (err: unknown) => (err as { response?: { data?: { message?: string } } }).response?.data?.message ?? 'İşlem yapılamadı.'

function Photo({ image, alt }: { image: Image; alt: string }) {
  const [url, setUrl] = useState<string | null>(null)
  useEffect(() => {
    let revoked = ''
    apiClient.get(`/api/finance/store-cheques/images/${image.id}`, { responseType: 'blob' }).then((r) => { revoked = URL.createObjectURL(r.data); setUrl(revoked) }).catch(() => setUrl(null))
    return () => { if (revoked) URL.revokeObjectURL(revoked) }
  }, [image.id])
  return url ? <a href={url} target="_blank" rel="noreferrer"><img src={url} alt={alt} style={{ maxWidth: '100%', maxHeight: 260, borderRadius: 8, border: '1px solid var(--color-border, #e2e8f0)' }} /></a> : <span className="form-hint">Fotoğraf yükleniyor...</span>
}

export function ChequeReviewPage() {
  const { showNotification } = useNotification()
  const [tab, setTab] = useState<Tab>('SUBMITTED')
  const [rows, setRows] = useState<Submission[]>([])
  const [open, setOpen] = useState<OrderGroup | null>(null)

  const load = useCallback(() => {
    apiClient.get<Submission[]>('/api/finance/store-cheques', { params: { status: tab } }).then((r) => setRows(r.data))
  }, [tab])
  useEffect(load, [load])

  const groups = useMemo<OrderGroup[]>(() => {
    const m = new Map<number, OrderGroup>()
    for (const s of rows) {
      const g = m.get(s.channelOrderId) ?? { channelOrderId: s.channelOrderId, orderNo: s.orderNo, customerName: s.customerName ?? '—', total: 0, count: 0, firstDue: s.dueDate, status: s.status, items: [] }
      g.total += Number(s.amount)
      g.count += 1
      if (s.dueDate < g.firstDue) g.firstDue = s.dueDate
      g.items.push(s)
      m.set(s.channelOrderId, g)
    }
    return [...m.values()]
  }, [rows])

  const columns: ColumnDef<OrderGroup>[] = [
    { key: 'orderNo', header: 'Sipariş', accessor: (g) => g.orderNo, filterType: 'text', width: '170px' },
    { key: 'customerName', header: 'Bayi', accessor: (g) => g.customerName, filterType: 'text' },
    { key: 'count', header: 'Adet', accessor: (g) => g.count, width: '80px' },
    { key: 'total', header: 'Toplam', accessor: (g) => g.total, filterType: 'numberRange', render: (g) => `${money(g.total)} TL`, width: '150px' },
    { key: 'firstDue', header: 'En erken vade', accessor: (g) => g.firstDue, filterType: 'dateRange', width: '140px' },
  ]

  return (
    <div>
      <PageHeader breadcrumb={['Finans', 'Çek/Senet Teyit']} title="Çek/Senet Teyit" badge={{ icon: FileCheck2, text: 'B2B vitrin' }} />
      <p className="form-hint">Bayinin vitrinde bildirdiği çek/senetleri fotoğrafıyla karşılaştırın, hatalı alanı (tutar hariç) düzeltin ve onaylayın; onayda sipariş oluşur. Evrak fiziksel olarak gelince teslim alma işlemi bu ekrandan yapılır.</p>
      <div className="pill-tabs" style={{ margin: '0.75rem 0' }}>
        {(Object.keys(TAB_LABELS) as Tab[]).map((t) => (
          <button key={t} type="button" className={`pill-tab ${tab === t ? 'pill-tab-active' : ''}`} onClick={() => setTab(t)}>{TAB_LABELS[t]}</button>
        ))}
      </div>
      <DataTable
        rows={groups}
        columns={columns}
        getRowId={(g) => g.channelOrderId}
        onEdit={(g) => setOpen(g)}
        searchPlaceholder="Sipariş ara..."
        storageKey={`table_cheque_review_${tab.toLowerCase()}_v1`}
        emptyMessage="Kayıt yok."
      />
      {open && <OrderModal group={open} editable={open.status === 'SUBMITTED'} onClose={() => setOpen(null)} onDone={() => { setOpen(null); load() }} notify={showNotification} />}
    </div>
  )
}

function OrderModal({ group, editable, onClose, onDone, notify }: { group: OrderGroup; editable: boolean; onClose: () => void; onDone: () => void; notify: ReturnType<typeof useNotification>['showNotification'] }) {
  const [items, setItems] = useState<Submission[]>(group.items)
  const set = (id: number, patch: Partial<Submission>) => setItems((a) => a.map((s) => (s.id === id ? { ...s, ...patch } : s)))

  const saveAll = async () => {
    for (const s of items) {
      await apiClient.put(`/api/finance/store-cheques/${s.id}`, {
        number: s.number, bankName: s.bankName, branchName: s.branchName, accountNo: s.accountNo, drawerName: s.drawerName, drawerTaxNo: s.drawerTaxNo,
        issueDate: s.issueDate || null, issuePlace: s.issuePlace, guarantorName: s.guarantorName, dueDate: s.dueDate,
      })
    }
  }
  const receive = async (s: Submission) => {
    try {
      await apiClient.post(`/api/finance/store-cheques/${s.id}/receive`)
      notify({ type: 'success', title: 'Teslim alındı', message: `${s.number}: ERP çek/senet portföyüne girdi.` })
      set(s.id, { status: 'RECEIVED' })
    } catch (err) {
      notify({ type: 'error', title: 'Teslim alınamadı', message: errMessage(err) })
    }
  }
  const approve = async () => {
    try {
      await saveAll()
      await apiClient.post(`/api/finance/store-cheques/orders/${group.channelOrderId}/approve`)
      notify({ type: 'success', title: 'Onaylandı', message: `${group.orderNo}: çek/senetler sisteme işlendi, sipariş oluşturuldu.` })
      onDone()
    } catch (err) {
      notify({ type: 'error', title: 'Onaylanamadı', message: errMessage(err) })
    }
  }
  const reject = async () => {
    const reason = await promptDialog('Reddetme nedeni (bayiye iletilir):')
    if (!reason?.trim()) return
    try {
      await apiClient.post(`/api/finance/store-cheques/orders/${group.channelOrderId}/reject`, { reason })
      onDone()
    } catch (err) {
      notify({ type: 'error', title: 'Reddedilemedi', message: errMessage(err) })
    }
  }

  return (
    <Modal title={`${group.orderNo} — ${group.customerName} — ${money(group.total)} TL`} onClose={onClose} wide>
      {items.map((s) => (
        <div key={s.id} className="card">
          <strong>{s.type === 'CEK' ? 'Çek' : 'Senet'} — {money(s.amount)} TL</strong>
          <div className="form-grid-2">
            <label>Numara<input disabled={!editable} value={s.number} maxLength={50} onChange={(e) => set(s.id, { number: e.target.value })} /></label>
            <label>Vade tarihi<input type="date" disabled={!editable} value={s.dueDate} onChange={(e) => set(s.id, { dueDate: e.target.value })} /></label>
            <label>Banka<input disabled={!editable} value={s.bankName ?? ''} maxLength={100} onChange={(e) => set(s.id, { bankName: e.target.value })} /></label>
            <label>Şube<input disabled={!editable} value={s.branchName ?? ''} maxLength={100} onChange={(e) => set(s.id, { branchName: e.target.value })} /></label>
            <label>Hesap no<input disabled={!editable} value={s.accountNo ?? ''} maxLength={40} onChange={(e) => set(s.id, { accountNo: e.target.value })} /></label>
            <label>Keşideci / borçlu unvanı<input disabled={!editable} value={s.drawerName ?? ''} maxLength={200} onChange={(e) => set(s.id, { drawerName: e.target.value })} /></label>
            <label>Keşideci VKN/TCKN<input disabled={!editable} value={s.drawerTaxNo ?? ''} maxLength={20} onChange={(e) => set(s.id, { drawerTaxNo: e.target.value })} /></label>
            <label>Keşide tarihi<input type="date" disabled={!editable} value={s.issueDate ?? ''} onChange={(e) => set(s.id, { issueDate: e.target.value })} /></label>
            <label>Keşide yeri<input disabled={!editable} value={s.issuePlace ?? ''} maxLength={100} onChange={(e) => set(s.id, { issuePlace: e.target.value })} /></label>
            {s.type === 'SENET' && <label>Kefil<input disabled={!editable} value={s.guarantorName ?? ''} maxLength={200} onChange={(e) => set(s.id, { guarantorName: e.target.value })} /></label>}
          </div>
          <div className="form-grid-2">
            {s.images.map((img) => (
              <div key={img.id}><span className="form-hint">{img.side === 'FRONT' ? 'Ön yüz' : 'Arka yüz'}</span><Photo image={img} alt={`${s.number} ${img.side}`} /></div>
            ))}
          </div>
          {s.note && <p className="form-hint">Not: {s.note}</p>}
          {s.status === 'APPROVED' && <div className="card-actions"><button type="button" className="btn btn-primary" onClick={() => receive(s)}>Evrak fiziksel olarak teslim alındı</button></div>}
          {s.status === 'RECEIVED' && <p className="form-hint">Teslim alındı — ERP çek/senet portföyünde.</p>}
        </div>
      ))}
      <div className="card-actions">
        {editable && <button type="button" className="btn btn-primary" onClick={approve}>Sisteme İşle ve Siparişi Onayla</button>}
        {editable && <button type="button" className="btn btn-danger" onClick={reject}>Reddet</button>}
        <button type="button" className="btn btn-secondary" onClick={onClose}>Kapat</button>
      </div>
    </Modal>
  )
}
