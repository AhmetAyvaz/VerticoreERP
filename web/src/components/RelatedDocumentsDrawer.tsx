import { ChevronDown, ChevronRight, ExternalLink, FileText, NotebookPen, Package, ShoppingCart, Truck } from 'lucide-react'
import { useEffect, useMemo, useState } from 'react'
import { apiClient } from '../api/client'
import type { AuditLogEntry, DocumentChain, DocumentChainNode } from '../api/types'
import { Drawer } from './Drawer'
import { UnitText } from '../hooks/useUnitLabel'

const dateTime = (s?: string) => (s ? new Date(s).toLocaleString('tr-TR') : '-')

/** bkz. PROGRESS madde 162 FAZ 5 - olay tipi için kısa Türkçe etiket; kapsanmayan değerler
 * (gelecekte eklenecek yeni olay tipleri) ham haliyle gösterilir - liste kilitlenmez. */
const EVENT_TYPE_LABEL: Record<string, string> = {
  SOURCE_DOCUMENT_LINKED: '🔗 Bağlantı kuruldu',
  SOURCE_DOCUMENT_UNLINKED: '✕ Bağlantı kaldırıldı',
}

const money = (n?: number) =>
  (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
const qty = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { maximumFractionDigits: 3 })

const STAGE_ICON: Record<number, typeof FileText> = {
  0: FileText, // Teklif
  1: ShoppingCart, // Sipariş
  2: Truck, // İrsaliye
  3: FileText, // Fatura
  4: NotebookPen, // Yevmiye
}

function statusBadgeClass(s?: string): string {
  switch (s) {
    case 'DRAFT':
    case 'TASLAK':
      return 'status-badge status-default'
    case 'SENT':
    case 'PENDING_APPROVAL':
    case 'KAYDEDILDI':
      return 'status-badge status-default'
    case 'ACCEPTED':
    case 'APPROVED':
    case 'ONAYLANDI':
    case 'FULFILLED':
    case 'GIB_ONAYLANDI':
    case 'KISMI_ONAYLANDI':
    case 'POSTED':
      return 'status-badge status-approved'
    case 'PARTIALLY_FULFILLED':
    case 'PARTIALLY_RECEIVED':
    case 'INVOICED':
    case 'FATURALASTIRILDI':
      return 'status-badge status-pending'
    case 'REJECTED':
    case 'CANCELLED':
    case 'EXPIRED':
    case 'GIB_REDDEDILDI':
    case 'HATA_ALINDI':
    case 'IPTAL':
      return 'status-badge status-cancelled'
    case 'CONVERTED_TO_ORDER':
      return 'status-badge status-invoiced'
    default:
      return 'status-badge status-default'
  }
}

const STATUS_LABELS: Record<string, string> = {
  DRAFT: 'Taslak',
  SENT: 'Kaydedildi',
  KAYDEDILDI: 'Kaydedildi',
  PENDING_APPROVAL: 'Kaydedildi',
  ACCEPTED: 'Kabul Edildi',
  APPROVED: 'Onaylı',
  REJECTED: 'Reddedildi',
  EXPIRED: 'Süresi Doldu',
  CONVERTED_TO_ORDER: 'Siparişe Dönüştü',
  CANCELLED: 'İptal Edildi',
  PARTIALLY_FULFILLED: 'Kısmen Sevk',
  PARTIALLY_RECEIVED: 'Kısmen Mal Kabul',
  FULFILLED: 'Tamamlandı',
  TASLAK: 'Taslak',
  ONAYLANDI: 'Onaylandı',
  GIB_ONAYLANDI: 'GİB Onayladı',
  GIB_REDDEDILDI: 'GİB Reddetti',
  INVOICED: 'Faturalandı',
  POSTED: 'Postalandı',
  // bkz. DeliveryNoteState (İrsaliye) - Türkçe enum değerleri.
  KISMI_ONAYLANDI: 'Kısmi Onaylandı',
  HATA_ALINDI: 'Hata Alındı',
  FATURALASTIRILDI: 'Faturalaştırıldı',
  IPTAL: 'İptal Edildi',
  OPEN: 'Açık',
  CANCELLED_DN: 'İptal Edildi',
}
const statusLabel = (s?: string) => (s ? STATUS_LABELS[s] ?? s : '-')

