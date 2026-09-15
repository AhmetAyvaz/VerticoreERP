import { Archive, History, RefreshCw } from 'lucide-react'
import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { Campaign, CommercialAgreement, PriceList, PricingAuditLog } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { DateField } from '../../components/DateField'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { todayLocalDate } from '../../utils/date'

/**
 * bkz. PROGRESS madde 126 FAZ 6 (spec §7) - "Fiyat Override Geçmişi".
 * `pricing_audit_logs` kırılmaz iz kaydını salt-okunur listeler (sözleşme/liste fiyatının
 * belge satırında elle değiştirildiği her olay: kim, hangi belge/satır, orijinal→override
 * fiyat, gerekçe, ne zaman).
 * bkz. UI/UX Yeniden Tasarım Paketi madde 8 - ikinci bir tab eklendi: "Süresi Dolan Tanımlar".
 * Fiyat Listeleri/Cari Anlaşmalar/Kampanyalar listelerinden artık süresi dolan (EXPIRED / bitiş
 * tarihi geçmiş) kayıtlar KALDIRILDI (bkz. o sayfaların load() fonksiyonları) - buraya "taşındı".
 * Her satırın "Yeniden Kullan" aksiyonu yeni bir Başlangıç/Bitiş tarihi alıp kaydı tekrar AKTİF
 * olarak kendi listesine döndürür.
 */
const DOC_LABEL: Record<string, string> = {
  SALES_INVOICE: 'Satış Faturası',
  SALES_ORDER: 'Satış Siparişi',
  PURCHASE_INVOICE: 'Satın Alma Faturası',
}

function money(n?: number) {
  return n === undefined || n === null ? '-' : n.toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 4 })
}

type ExpiredKind = 'PRICE_LIST' | 'AGREEMENT' | 'CAMPAIGN'
type ExpiredRow = {
  kind: ExpiredKind
  id: number
  code: string
  name: string
  validFrom?: string
  validTo?: string
}
const KIND_LABEL: Record<ExpiredKind, string> = {
  PRICE_LIST: 'Fiyat Listesi',
  AGREEMENT: 'Cari Anlaşma',
  CAMPAIGN: 'Kampanya',
}
const KIND_CLASS: Record<ExpiredKind, string> = {
  PRICE_LIST: 'status-badge-blue',
  AGREEMENT: 'status-badge-purple',
  CAMPAIGN: 'status-badge-amber',
}

export function PricingHistoryPage() {
  const [tab, setTab] = useState<'audit' | 'expired'>('audit')
  const [rows, setRows] = useState<PricingAuditLog[]>([])

  useEffect(() => {
    apiClient.get<PricingAuditLog[]>('/api/v1/pricing/audit-logs').then((res) => setRows(res.data))
  }, [])

  const columns: ColumnDef<PricingAuditLog>[] = [
    {
      key: 'createdAt',
      header: 'Tarih',
      accessor: (r) => r.createdAt,
      render: (r) => (r.createdAt ? r.createdAt.slice(0, 19).replace('T', ' ') : '-'),
    },
    { key: 'doc', header: 'Belge', accessor: (r) => `${DOC_LABEL[r.documentType] ?? r.documentType} #${r.documentId ?? '-'}` },
    { key: 'line', header: 'Satır', accessor: (r) => r.lineId ?? '-' },
    { key: 'user', header: 'Kullanıcı', accessor: (r) => r.userName ?? (r.userId ? `#${r.userId}` : '-') },
    { key: 'original', header: 'Motor Fiyatı', accessor: (r) => money(r.originalPrice) },
    { key: 'overridden', header: 'Girilen Fiyat', accessor: (r) => money(r.overriddenPrice) },
    { key: 'reason', header: 'Gerekçe', accessor: (r) => r.reason ?? '-' },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Fiyat ve İndirimler', 'Fiyat Override Geçmişi']}
        title="Fiyat Override Geçmişi"
        badge={{ icon: History, text: `Toplam: ${rows.length}` }}
      />
      <div className="pill-tabs" style={{ marginBottom: 'var(--space-4)' }}>
        <button type="button" className={`pill-tab${tab === 'audit' ? ' pill-tab-active' : ''}`} onClick={() => setTab('audit')}>
          Override Kayıtları
        </button>
        <button type="button" className={`pill-tab${tab === 'expired' ? ' pill-tab-active' : ''}`} onClick={() => setTab('expired')}>
          Süresi Dolan Tanımlar
        </button>
      </div>
      {tab === 'audit' ? (
        <DataTable rows={rows} columns={columns} getRowId={(r) => r.id} searchPlaceholder="Gerekçe / kullanıcı ara..." storageKey="table_pricing_audit_v1" />
      ) : (
        <ExpiredDefinitionsTab />
      )}
    </div>
  )
}

