import { useEffect, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { WmsOutboundHeader } from '../../api/types'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'

interface PickLine { id: number; outboundItemId: number; locationId?: number | null; qty: number; pickedQty: number; lotNo?: string | null; expiryDate?: string | null }
interface Pkg { id: number; packageNo: string; weightKg?: number | null; items: { outboundItemId: number; qty: number }[] }
interface WaveTask { locationId?: number | null; locationCode: string; productId: number; qty: number; pickedQty: number }
interface Location { id: number; code: string }

const STATUS: Record<string, string> = { PENDING: 'Beklemede', PICKING: 'Toplanıyor', PICKED: 'Toplandı', PACKED: 'Paketlendi', DISPATCHED: 'Sevk Edildi', CANCELLED: 'İptal' }

function errMsg(err: unknown) {
  const e = err as { response?: { data?: { message?: string } } }
  return e.response?.data?.message ?? 'İşlem tamamlanamadı.'
}

/** Toplama listesi + paketleme (`/wms/picking/:id`) ve dalga görevleri (`/wms/picking/wave/:waveId`). */
export function WmsPickingPage() {
  const { id, waveId } = useParams()
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const [header, setHeader] = useState<WmsOutboundHeader | null>(null)
  const [lines, setLines] = useState<PickLine[]>([])
  const [packages, setPackages] = useState<Pkg[]>([])
  const [locations, setLocations] = useState<Record<number, string>>({})
  const [tasks, setTasks] = useState<WaveTask[]>([])
  const [picked, setPicked] = useState<Record<number, string>>({})
  const [packQty, setPackQty] = useState<Record<number, string>>({})
  const [weight, setWeight] = useState('')

  const load = async () => {
    if (waveId) {
      setTasks((await apiClient.get<WaveTask[]>(`/api/wms/outbound/waves/${waveId}/tasks`)).data)
      return
    }
    const h = (await apiClient.get<WmsOutboundHeader>(`/api/wms/outbound/${id}`)).data
    setHeader(h)
    setLines((await apiClient.get<PickLine[]>(`/api/wms/outbound/${id}/pick-lines`)).data)
    setPackages((await apiClient.get<Pkg[]>(`/api/wms/outbound/${id}/packages`)).data)
    const locs = (await apiClient.get<Location[]>('/api/inventory/warehouse-locations', { params: { warehouseId: h.warehouseId } })).data
    setLocations(Object.fromEntries(locs.map((l) => [l.id, l.code])))
  }
  useEffect(() => {
    load().catch((e) => showNotification({ type: 'error', title: 'Yüklenemedi', message: errMsg(e) }))
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [id, waveId])

  const run = async (fn: () => Promise<unknown>) => {
    try {
      await fn()
      await load()
    } catch (e) {
      showNotification({ type: 'error', title: 'İşlem Başarısız', message: errMsg(e) })
    }
  }

  if (waveId) {
    return (
      <div className="card">
        <PageHeader breadcrumb={['Depo Lojistik', 'İşlemler', 'Toplama Dalgası']} title="Dalga Toplama Görevleri" />
        <table className="items-table">
          <thead><tr><th>Raf</th><th>Ürün #</th><th style={{ textAlign: 'right' }}>Toplanacak</th><th style={{ textAlign: 'right' }}>Toplanan</th></tr></thead>
          <tbody>
            {tasks.map((t) => (
              <tr key={`${t.locationId}-${t.productId}`}><td>{t.locationCode}</td><td>{t.productId}</td><td style={{ textAlign: 'right' }}>{t.qty}</td><td style={{ textAlign: 'right' }}>{t.pickedQty}</td></tr>
            ))}
            {tasks.length === 0 && <tr><td colSpan={4} style={{ textAlign: 'center' }}>Görev yok.</td></tr>}
          </tbody>
        </table>
        <p style={{ marginTop: '1rem' }}>Toplanan miktarlar her sevkiyatın kendi toplama ekranından girilir.</p>
        <button type="button" className="btn btn-secondary" onClick={() => navigate('/wms/outbound')}>Sevkiyat Listesine Dön</button>
      </div>
    )
  }

  if (!header) return null
  const status = header.status ?? 'PENDING'
  const itemName = (itemId: number) => header.items.find((i) => i.id === itemId)?.productName ?? `#${itemId}`

  return (
    <div className="card">
      <PageHeader
        breadcrumb={['Depo Lojistik', 'Sevkiyat', header.outboundNo ?? '']}
        title={`Toplama ve Paketleme - ${header.outboundNo}`}
        badge={undefined}
        actions={<button type="button" className="btn btn-secondary" onClick={() => navigate('/wms/outbound')}>Sevkiyat Listesi</button>}
      />
      <p>Durum: <strong>{STATUS[status] ?? status}</strong></p>

      <h4>Toplama Listesi</h4>
      <table className="items-table">
        <thead><tr><th>Ürün</th><th>Raf</th><th>Lot / SKT</th><th style={{ textAlign: 'right' }}>Toplanacak</th><th style={{ textAlign: 'right' }}>Toplanan</th><th></th></tr></thead>
        <tbody>
          {lines.map((l) => (
            <tr key={l.id}>
              <td>{itemName(l.outboundItemId)}</td>
              <td>{l.locationId ? locations[l.locationId] ?? `#${l.locationId}` : '-'}</td>
              <td>{l.lotNo ? `${l.lotNo}${l.expiryDate ? ' · ' + l.expiryDate : ''}` : '-'}</td>
              <td style={{ textAlign: 'right' }}>{l.qty}</td>
              <td style={{ textAlign: 'right' }}>
                {status === 'PICKING' ? (
                  <input type="number" min={0} max={l.qty} step="0.001" style={{ width: '6rem' }} value={picked[l.id] ?? String(l.pickedQty)} onChange={(e) => setPicked({ ...picked, [l.id]: e.target.value })} />
                ) : l.pickedQty}
              </td>
              <td>
                {status === 'PICKING' && (
                  <button type="button" className="btn btn-secondary btn-sm" onClick={() => run(() => apiClient.post(`/api/wms/outbound/pick-lines/${l.id}/confirm-pick`, { pickedQty: picked[l.id] ?? l.pickedQty }))}>Kaydet</button>
                )}
              </td>
            </tr>
          ))}
          {lines.length === 0 && <tr><td colSpan={6} style={{ textAlign: 'center' }}>Toplama satırı yok (rafta yeterli stok bulunamamış olabilir).</td></tr>}
        </tbody>
      </table>
      <div style={{ marginTop: '0.75rem', display: 'flex', gap: '0.5rem' }}>
        {status === 'PENDING' && <button type="button" className="btn btn-primary" onClick={() => run(() => apiClient.post(`/api/wms/outbound/${id}/start-picking`))}>Toplamayı Başlat</button>}
        {status === 'PICKING' && <button type="button" className="btn btn-primary" onClick={() => run(() => apiClient.post(`/api/wms/outbound/${id}/complete-picking`))}>Toplamayı Tamamla</button>}
      </div>

      {(status === 'PICKED' || status === 'PACKED' || packages.length > 0) && (
        <>
          <h4 style={{ marginTop: '1.5rem' }}>Paketleme (Koli)</h4>
          {packages.map((p) => (
            <div key={p.id} style={{ marginBottom: '0.4rem' }}>
              <strong>{p.packageNo}</strong>{p.weightKg ? ` · ${p.weightKg} kg` : ''} — {p.items.map((i) => `${itemName(i.outboundItemId)} × ${i.qty}`).join(', ')}
            </div>
          ))}
          {status === 'PICKED' && (
            <div style={{ marginTop: '0.75rem' }}>
              {header.items.filter((i) => Number(i.pickedQty ?? 0) > Number(i.packedQty ?? 0)).map((i) => (
                <label key={i.id} style={{ display: 'block' }}>
                  {i.productName} (kalan {Number(i.pickedQty ?? 0) - Number(i.packedQty ?? 0)})
                  <input type="number" min={0} step="0.001" style={{ width: '6rem', marginLeft: '0.5rem' }} value={packQty[i.id!] ?? ''} onChange={(e) => setPackQty({ ...packQty, [i.id!]: e.target.value })} />
                </label>
              ))}
              <label style={{ display: 'block', marginTop: '0.4rem' }}>Ağırlık (kg)<input type="number" min={0} step="0.001" style={{ width: '6rem', marginLeft: '0.5rem' }} value={weight} onChange={(e) => setWeight(e.target.value)} /></label>
              <div style={{ marginTop: '0.5rem', display: 'flex', gap: '0.5rem' }}>
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={() => run(async () => {
                    const items = Object.entries(packQty).filter(([, q]) => Number(q) > 0).map(([k, q]) => ({ outboundItemId: Number(k), qty: q }))
                    await apiClient.post(`/api/wms/outbound/${id}/packages`, { weightKg: weight, items })
                    setPackQty({})
                    setWeight('')
                  })}
                >
                  Koli Ekle
                </button>
                <button type="button" className="btn btn-primary" onClick={() => run(() => apiClient.post(`/api/wms/outbound/${id}/complete-packing`))}>Paketlemeyi Tamamla</button>
              </div>
            </div>
          )}
        </>
      )}
      {(status === 'PICKED' || status === 'PACKED') && (
        <p style={{ marginTop: '1rem' }}>Sevk için Sevkiyat Listesi'nde "Sevk Et"e basın.</p>
      )}
    </div>
  )
}