/**
 * bkz. PROGRESS madde 118 - Teklif/Sipariş/İrsaliye/Fatura listelerinde ORTAK "Bağlı Belgeler"
 * drawer'ı. `/api/document-chain` ile tıklanan belgeden BFS ile ulaşılan tüm evrak zincirini
 * (Teklif → Sipariş → İrsaliye(ler) → Fatura → Yevmiye Fişi) çeker; üstte zaman çizgisi,
 * altında her belge için akordeon kart (kalem tablosu). Satış/Satın Alma ortak.
 */
export function RelatedDocumentsDrawer({
  type,
  id,
  onClose,
}: {
  type: string
  id: number
  onClose: () => void
}) {
  const [chain, setChain] = useState<DocumentChain | null>(null)
  const [loading, setLoading] = useState(true)
  const [expanded, setExpanded] = useState<Set<string>>(new Set())
  // bkz. PROGRESS madde 162 FAZ 5 - "Bağlı Belgeler" (canlı ilişki grafiği, salt-okunur) ile
  // "İşlem Tarihçesi" (audit log - kim/ne zaman/hangi belgenin bağlantısını kaldırdı) AYRI
  // sekmeler: ilki mevcut join tablolarından türetilir (kopan bağlantı iz bırakmaz), ikincisi
  // audit_logs'tan - bu yüzden ikisi ayrı, tamamlayıcı bilgi kaynağıdır.
  const [tab, setTab] = useState<'chain' | 'history'>('chain')
  const [history, setHistory] = useState<AuditLogEntry[] | null>(null)
  const [historyLoading, setHistoryLoading] = useState(false)

  useEffect(() => {
    if (tab !== 'history' || history !== null) return
    let cancelled = false
    setHistoryLoading(true)
    apiClient
      .get<AuditLogEntry[]>('/api/audit-logs/by-entity', { params: { entity: type, id } })
      .then((res) => !cancelled && setHistory(res.data))
      .catch(() => !cancelled && setHistory([]))
      .finally(() => !cancelled && setHistoryLoading(false))
    return () => {
      cancelled = true
    }
  }, [tab, history, type, id])

  useEffect(() => {
    let cancelled = false
    setLoading(true)
    setHistory(null)
    setTab('chain')
    apiClient
      .get<DocumentChain>('/api/document-chain', { params: { type, id } })
      .then((res) => {
        if (cancelled) return
        setChain(res.data)
        // Tıklanan belgeyi varsayılan açık göster.
        const cur = res.data.nodes.find((n) => n.current)
        if (cur) setExpanded(new Set([`${cur.type}#${cur.id}`]))
      })
      .catch(() => !cancelled && setChain(null))
      .finally(() => !cancelled && setLoading(false))
    return () => {
      cancelled = true
    }
  }, [type, id])

  const nodes = chain?.nodes ?? []

  const stages = useMemo(() => {
    const byStage = new Map<number, DocumentChainNode[]>()
    for (const n of nodes) {
      const arr = byStage.get(n.stage) ?? []
      arr.push(n)
      byStage.set(n.stage, arr)
    }
    return [...byStage.entries()].sort((a, b) => a[0] - b[0])
  }, [nodes])

  const key = (n: DocumentChainNode) => `${n.type}#${n.id}`
  const toggle = (k: string) =>
    setExpanded((prev) => {
      const next = new Set(prev)
      next.has(k) ? next.delete(k) : next.add(k)
      return next
    })

  const openInNewTab = (n: DocumentChainNode) => {
    if (!n.listRoute) return
    const paramKey =
      n.stage === 3 ? 'invoice_no' : n.stage === 2 ? 'despatch_no' : n.stage === 4 ? 'entry_no' : 'q'
    window.open(`${n.listRoute}?${paramKey}=${encodeURIComponent(n.number ?? '')}`, '_blank', 'noopener')
  }

  return (
    <Drawer title="Bağlı Belgeler" onClose={onClose} width="820px">
      {/* bkz. PROGRESS madde 162 FAZ 5 - iki sekme: canlı ilişki grafiği / audit "İşlem Tarihçesi". */}
      <div className="pill-tabs" style={{ marginBottom: '0.75rem' }}>
        <button type="button" className={`pill-tab ${tab === 'chain' ? 'pill-tab-active' : ''}`} onClick={() => setTab('chain')}>
          🔗 Bağlı Belgeler
        </button>
        <button type="button" className={`pill-tab ${tab === 'history' ? 'pill-tab-active' : ''}`} onClick={() => setTab('history')}>
          📜 İşlem Tarihçesi
        </button>
      </div>

      {tab === 'history' && (
        <>
          {historyLoading && <p className="form-hint">İşlem tarihçesi yükleniyor...</p>}
          {!historyLoading && (history?.length ?? 0) === 0 && (
            <p className="form-hint">Bu belge için kayıtlı bir işlem tarihçesi bulunamadı.</p>
          )}
          {!historyLoading && history && history.length > 0 && (
            <div style={{ display: 'flex', flexDirection: 'column', gap: '0.5rem' }}>
              {history.map((h) => (
                <div key={h.id} className="doc-card">
                  <div style={{ display: 'flex', justifyContent: 'space-between', flexWrap: 'wrap', gap: '0.4rem' }}>
                    <span>{EVENT_TYPE_LABEL[h.eventType] ?? h.eventType}</span>
                    <span className="form-hint">{dateTime(h.createdAt)}</span>
                  </div>
                  <div style={{ marginTop: '0.3rem' }}>{h.message}</div>
                  <div className="form-hint" style={{ marginTop: '0.2rem' }}>
                    👤 {h.createdByUsername ?? `Kullanıcı #${h.createdBy}`}
                  </div>
                </div>
              ))}
            </div>
          )}
        </>
      )}

      {tab === 'chain' && (
        <>
          {loading && <p className="form-hint">Bağlı belgeler yükleniyor...</p>}
          {!loading && nodes.length === 0 && <p className="form-hint">Bu belgeye bağlı başka belge bulunamadı.</p>}

          {!loading && nodes.length > 0 && (
            <>
          {/* Zaman çizgisi / evrak hikayesi */}
          <div className="trace-flow" style={{ flexWrap: 'wrap' }}>
            {stages.map(([stage, list], si) => {
              const Icon = STAGE_ICON[stage] ?? FileText
              return (
                <span key={stage} style={{ display: 'inline-flex', alignItems: 'center', gap: '0.4rem', flexWrap: 'wrap' }}>
                  {list.map((n) => (
                    <button
                      key={key(n)}
                      type="button"
                      className={`trace-flow-node ${n.current ? 'trace-flow-node-active' : 'trace-flow-node-link'}`}
                      onClick={() => toggle(key(n))}
                      title={`${n.typeLabel}: ${n.number}`}
                    >
                      <Icon size={13} /> {n.number}
                    </button>
                  ))}
                  {si < stages.length - 1 && <span className="trace-flow-arrow">──►</span>}
                </span>
              )
            })}
          </div>

          {/* Akordeon kartlar */}
          <div style={{ marginTop: '1rem', display: 'flex', flexDirection: 'column', gap: '0.6rem' }}>
            {nodes.map((n) => {
              const k = key(n)
              const open = expanded.has(k)
              const Icon = STAGE_ICON[n.stage] ?? FileText
              return (
                <div key={k} className={`doc-card ${n.stage === 3 ? 'doc-card-invoice' : n.stage === 2 ? 'doc-card-delivery' : ''}`}>
                  <button
                    type="button"
                    onClick={() => toggle(k)}
                    style={{
                      all: 'unset',
                      cursor: 'pointer',
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'space-between',
                      gap: '0.6rem',
                      width: '100%',
                      flexWrap: 'wrap',
                    }}
                  >
                    <span style={{ display: 'inline-flex', alignItems: 'center', gap: '0.5rem', flexWrap: 'wrap' }}>
                      {open ? <ChevronDown size={15} /> : <ChevronRight size={15} />}
                      <Icon size={14} />
                      <span className="status-badge status-default">{n.typeLabel}</span>
                      {/* bkz. madde 118 - belge numarası o belgenin detay sayfasına giden tıklanabilir link. */}
                      <button
                        type="button"
                        className="doc-number-badge"
                        onClick={(e) => {
                          e.stopPropagation()
                          openInNewTab(n)
                        }}
                        title="Belgeye git (yeni sekme)"
                      >
                        {n.number}
                      </button>
                      {n.current && <span className="status-badge status-approved">Seçili Belge</span>}
                      {n.partyName && <span className="form-hint">· {n.partyName}</span>}
                      {n.date && <span className="form-hint">· {n.date}</span>}
                    </span>
                    <span style={{ display: 'inline-flex', alignItems: 'center', gap: '0.6rem' }}>
                      <span className={statusBadgeClass(n.statusLabel)}>{statusLabel(n.statusLabel)}</span>
                      {n.grandTotal != null && <strong>{money(n.grandTotal)}</strong>}
                      <span
                        className="icon-btn"
                        title="Belgeye git (yeni sekme)"
                        onClick={(e) => {
                          e.stopPropagation()
                          openInNewTab(n)
                        }}
                      >
                        <ExternalLink size={14} />
                      </span>
                    </span>
                  </button>

                  {open && (
                    <div style={{ marginTop: '0.7rem' }}>
                      <div className="form-grid-2" style={{ marginBottom: '0.6rem' }}>
                        <div>
                          <strong>Kalem Sayısı:</strong> {n.itemCount ?? n.items.length}
                        </div>
                        {n.netTotal != null && (
                          <div>
                            <strong>Net Tutar:</strong> {money(n.netTotal)}
                          </div>
                        )}
                        {n.vatTotal != null && (
                          <div>
                            <strong>KDV:</strong> {money(n.vatTotal)}
                          </div>
                        )}
                        {n.grandTotal != null && (
                          <div>
                            <strong>Genel Toplam:</strong> {money(n.grandTotal)}
                          </div>
                        )}
                      </div>
                      <div style={{ width: '100%', overflowX: 'auto' }}>
                        <table className="items-table" style={{ minWidth: '480px' }}>
                          <thead>
                            <tr>
                              <th>{n.stage === 4 ? 'Hesap' : 'Ürün'}</th>
                              {n.stage !== 4 && <th style={{ textAlign: 'right' }}>Miktar</th>}
                              {n.stage !== 4 && <th style={{ textAlign: 'right' }}>Birim Fiyat</th>}
                              {n.stage !== 4 && <th style={{ textAlign: 'right' }}>KDV %</th>}
                              <th style={{ textAlign: 'right' }}>Tutar</th>
                            </tr>
                          </thead>
                          <tbody>
                            {n.items.map((it, i) => (
                              <tr key={i}>
                                <td>{it.productName ?? '-'}</td>
                                {n.stage !== 4 && (
                                  <td style={{ textAlign: 'right' }}>
                                    {qty(it.quantity)} <UnitText code={it.unit} />
                                  </td>
                                )}
                                {n.stage !== 4 && <td style={{ textAlign: 'right' }}>{money(it.unitPrice)}</td>}
                                {n.stage !== 4 && <td style={{ textAlign: 'right' }}>{it.vatRate != null ? `${it.vatRate}%` : '-'}</td>}
                                <td style={{ textAlign: 'right' }}>{money(it.lineTotal)}</td>
                              </tr>
                            ))}
                            {n.items.length === 0 && (
                              <tr>
                                <td colSpan={5} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                                  Kalem yok
                                </td>
                              </tr>
                            )}
                          </tbody>
                        </table>
                      </div>
                    </div>
                  )}
                </div>
              )
            })}
          </div>
            </>
          )}
        </>
      )}
    </Drawer>
  )
}

/**
 * bkz. PROGRESS madde 118 - liste hücresi: tek "BAĞLI BELGELER" kolonu. İlişki yoksa "-",
 * 1 belge → mor tıklanabilir rozet, N belge → ilk + "<+N Belge>".
 */
export function RelatedDocsCell({
  docs,
  onOpen,
}: {
  docs?: { number?: string }[]
  onOpen: () => void
}) {
  if (!docs || docs.length === 0) return <span>-</span>
  return (
    <button
      type="button"
      className="status-badge status-badge-purple"
      style={{ cursor: 'pointer', display: 'inline-flex', alignItems: 'center', gap: '0.3rem' }}
      onClick={onOpen}
    >
      <Package size={12} /> {docs[0].number ?? '?'}
      {docs.length > 1 && <span style={{ opacity: 0.75 }}>&nbsp;+{docs.length - 1} Belge</span>}
    </button>
  )
}