function ExpiredDefinitionsTab() {
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<ExpiredRow[]>([])
  const [reactivating, setReactivating] = useState<ExpiredRow | null>(null)

  const load = () => {
    Promise.all([
      apiClient.get<PriceList[]>('/api/v1/pricing/price-lists'),
      apiClient.get<CommercialAgreement[]>('/api/v1/pricing/agreements'),
      apiClient.get<Campaign[]>('/api/v1/pricing/campaigns'),
    ]).then(([pl, ag, cm]) => {
      const today = new Date()
      today.setHours(0, 0, 0, 0)
      const priceLists: ExpiredRow[] = pl.data
        .filter((r) => r.status === 'EXPIRED')
        .map((r) => ({ kind: 'PRICE_LIST', id: r.id!, code: r.code, name: r.name, validFrom: r.validFrom, validTo: r.validTo ?? undefined }))
      const agreements: ExpiredRow[] = ag.data
        .filter((r) => r.status === 'EXPIRED')
        .map((r) => ({ kind: 'AGREEMENT', id: r.id!, code: `${r.agreementNo} v${r.version ?? 1}`, name: r.partyName ?? '-', validFrom: r.validFrom, validTo: r.validTo }))
      const campaigns: ExpiredRow[] = cm.data
        .filter((c) => !!c.endDate && new Date(c.endDate) < today)
        .map((c) => ({ kind: 'CAMPAIGN', id: c.id!, code: c.code, name: c.name, validFrom: c.startDate, validTo: c.endDate }))
      setRows([...priceLists, ...agreements, ...campaigns])
    })
  }
  useEffect(load, [])

  const doReactivate = async (row: ExpiredRow, validFrom: string, validTo: string) => {
    try {
      if (row.kind === 'PRICE_LIST') {
        await apiClient.put(`/api/v1/pricing/price-lists/${row.id}`, {
          validFrom: `${validFrom}T00:00:00`,
          validTo: `${validTo}T23:59:59`,
          status: 'ACTIVE',
        })
      } else if (row.kind === 'AGREEMENT') {
        await apiClient.post(`/api/v1/pricing/agreements/${row.id}/reactivate`, {
          validFrom: `${validFrom}T00:00:00`,
          validTo: `${validTo}T23:59:59`,
        })
      } else {
        // bkz. CampaignService.applyHeader - name/campaignType zorunlu alanlar, minimal payload
        // yetmez; önce mevcut kampanya TAM olarak çekilip üstüne yalnızca tarih/aktiflik yazılır.
        const { data: campaign } = await apiClient.get<Campaign>(`/api/v1/pricing/campaigns/${row.id}`)
        await apiClient.put(`/api/v1/pricing/campaigns/${row.id}`, {
          ...campaign,
          startDate: `${validFrom}T00:00:00`,
          endDate: `${validTo}T23:59:59`,
          isActive: true,
        })
      }
      showNotification({ type: 'success', title: 'Yeniden Aktifleştirildi', message: `${row.code} tekrar aktif listeye taşındı.` })
      setReactivating(null)
      load()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Başarısız', message: err.response?.data?.message ?? 'Yeniden aktifleştirilemedi.' })
    }
  }

  const columns: ColumnDef<ExpiredRow>[] = [
    {
      key: 'kind',
      header: 'Tür',
      accessor: (r) => KIND_LABEL[r.kind],
      filterType: 'enum',
      enumOptions: Object.values(KIND_LABEL),
      width: '150px',
      render: (r) => <span className={`status-badge ${KIND_CLASS[r.kind]}`}>{KIND_LABEL[r.kind]}</span>,
    },
    { key: 'code', header: 'Kod', accessor: (r) => r.code, filterType: 'text', width: '180px' },
    { key: 'name', header: 'Ad / Cari', accessor: (r) => r.name, filterType: 'text', width: 'minmax(200px, 1.4fr)' },
    {
      key: 'validity',
      header: 'Geçerlilik',
      accessor: (r) => `${(r.validFrom ?? '').slice(0, 10)} — ${(r.validTo ?? '').slice(0, 10)}`,
      width: '220px',
    },
  ]

  return (
    <div>
      <p className="form-hint" style={{ marginTop: 0 }}>
        Geçerlilik tarihi geçmiş fiyat listesi, cari anlaşma ve kampanyalar buraya taşınır. "Yeniden Kullan" ile yeni bir
        başlangıç/bitiş tarihi belirleyip kaydı tekrar kendi aktif listesine döndürebilirsiniz.
      </p>
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => `${r.kind}-${r.id}`}
        searchPlaceholder="Kod / ad ara..."
        storageKey="table_expired_pricing_defs_v1"
        renderRowActions={(r) => (
          <button type="button" className="btn btn-secondary btn-sm" onClick={() => setReactivating(r)}>
            <RefreshCw size={13} /> Yeniden Kullan
          </button>
        )}
        actionsWidth="160px"
      />
      {rows.length === 0 && (
        <p className="form-hint" style={{ textAlign: 'center', padding: '1.5rem' }}>
          <Archive size={16} style={{ verticalAlign: 'text-bottom', marginRight: '0.3rem' }} />
          Süresi dolan tanım yok.
        </p>
      )}
      {reactivating && (
        <ReactivateModal row={reactivating} onClose={() => setReactivating(null)} onConfirm={doReactivate} />
      )}
    </div>
  )
}

