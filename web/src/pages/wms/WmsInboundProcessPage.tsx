import { confirmDialog } from '../../components/ConfirmDialog'
import { ScanLine } from 'lucide-react'
import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { WmsInboundHeader } from '../../api/types'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { UnitText } from '../../hooks/useUnitLabel'

/** bkz. PROGRESS madde 168 - lot/parti/seri/SKT takipli üründe bu bilgi kaynak belgede zaten
 * yoksa depo görevlisi burada, kabul miktarıyla birlikte girer (aksi halde `complete()`
 * StockLotService'in zorunlu-alan kontrolüyle reddeder). */
type LotEdit = { lotNo: string; serialNo: string; productionDate: string; expiryDate: string; supplierBatchRef: string }
const emptyLotEdit: LotEdit = { lotNo: '', serialNo: '', productionDate: '', expiryDate: '', supplierBatchRef: '' }

/** bkz. StockCountingScannerPage.tsx (madde 87) - AYNI Web Audio API bip senteziyle. */
function playTone(frequency: number, durationSeconds: number) {
  try {
    const AudioContextClass = window.AudioContext || (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext
    const ctx = new AudioContextClass()
    const oscillator = ctx.createOscillator()
    const gain = ctx.createGain()
    oscillator.connect(gain)
    gain.connect(ctx.destination)
    oscillator.type = 'sine'
    oscillator.frequency.value = frequency
    gain.gain.setValueAtTime(0.25, ctx.currentTime)
    gain.gain.exponentialRampToValueAtTime(0.001, ctx.currentTime + durationSeconds)
    oscillator.start()
    oscillator.stop(ctx.currentTime + durationSeconds)
    oscillator.onended = () => ctx.close()
  } catch {
    // Web Audio API desteklenmiyor/engellenmiş - sessizce devam edilir.
  }
}

/**
 * bkz. PROGRESS madde 141 FAZ 2 - Mal Kabul İşleme Sayfası (`/wms/inbound/process/:id`, Liste'deki
 * "[Mal Kabul Yap]" ile açılan AYRI TAM SAYFA - Drawer/Modal DEĞİL). Depo'nun (bu fişe "doğuş
 * anında" donmuş) `entryType`'ına göre iki mod:
 *  - MANUAL: her kalemde miktar kutusu AÇIK, klavyeden kesin (mutlak) değer girilir.
 *  - BARCODE: miktar kutuları `disabled`, aktif bir barkod-dinleyici input her okutmada +1 uygular
 *    (StockCountingScannerPage.tsx'teki AYNI odaklanmış-input + Enter deseni).
 */
export function WmsInboundProcessPage() {
  const { id: idParam } = useParams()
  const id = Number(idParam)
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const [header, setHeader] = useState<WmsInboundHeader | null>(null)
  const [barcodeInput, setBarcodeInput] = useState('')
  const [showCompleteModal, setShowCompleteModal] = useState(false)
  const [saving, setSaving] = useState(false)
  const [lotEdits, setLotEdits] = useState<Record<number, LotEdit>>({})
  const inputRef = useRef<HTMLInputElement>(null)

  const load = () =>
    apiClient.get<WmsInboundHeader>(`/api/wms/inbound/${id}`).then((res) => {
      setHeader(res.data)
      setLotEdits((prev) => {
        const next = { ...prev }
        res.data.items.forEach((it) => {
          if (it.id != null && !next[it.id]) {
            next[it.id] = {
              lotNo: it.lotNo ?? '',
              serialNo: it.serialNo ?? '',
              productionDate: it.productionDate ?? '',
              expiryDate: it.expiryDate ?? '',
              supplierBatchRef: it.supplierBatchRef ?? '',
            }
          }
        })
        return next
      })
    })
  useEffect(() => {
    load()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [id])

  // bkz. UI/UX Yeniden Tasarım Paketi madde 10 - barkod okutma artık `entryType`'tan BAĞIMSIZ her
  // zaman kullanılabilir (manuel miktar girişiyle BİRLİKTE), bu yüzden odaklanma artık moda bakmaz.
  useEffect(() => {
    if (header?.status === 'PENDING') inputRef.current?.focus()
  }, [header?.status])

  // bkz. PROGRESS madde 180 - canlı bulgu: beklenen miktarı aşan bir okutma artık backend'de
  // varsayılan olarak REDDEDİLİR (sensör/çift tetikleme koruması) - depo görevlisi bunun
  // GERÇEKTEN fazla bir teslimat olduğunu biliyorsa açık bir onayla ("Fazla Kabul") devam
  // edebilir; bu durumda fiş complete()'te ayrı, görünür bir durumda (OVER_RECEIVED) işaretlenir.
  const onScan = async (e: FormEvent) => {
    e.preventDefault()
    if (!barcodeInput.trim()) return
    const barcode = barcodeInput.trim()
    setBarcodeInput('')
    try {
      const res = await apiClient.post<WmsInboundHeader>(`/api/wms/inbound/${id}/scan`, { barcode })
      setHeader(res.data)
      playTone(880, 0.12)
    } catch (err) {
      const message = (err as { response?: { data?: { message?: string } } })?.response?.data?.message
      const isOverReceipt = message?.includes('fazla okutma engellendi')
      if (isOverReceipt && await confirmDialog(`${message}\n\nDepoya gerçekten fazla mal geldiyse "Tamam" ile fazla kabulü onaylayın.`)) {
        try {
          const res = await apiClient.post<WmsInboundHeader>(`/api/wms/inbound/${id}/scan`, { barcode, allowOverReceipt: true })
          setHeader(res.data)
          playTone(880, 0.12)
        } catch (err2) {
          const message2 = (err2 as { response?: { data?: { message?: string } } })?.response?.data?.message
          showNotification({ type: 'error', title: 'Barkod Okutulamadı', message: message2 ?? 'Barkod okutulamadı' })
          playTone(220, 0.35)
        }
      } else {
        showNotification({ type: 'error', title: 'Barkod Okutulamadı', message: message ?? 'Barkod okutulamadı' })
        playTone(220, 0.35)
      }
    } finally {
      inputRef.current?.focus()
    }
  }

  const setAcceptedQty = async (itemId: number, value: string) => {
    const qty = value === '' ? 0 : Number(value)
    if (Number.isNaN(qty) || qty < 0) return
    const res = await apiClient.put<WmsInboundHeader>(`/api/wms/inbound/${id}/items/${itemId}`, { acceptedQty: qty })
    setHeader(res.data)
  }

  const updateLotEditField = (itemId: number, field: keyof LotEdit, value: string) => {
    setLotEdits((prev) => ({ ...prev, [itemId]: { ...(prev[itemId] ?? emptyLotEdit), [field]: value } }))
  }

  const saveLotEdit = async (item: NonNullable<WmsInboundHeader['items']>[number]) => {
    if (item.id == null) return
    const edit = lotEdits[item.id] ?? emptyLotEdit
    const res = await apiClient.put<WmsInboundHeader>(`/api/wms/inbound/${id}/items/${item.id}`, {
      acceptedQty: item.acceptedQty ?? 0,
      lotNo: edit.lotNo || null,
      serialNo: edit.serialNo || null,
      productionDate: edit.productionDate || null,
      expiryDate: edit.expiryDate || null,
      supplierBatchRef: edit.supplierBatchRef || null,
    })
    setHeader(res.data)
  }

  const complete = async () => {
    setSaving(true)
    try {
      await apiClient.post(`/api/wms/inbound/${id}/complete`)
      showNotification({ type: 'success', title: 'Mal Kabul Tamamlandı', message: 'Depo stoğu güncellendi.' })
      navigate('/wms/inbound')
    } catch (err) {
      const message = (err as { response?: { data?: { message?: string } } })?.response?.data?.message
      showNotification({ type: 'error', title: 'Tamamlanamadı', message: message ?? 'Fiş tamamlanamadı' })
      setShowCompleteModal(false)
    } finally {
      setSaving(false)
    }
  }

  if (!header) {
    return <p className="form-hint">Yükleniyor...</p>
  }

  if (header.status !== 'PENDING') {
    return (
      <div>
        <PageHeader breadcrumb={['Depo Lojistik', 'İşlemler', 'Mal Kabul']} title={`Mal Kabul (${header.inboundNo})`} />
        <div className="card">
          <p className="form-hint">Bu fiş artık işlenemez (durum: {header.status}).</p>
          <button type="button" className="btn btn-secondary" onClick={() => navigate('/wms/inbound')}>
            Listeye Dön
          </button>
        </div>
      </div>
    )
  }

  return (
    <div>
      <PageHeader
        breadcrumb={['Depo Lojistik', 'İşlemler', 'Mal Kabul Listesi', header.inboundNo ?? '']}
        title={`Mal Kabul Yap (${header.inboundNo})`}
        badge={{ icon: ScanLine, text: 'MANUEL + BARKOD' }}
      />

      <div className="card" style={{ marginBottom: 'var(--space-4)' }}>
        <p style={{ margin: 0 }}>
          <strong>Depo:</strong> {header.warehouseName} &nbsp; | &nbsp; <strong>Tedarikçi:</strong> {header.partyName ?? '-'}
        </p>
      </div>

      {/* bkz. UI/UX Yeniden Tasarım Paketi madde 10 - barkod okutma alanı artık `entryType`'tan
          BAĞIMSIZ HER ZAMAN mevcut (aşağıdaki manuel Kabul Edilen Miktar kutularıyla BİRLİKTE
          kullanılabilir) - eski "yalnızca BARCODE modu" kısıtı kaldırıldı. */}
      <div className="card" style={{ marginBottom: 'var(--space-4)' }}>
        <h3 style={{ marginTop: 0 }}>🔍 Barkod Okutun</h3>
        <form onSubmit={onScan}>
          <input
            ref={inputRef}
            type="text"
            value={barcodeInput}
            onChange={(e) => setBarcodeInput(e.target.value)}
            onBlur={() => setTimeout(() => inputRef.current?.focus(), 50)}
            autoFocus
            placeholder="Barkod okutun veya yazıp Enter'a basın..."
            style={{ fontSize: '1.1rem', padding: '0.75rem' }}
          />
        </form>
      </div>

      <div className="report-table-scroll">
        <table className="items-table">
          <thead>
            <tr>
              <th>Ürün</th>
              <th style={{ textAlign: 'center' }}>Birim</th>
              <th style={{ textAlign: 'center' }}>Beklenen Miktar</th>
              <th style={{ textAlign: 'center' }}>Kabul Edilen Miktar</th>
              <th>Lot/Seri/SKT</th>
            </tr>
          </thead>
          <tbody>
            {header.items.map((it) => {
              const tracked = it.trackingType && it.trackingType !== 'NONE'
              const edit = (it.id != null && lotEdits[it.id]) || emptyLotEdit
              return (
                <tr key={it.id}>
                  <td>{it.productName ?? `#${it.productId}`}</td>
                  <td style={{ textAlign: 'center' }}><UnitText code={it.unit} fallback="ADET" /></td>
                  <td style={{ textAlign: 'center' }}>{it.expectedQty}</td>
                  <td style={{ textAlign: 'center' }}>
                    <input
                      type="number"
                      min={0}
                      value={it.acceptedQty ?? 0}
                      onChange={(e) => setAcceptedQty(it.id!, e.target.value)}
                      style={{ width: '6rem', textAlign: 'center' }}
                    />
                  </td>
                  <td>
                    {!tracked ? (
                      <span className="form-hint">-</span>
                    ) : (
                      <div style={{ display: 'flex', flexWrap: 'wrap', gap: '0.4rem' }}>
                        {(it.trackingType === 'LOT' || it.trackingType === 'LOT_EXPIRY') && (
                          <input
                            type="text"
                            placeholder="Lot/Parti No *"
                            value={edit.lotNo}
                            onChange={(e) => updateLotEditField(it.id!, 'lotNo', e.target.value)}
                            onBlur={() => saveLotEdit(it)}
                            style={{ width: '9rem' }}
                          />
                        )}
                        {it.trackingType === 'SERIAL' && (
                          <input
                            type="text"
                            placeholder="Seri No *"
                            value={edit.serialNo}
                            onChange={(e) => updateLotEditField(it.id!, 'serialNo', e.target.value)}
                            onBlur={() => saveLotEdit(it)}
                            style={{ width: '9rem' }}
                          />
                        )}
                        {it.trackingType === 'LOT_EXPIRY' && (
                          <input
                            type="date"
                            title="Son Kullanma Tarihi *"
                            value={edit.expiryDate}
                            onChange={(e) => updateLotEditField(it.id!, 'expiryDate', e.target.value)}
                            onBlur={() => saveLotEdit(it)}
                            style={{ width: '9.5rem' }}
                          />
                        )}
                      </div>
                    )}
                  </td>
                </tr>
              )
            })}
          </tbody>
        </table>
      </div>

      <div className="card-actions" style={{ marginTop: 'var(--space-4)' }}>
        <button type="button" className="btn btn-secondary" onClick={() => navigate('/wms/inbound')}>
          Vazgeç
        </button>
        <button type="button" className="btn btn-primary" onClick={() => setShowCompleteModal(true)}>
          Mal Kabulü Tamamla
        </button>
      </div>

      {showCompleteModal && (
        <Modal title="Mal Kabulü Tamamla" onClose={() => setShowCompleteModal(false)}>
          <p>
            Kabul edilen miktarlar depo stoğuna işlenecek{header.warehouseName ? ` (${header.warehouseName})` : ''}. Bu işlemden sonra fiş
            üzerinde miktar değişikliği yapılamaz. Onaylıyor musunuz?
          </p>
          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={() => setShowCompleteModal(false)}>
              Vazgeç
            </button>
            <button type="button" className="btn btn-primary" disabled={saving} onClick={complete}>
              Evet, Tamamla
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}
