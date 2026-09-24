import { Eye, EyeOff, Minus, Pause, Plus, ScanLine, Trash2, Volume2, VolumeX, Zap } from 'lucide-react'
import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { StockCounting, StockCountingLine } from '../../api/types'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { UnitText } from '../../hooks/useUnitLabel'

const MULTIPLIER_PATTERN = /^(\d+)[xX*](.+)$/

/** bkz. madde 87 (StockCountingScannerPage.tsx) - AYNI Web Audio API bip senteziyle. */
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
 * bkz. "ÇOKLU PERSONEL DESTEKLİ STOK SAYIM MODÜLÜ" master prompt bölüm 2 (Sayfa 2 - Barkodlu
 * Sayım Ekranı, `/inventory/counting/scanner/:id` - [Sidebar'da Gizli]). Mobil öncelikli, sade
 * arayüz - el terminali/telefon ekranına uyumlu (Responsive).
 *
 * <p>"Eşzamanlı Sayım & Konsolidasyon (Multi-User Guard)" - bu sayfa BAŞKA bir cihazdaki
 * personelin AYNI ANDA okuttuğu ürünleri GÖRMEZ (canlı/WebSocket senkron bu görevin kapsamı
 * DIŞINDA) - ama HER aksiyondan (okutma/+1/-1/sil) sonra backend'in döndürdüğü GÜNCEL konsolide
 * listeyi gösterir, yani sayfa yeniden açıldığında/yenilendiğinde diğer katılımcıların
 * katkıları OTOMATİK görünür (backend zaten append-only, kayıp veri YOK - bkz.
 * StockCountingService).
 *
 * <p>"Dinamik Stok Görünürlüğü" - {@link StockCounting.isBlindCounting} true iken hiçbir
 * satırda Sistem Stoğu gösterilmez; false iken backend'in ZATEN gönderdiği (Kör/Açık ayrımı
 * backend'de yapılır, bkz. StockCountingService#resolveSystemQuantities) `systemQuantity`
 * değeri "Sistem Stoğu: N" olarak gösterilir.
 */
export function StockCountingScannerPage() {
  const { id: idParam } = useParams()
  const id = Number(idParam)
  const navigate = useNavigate()
  const [counting, setCounting] = useState<StockCounting | null>(null)
  const [inputValue, setInputValue] = useState('')
  const [soundEnabled, setSoundEnabled] = useState(true)
  const [lastScanned, setLastScanned] = useState<{ line: StockCountingLine; addedQty: number } | null>(null)
  const [flashProductId, setFlashProductId] = useState<number | null>(null)
  const [errorToast, setErrorToast] = useState<string | null>(null)
  const [showCompleteModal, setShowCompleteModal] = useState(false)
  const [saving, setSaving] = useState(false)
  const { showNotification } = useNotification()
  const inputRef = useRef<HTMLInputElement>(null)

  const load = () => {
    apiClient.get<StockCounting>(`/api/inventory/counting/${id}`).then((res) => setCounting(res.data))
  }

  useEffect(load, [id])

  useEffect(() => {
    if (counting?.status === 'SAYIMDA') inputRef.current?.focus()
  }, [counting?.status])

  // bkz. GÖREV bölüm 2 "Auto-Focus" - blur 50ms icinde geri alinir, AMA miktar/sil
  // butonlarina (`data-qty-control`) tiklandiysa odak ORADA birakilir.
  const onInputBlur = (e: React.FocusEvent<HTMLInputElement>) => {
    const next = e.relatedTarget as HTMLElement | null
    if (next?.closest('[data-qty-control]')) return
    setTimeout(() => inputRef.current?.focus(), 50)
  }

  const handleScan = async (e: FormEvent) => {
    e.preventDefault()
    if (!inputValue.trim()) return
    const raw = inputValue.trim()
    setInputValue('')

    const match = raw.match(MULTIPLIER_PATTERN)
    const addedQty = match ? Number(match[1]) : 1

    try {
      const res = await apiClient.post<StockCounting>(`/api/inventory/counting/${id}/scan`, { barcode: raw })
      setCounting(res.data)
      const barcodeOnly = match ? match[2].trim() : raw
      const topLine = res.data.lines.find((l) => l.barcode === barcodeOnly) ?? res.data.lines[0]
      if (topLine) {
        setLastScanned({ line: topLine, addedQty })
        setFlashProductId(topLine.productId)
        setTimeout(() => setFlashProductId(null), 1000)
      }
      if (soundEnabled) playTone(880, 0.12)
    } catch (err) {
      const message = (err as { response?: { data?: { message?: string } } })?.response?.data?.message
      setErrorToast(message ?? 'Barkod okutulamadı')
      if (soundEnabled) playTone(220, 0.35)
      setTimeout(() => setErrorToast(null), 3000)
    } finally {
      inputRef.current?.focus()
    }
  }

  const adjustQuantity = async (line: StockCountingLine, delta: number) => {
    const res = await apiClient.post<StockCounting>(`/api/inventory/counting/${id}/adjust`, { productId: line.productId, delta })
    setCounting(res.data)
  }

  const removeProduct = async (line: StockCountingLine) => {
    const res = await apiClient.post<StockCounting>(`/api/inventory/counting/${id}/remove-product`, { productId: line.productId })
    setCounting(res.data)
  }

  const pauseCounting = async () => {
    await apiClient.post(`/api/inventory/counting/${id}/pause`)
    navigate('/inventory/counting/list')
  }

  const completeCounting = async () => {
    setSaving(true)
    try {
      await apiClient.post(`/api/inventory/counting/${id}/complete`)
      navigate(`/inventory/counting/diff-analysis/${id}`)
    } catch (err) {
      const message = (err as { response?: { data?: { message?: string } } })?.response?.data?.message
      showNotification({ type: 'error', title: 'Sayım Tamamlanamadı', message: message ?? 'Sayım tamamlanamadı' })
      setShowCompleteModal(false)
    } finally {
      setSaving(false)
    }
  }

  if (!counting) {
    return <p className="form-hint">Yükleniyor...</p>
  }

  if (counting.status !== 'SAYIMDA') {
    return (
      <div>
        <PageHeader breadcrumb={['Stok Yönetimi', 'İşlemler', 'Barkodlu Stok Sayım']} title={`Barkodlu Sayım Ekrani (${counting.countingNumber})`} badge={{ icon: ScanLine, text: counting.status }} />
        <div className="card">
          <p className="form-hint">Bu sayim su anda okutmaya kapali (durum: {counting.status}). Sayim Fisleri listesine donun.</p>
          <button type="button" className="btn btn-secondary" onClick={() => navigate('/inventory/counting/list')}>
            Listeye Dön
          </button>
        </div>
      </div>
    )
  }

  const totalItems = counting.lines.length
  const totalPieces = counting.lines.reduce((sum, l) => sum + l.countedQuantity, 0)

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yönetimi', 'İşlemler', 'Barkodlu Stok Sayım']}
        title={`Barkodlu Sayım Ekrani (${counting.countingNumber})`}
        badge={{ icon: counting.isBlindCounting ? EyeOff : Eye, text: counting.isBlindCounting ? 'Kör Sayım' : 'Açık Sayım' }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem' }}>
            <button type="button" className="btn btn-secondary" onClick={() => setSoundEnabled((s) => !s)} title="Ses ac/kapa">
              {soundEnabled ? <Volume2 size={16} /> : <VolumeX size={16} />} Ses: {soundEnabled ? 'Açık' : 'Kapalı'}
            </button>
            <button type="button" className="btn btn-secondary" onClick={pauseCounting}>
              <Pause size={16} /> Sayımı Duraklat
            </button>
          </div>
        }
      />

      {errorToast && (
        <div
          style={{
            background: '#fee2e2',
            color: '#b91c1c',
            border: '1px solid #fecaca',
            borderRadius: 'var(--radius-md)',
            padding: '0.75rem 1rem',
            marginBottom: 'var(--space-4)',
            fontWeight: 600,
          }}
        >
          🚨 {errorToast}
        </div>
      )}

      <div className="card" style={{ marginBottom: 'var(--space-4)' }}>
        <p style={{ margin: 0 }}>
          <strong>Depo:</strong> {counting.warehouseName} &nbsp; | &nbsp; <strong>Sorumlu:</strong> {counting.responsibleName ?? '-'}
        </p>
        {counting.participantNames.length > 0 && (
          <p style={{ margin: '0.4rem 0 0' }}>
            <strong>Katilanlar:</strong>{' '}
            {counting.participantNames.map((name, idx) => (
              <span key={idx} className="status-badge status-default" style={{ marginRight: '0.25rem' }}>
                {name}
              </span>
            ))}
          </p>
        )}
      </div>

      <div className="card" style={{ marginBottom: 'var(--space-4)' }}>
        <h3 style={{ marginTop: 0 }}>🔍 Barkod veya Hızlı Miktar Okutun</h3>
        <form onSubmit={handleScan}>
          <input
            ref={inputRef}
            type="text"
            value={inputValue}
            onChange={(e) => setInputValue(e.target.value)}
            onBlur={onInputBlur}
            autoFocus
            placeholder="Barkod okutun veya yazıp Enter'a basın..."
            style={{ fontSize: '1.1rem', padding: '0.75rem' }}
          />
        </form>
        <p className="form-hint">💡 İpucu: Koli içi çoklu sayım için &quot;50*BARKOD&quot; veya &quot;50xBARKOD&quot; yazıp okutabilirsiniz.</p>
      </div>

      {lastScanned && (
        <div className="card" style={{ marginBottom: 'var(--space-4)', borderColor: '#10b981' }}>
          <h4 style={{ margin: 0, color: '#059669' }}>🟢 Son Okutulan Ürün</h4>
          <p style={{ margin: '0.4rem 0 0' }}>
            [{lastScanned.line.barcode}] - {lastScanned.line.productName ?? lastScanned.line.stockCode} (Eklenen: +{lastScanned.addedQty}{' '}
            <UnitText code={lastScanned.line.unit} fallback="ADET" /> | Toplam: {lastScanned.line.countedQuantity} <UnitText code={lastScanned.line.unit} fallback="ADET" />)
          </p>
        </div>
      )}

      <h3>
        Sayilan Urun Listesi (Toplam: {totalItems} Kalem / {totalPieces} Parca)
      </h3>
      <div className="report-table-scroll">
        <table className="items-table">
          <thead>
            <tr>
              <th>Stok Kodu</th>
              <th>Ürün Adı</th>
              <th style={{ textAlign: 'center' }}>Birim</th>
              <th style={{ textAlign: 'center' }}>Sayılan Miktar</th>
              {!counting.isBlindCounting && <th style={{ textAlign: 'center' }}>Sistem Stoğu</th>}
              <th style={{ textAlign: 'center' }}>Aksiyon</th>
            </tr>
          </thead>
          <tbody>
            {counting.lines.length === 0 && (
              <tr>
                <td colSpan={counting.isBlindCounting ? 5 : 6} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                  Henüz ürün okutulmadi.
                </td>
              </tr>
            )}
            {counting.lines.map((line) => (
              <tr key={line.productId} className={flashProductId === line.productId ? 'stock-counting-row-flash' : undefined}>
                <td>{line.stockCode}</td>
                <td>{line.productName}</td>
                <td style={{ textAlign: 'center' }}><UnitText code={line.unit} fallback="ADET" /></td>
                <td style={{ textAlign: 'center' }}>
                  <div style={{ display: 'inline-flex', alignItems: 'center', gap: '0.4rem' }}>
                    <button type="button" data-qty-control className="btn btn-secondary btn-sm" onClick={() => adjustQuantity(line, -1)} title="-1">
                      <Minus size={13} />
                    </button>
                    <strong style={{ minWidth: '2.5rem', display: 'inline-block' }}>{line.countedQuantity}</strong>
                    <button type="button" data-qty-control className="btn btn-secondary btn-sm" onClick={() => adjustQuantity(line, 1)} title="+1">
                      <Plus size={13} />
                    </button>
                  </div>
                </td>
                {!counting.isBlindCounting && (
                  <td style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>{line.systemQuantity ?? 0} <UnitText code={line.unit} fallback="ADET" /></td>
                )}
                <td style={{ textAlign: 'center' }}>
                  <button type="button" data-qty-control className="btn btn-danger btn-sm" onClick={() => removeProduct(line)} title="Sil">
                    <Trash2 size={13} />
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <div className="card-actions" style={{ marginTop: 'var(--space-4)' }}>
        <button type="button" className="btn btn-primary" onClick={() => setShowCompleteModal(true)}>
          <Zap size={14} /> Sayımı Tamamla
        </button>
      </div>

      {showCompleteModal && (
        <Modal title="Sayımı Tamamla" onClose={() => setShowCompleteModal(false)}>
          <p>
            Sayimi tamamlamak istediginize emin misiniz? Deponun anlik stok durumu bu anda kilitlenecek ve fatura durumu &quot;Onay Bekliyor&quot;a
            gececektir. Tamamlandiktan sonra bu sayimda degisiklik yapilamaz.
          </p>
          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={() => setShowCompleteModal(false)}>
              Vazgeç
            </button>
            <button type="button" className="btn btn-primary" onClick={completeCounting} disabled={saving}>
              Evet, Tamamla
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}
