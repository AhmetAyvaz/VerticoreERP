import { useEffect, useRef, useState, type FormEvent } from 'react'
import { apiClient } from '../api/client'
import type { WmsInboundItem } from '../api/types'
import { Modal } from './Modal'
import { useNotification } from '../layout/NotificationContext'
import { UnitText } from '../hooks/useUnitLabel'

/** bkz. StockCountingScannerPage.tsx / WmsInboundProcessPage.tsx - AYNI Web Audio API bip senteziyle. */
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
 * bkz. UI/UX Yeniden Tasarım Paketi madde 10 - barkod okutmalı atama ekranı. Sırayla İKİ barkod
 * okutulur: (a) ürün barkodu - kalemin ürününe ait DEĞİLSE reddedilir (fiziksel doğrulama), (b)
 * raf/lokasyon barkodu - aynı depoya ait olmalı (WmsInboundProcessPage.tsx'teki AYNI odaklanmış-
 * input + Enter + ton geri bildirimi deseni). Kısmi yerleştirme için Miktar alanı düzenlenebilir
 * (varsayılan: kalemin tam miktarı - bkz. WmsInboundService#putaway).
 */
export function WmsPutawayScanModal({ item, onClose, onDone }: { item: WmsInboundItem; onClose: () => void; onDone: () => void }) {
  const { showNotification } = useNotification()
  const [productBarcode, setProductBarcode] = useState('')
  const [productConfirmed, setProductConfirmed] = useState(false)
  const [locationBarcode, setLocationBarcode] = useState('')
  const [quantity, setQuantity] = useState(String(item.acceptedQty ?? 0))
  const [saving, setSaving] = useState(false)
  const productInputRef = useRef<HTMLInputElement>(null)
  const locationInputRef = useRef<HTMLInputElement>(null)

  useEffect(() => {
    productInputRef.current?.focus()
  }, [])

  const confirmProduct = (e: FormEvent) => {
    e.preventDefault()
    if (!productBarcode.trim()) return
    // bkz. sınıf yorumu - nihai doğrulama SUNUCUDA yapılır (submit anında); burada yalnızca akışı
    // ikinci adıma (lokasyon) ilerletiyoruz, ton geri bildirimi ile.
    setProductConfirmed(true)
    playTone(880, 0.1)
    setTimeout(() => locationInputRef.current?.focus(), 50)
  }

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    if (!locationBarcode.trim()) return
    const qty = Number(quantity)
    if (!qty || qty <= 0) {
      showNotification({ type: 'error', title: 'Doğrulama', message: 'Miktar 0\'dan büyük olmalıdır.' })
      return
    }
    setSaving(true)
    try {
      await apiClient.post('/api/wms/inbound/putaway/scan', {
        itemId: item.id,
        productBarcode: productBarcode.trim(),
        locationBarcode: locationBarcode.trim(),
        quantity: qty,
      })
      playTone(880, 0.15)
      showNotification({ type: 'success', title: 'Yerleştirildi', message: 'Ürün hedef lokasyona taşındı.' })
      onDone()
    } catch (err) {
      const e2 = err as { response?: { data?: { message?: string } } }
      playTone(220, 0.35)
      showNotification({ type: 'error', title: 'Yerleştirilemedi', message: e2.response?.data?.message ?? 'Yerleştirilemedi' })
      // bkz. sınıf yorumu - ürün barkoduyla İLGİLİ bir ret ise (bulunamadı VEYA kalemin ürünüyle
      // eşleşmiyor - backend'in İKİ farklı hata mesajı da "ürün" geçer) akış birinci adıma (ürün)
      // geri döner; lokasyon barkoduyla/lokasyon stoğuyla ilgili bir ret ise (bulunamadı, başka
      // depoya ait, VEYA "Lokasyon stoğu negatife düşemez" - staging'de yeterli stok yok) yalnızca
      // lokasyon alanı sıfırlanır. Önceki sürüm yalnızca küçük harfli "lokasyon" arıyordu -
      // cümle başında büyük harfle başlayan "Lokasyon stoğu negatife düşemez" mesajını
      // KAÇIRIYORDU (case-sensitive karşılaştırma), yanlışlıkla ürün adımına geri dönüyordu.
      const msg = (e2.response?.data?.message ?? '').toLowerCase()
      if (msg.includes('lokasyon')) {
        setLocationBarcode('')
        setTimeout(() => locationInputRef.current?.focus(), 50)
      } else {
        setProductConfirmed(false)
        setProductBarcode('')
        setTimeout(() => productInputRef.current?.focus(), 50)
      }
    } finally {
      setSaving(false)
    }
  }

  return (
    <Modal title={`Yerleştir: ${item.productName ?? `#${item.productId}`}`} onClose={onClose}>
      <p className="form-hint" style={{ marginTop: 0 }}>
        Beklenen ürün: <strong>{item.productName}</strong> (<UnitText code={item.unit} fallback="ADET" />) — kalan miktar: <strong>{item.acceptedQty}</strong>
      </p>

      {!productConfirmed ? (
        <form onSubmit={confirmProduct}>
          <label>
            1. Ürün Barkodunu Okutun
            <input
              ref={productInputRef}
              type="text"
              value={productBarcode}
              onChange={(e) => setProductBarcode(e.target.value)}
              placeholder="Ürün barkodunu okutun veya yazıp Enter'a basın..."
              style={{ fontSize: '1.05rem', padding: '0.65rem' }}
              autoFocus
            />
          </label>
        </form>
      ) : (
        <form onSubmit={submit}>
          <label>
            1. Ürün Barkodu <span className="status-badge status-badge-green">✓ Okutuldu</span>
            <input value={productBarcode} disabled style={{ padding: '0.65rem' }} />
          </label>
          <label style={{ marginTop: '0.75rem', display: 'block' }}>
            2. Raf / Lokasyon Barkodunu Okutun
            <input
              ref={locationInputRef}
              type="text"
              value={locationBarcode}
              onChange={(e) => setLocationBarcode(e.target.value)}
              placeholder="Lokasyon barkodunu okutun veya yazıp Enter'a basın..."
              style={{ fontSize: '1.05rem', padding: '0.65rem' }}
            />
          </label>
          <label style={{ marginTop: '0.75rem', display: 'block', maxWidth: '10rem' }}>
            Miktar
            <input
              type="number"
              min={0}
              max={item.acceptedQty}
              step="0.001"
              value={quantity}
              onChange={(e) => setQuantity(e.target.value)}
            />
            <span className="form-hint">Tam miktardan azını girerseniz kalan miktar "bekliyor" olarak kalır.</span>
          </label>
          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={onClose} disabled={saving}>
              Vazgeç
            </button>
            <button type="submit" className="btn btn-primary" disabled={saving || !locationBarcode.trim()}>
              {saving ? 'Yerleştiriliyor...' : 'Yerleştir'}
            </button>
          </div>
        </form>
      )}
    </Modal>
  )
}