function ReactivateModal({
  row,
  onClose,
  onConfirm,
}: {
  row: ExpiredRow
  onClose: () => void
  onConfirm: (row: ExpiredRow, validFrom: string, validTo: string) => Promise<void>
}) {
  const [validFrom, setValidFrom] = useState(todayLocalDate())
  const [validTo, setValidTo] = useState('')
  const [busy, setBusy] = useState(false)

  const submit = async () => {
    if (!validTo) return
    setBusy(true)
    try {
      await onConfirm(row, validFrom, validTo)
    } finally {
      setBusy(false)
    }
  }

  return (
    <Modal title={`Yeniden Kullan: ${row.code}`} onClose={onClose}>
      <p className="form-hint" style={{ marginTop: 0 }}>
        {KIND_LABEL[row.kind]} — {row.name}. Yeni bir geçerlilik aralığı belirleyin; kayıt onaylandığında tekrar AKTİF
        olarak kendi listesine döner.
      </p>
      <div className="form-grid-2">
        <label>
          Yeni Başlangıç Tarihi
          <DateField value={validFrom} onChange={(e) => setValidFrom(e.target.value)} />
        </label>
        <label>
          Yeni Bitiş Tarihi
          <DateField value={validTo} onChange={(e) => setValidTo(e.target.value)} />
        </label>
      </div>
      <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.5rem', marginTop: 'var(--space-3)' }}>
        <button type="button" className="btn btn-secondary" onClick={onClose} disabled={busy}>
          Vazgeç
        </button>
        <button type="button" className="btn btn-primary" onClick={submit} disabled={busy || !validTo}>
          {busy ? 'Uygulanıyor...' : 'Onayla'}
        </button>
      </div>
    </Modal>
  )
}
