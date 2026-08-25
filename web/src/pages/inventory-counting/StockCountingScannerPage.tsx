import { Minus, Plus, ScanLine, Trash2, Volume2, VolumeX, X } from 'lucide-react'
import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { StockCounting, StockCountingLine, Warehouse } from '../../api/types'
import { PageHeader } from '../../components/PageHeader'

const MULTIPLIER_PATTERN = /^(\d+)[xX*](.+)$/

/** bkz. GÖREV "Seri Okutma & Sesli İkaz" - Web Audio API ile kısa bip; harici bir ses dosyası
 * GEREKMEDİ (oscillator ile sentezlenir). Başarılı okutma YÜKSEK (880Hz, kısa), hata DÜŞÜK
 * (220Hz, daha uzun) tonda - iki durumun kulakla da ayırt edilebilmesi için. */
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
    // Web Audio API desteklenmiyor/engellenmiş - sessizce devam edilir, sayım işlevi ETKİLENMEZ.
  }
}

/**
 * bkz. "BARKODLU STOK SAYIM VE FARK ONAY EKRANLARI" master prompt - Sayfa 1 (Scanner Mode,
 * /inventory/counting/scanner - GÖREV'in `/stock/counting/scanner`si, bu projenin STOK
 * modülünün TÜM rotalarının `/inventory/...` önekini kullandığı YERLEŞİK ilkeyle - bkz.
 * "SERP UI Refactoring... Driver Management" master prompt madde 73'teki AYNI kapsam kararı -
 * uyarlandı). Rota BİLİNÇLİ olarak id İÇERMEZ - "aktif sayım" backend'de şirket başına TEK bir
 * DRAFT kaydı olarak çözülür (bkz. StockCountingService#getOrCreateActiveDraft).
 *
 * <p>"Kör Sayım İzolasyonu" - `StockCounting`/`StockCountingLine` yanıtlarında bu sayfa
 * BİLİNÇLİ olarak `systemQuantity`yi HİÇ okumaz/göstermez (backend zaten DRAFT durumunda bu
 * alanı hiç doldurmaz - bkz. StockCountingController#getById).
 */
export function StockCountingScannerPage() {
  const navigate = useNavigate()
  const [counting, setCounting] = useState<StockCounting | null>(null)
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [inputValue, setInputValue] = useState('')
  const [soundEnabled, setSoundEnabled] = useState(true)
  const [lastScanned, setLastScanned] = useState<{ line: StockCountingLine; addedQty: number } | null>(null)
  const [flashLineId, setFlashLineId] = useState<number | null>(null)
  const [errorToast, setErrorToast] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)
  const inputRef = useRef<HTMLInputElement>(null)

  useEffect(() => {
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((res) => setWarehouses(res.data.filter((w) => w.isActive !== false)))
    apiClient.post<StockCounting>('/api/inventory/counting/active-draft', {}).then((res) => setCounting(res.data))
  }, [])

  useEffect(() => {
    inputRef.current?.focus()
  }, [counting?.id])

  // bkz. GÖREV "Olay Güdümlü Odaklanma (Event-Driven Auto-Focus)" - "Kullanıcı sayfada nereye
  // tıklarsa tıklasın (tablodaki miktar değiştirme butonları hariç), barkod input'u odağını
  // kaybetmez." blur event'i 50ms içinde focus() ile geri alınır - AMA yeni odağı alan eleman
  // `data-qty-control` taşıyorsa (satır [-1]/[+1]/Sil butonları) BU İSTİSNA uygulanmaz, kullanıcı
  // o butonla art arda etkileşebilsin diye focus ORADA bırakılır.
  const onInputBlur = (e: React.FocusEvent<HTMLInputElement>) => {
    const next = e.relatedTarget as HTMLElement | null
    if (next?.closest('[data-qty-control]')) return
    setTimeout(() => inputRef.current?.focus(), 50)
  }

  const onWarehouseChange = async (warehouseId: number) => {
    if (!counting) return
    const res = await apiClient.put<StockCounting>(`/api/inventory/counting/${counting.id}/warehouse`, {
      warehouseId,
      responsibleName: counting.responsibleName,
    })
    setCounting(res.data)
    inputRef.current?.focus()
  }

  const handleScan = async (e: FormEvent) => {
    e.preventDefault()
    if (!counting || !inputValue.trim()) return
    const raw = inputValue.trim()
    setInputValue('')

    // bkz. GÖREV "Hızlı Çarpan Parselleme (Regex Parsing)" - `^(\d+)[xX*](.+)$`. Backend AYNI
    // regex ile TEKRAR (yetkili/gerçek kaynak olarak) parse eder - burdaki parse SADECE "Son
    // Okutulan Ürün" panelinde "Eklenen: +N ADET" göstermek için, yani salt görüntüleme amaçlı.
    const match = raw.match(MULTIPLIER_PATTERN)
    const addedQty = match ? Number(match[1]) : 1

    try {
      const res = await apiClient.post<StockCounting>(`/api/inventory/counting/${counting.id}/scan`, { barcode: raw })
      setCounting(res.data)
      const topLine = res.data.lines[0]
      if (topLine) {
        setLastScanned({ line: topLine, addedQty })
        setFlashLineId(topLine.id)
        setTimeout(() => setFlashLineId(null), 1000)
      }
      if (soundEnabled) playTone(880, 0.12)
    } catch (err) {
      const message = (err as { response?: { data?: { message?: string } } })?.response?.data?.message
      setErrorToast(message ?? 'Barkod okutulamadi')
      if (soundEnabled) playTone(220, 0.35)
      setTimeout(() => setErrorToast(null), 3000)
    } finally {
      inputRef.current?.focus()
    }
  }

  const adjustQuantity = async (line: StockCountingLine, delta: number) => {
    if (!counting) return
    const newQty = Math.max(0, line.countedQuantity + delta)
    const res = await apiClient.put<StockCounting>(`/api/inventory/counting/${counting.id}/lines/${line.id}`, { quantity: newQty })
    setCounting(res.data)
  }

  const removeLine = async (line: StockCountingLine) => {
    if (!counting) return
    const res = await apiClient.delete<StockCounting>(`/api/inventory/counting/${counting.id}/lines/${line.id}`)
    setCounting(res.data)
  }

  const completeCount = async () => {
    if (!counting) return
    if (counting.lines.length === 0) {
      setErrorToast('Sayimda hic satir yok - once en az bir urun okutun')
      setTimeout(() => setErrorToast(null), 3000)
      return
    }
    if (!window.confirm('Sayimi tamamlamak istediginize emin misiniz? Tamamlandiktan sonra bu sayimda degisiklik yapilamaz.')) return
    setSaving(true)
    try {
      await apiClient.post(`/api/inventory/counting/${counting.id}/complete`)
      navigate('/inventory/counting/diff-analysis')
    } catch (err) {
      const message = (err as { response?: { data?: { message?: string } } })?.response?.data?.message
      setErrorToast(message ?? 'Sayim tamamlanamadi')
    } finally {
      setSaving(false)
    }
  }

  const cancelCount = async () => {
    if (!counting) return
    if (!window.confirm('Bu sayim iptal edilsin mi? Girilen tum satirlar kaybolmaz ama sayim kapatilir.')) return
    await apiClient.post(`/api/inventory/counting/${counting.id}/cancel`)
    navigate('/inventory/products')
  }

  const totalItems = counting?.lines.length ?? 0
  const totalPieces = counting?.lines.reduce((sum, l) => sum + l.countedQuantity, 0) ?? 0

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yonetimi', 'Islemler', 'Barkodlu Stok Sayim']}
        title={`Barkodlu Stok Sayim Ekrani${counting ? ` (${counting.countingNumber})` : ''}`}
        badge={{ icon: ScanLine, text: 'Sayim Modu' }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem' }}>
            <button type="button" className="btn btn-secondary" onClick={() => setSoundEnabled((s) => !s)} title="Ses ac/kapa">
              {soundEnabled ? <Volume2 size={16} /> : <VolumeX size={16} />} Ses: {soundEnabled ? 'Acik' : 'Kapali'}
            </button>
            <button type="button" className="btn btn-secondary" onClick={cancelCount}>
              <X size={16} /> Iptal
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
        <div className="form-grid-2">
          <label>
            Depo
            <select value={counting?.warehouseId ?? ''} onChange={(e) => onWarehouseChange(Number(e.target.value))}>
              {warehouses.map((w) => (
                <option key={w.id} value={w.id}>
                  {w.warehouseName}
                </option>
              ))}
            </select>
          </label>
          <label>
            Sorumlu
            <input
              type="text"
              value={counting?.responsibleName ?? ''}
              onChange={(e) => setCounting((c) => (c ? { ...c, responsibleName: e.target.value } : c))}
              onBlur={() => counting && onWarehouseChange(counting.warehouseId)}
              placeholder="Sayimi yapan personel"
            />
          </label>
        </div>
      </div>

      <div className="card" style={{ marginBottom: 'var(--space-4)' }}>
        <h3 style={{ marginTop: 0 }}>🔍 Barkod veya Hizli Miktar Okutun</h3>
        <form onSubmit={handleScan}>
          <input
            ref={inputRef}
            type="text"
            value={inputValue}
            onChange={(e) => setInputValue(e.target.value)}
            onBlur={onInputBlur}
            autoFocus
            placeholder="Barkod okutun veya yazip Enter'a basin..."
            style={{ fontSize: '1.1rem', padding: '0.75rem' }}
          />
        </form>
        <p className="form-hint">💡 Ipucu: Koli ici coklu sayim icin &quot;50*BARKOD&quot; veya &quot;50xBARKOD&quot; yazip okutabilirsiniz.</p>
      </div>

      {lastScanned && (
        <div className="card" style={{ marginBottom: 'var(--space-4)', borderColor: '#10b981' }}>
          <h4 style={{ margin: 0, color: '#059669' }}>🟢 Son Okutulan Urun</h4>
          <p style={{ margin: '0.4rem 0 0' }}>
            [{lastScanned.line.barcode}] - {lastScanned.line.productName ?? lastScanned.line.stockCode} (Eklenen: +{lastScanned.addedQty}{' '}
            {lastScanned.line.unit ?? 'ADET'} | Toplam: {lastScanned.line.countedQuantity} {lastScanned.line.unit ?? 'ADET'})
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
              <th>Barkod</th>
              <th>Stok Kodu</th>
              <th>Urun Adi</th>
              <th style={{ textAlign: 'center' }}>Birim</th>
              <th style={{ textAlign: 'center' }}>Sayilan Miktar</th>
              <th style={{ textAlign: 'center' }}>Aksiyon</th>
            </tr>
          </thead>
          <tbody>
            {(counting?.lines.length ?? 0) === 0 && (
              <tr>
                <td colSpan={6} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                  Henuz urun okutulmadi.
                </td>
              </tr>
            )}
            {counting?.lines.map((line) => (
              <tr key={line.id} className={flashLineId === line.id ? 'stock-counting-row-flash' : undefined}>
                <td>{line.barcode}</td>
                <td>{line.stockCode}</td>
                <td>{line.productName}</td>
                <td style={{ textAlign: 'center' }}>{line.unit ?? 'ADET'}</td>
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
                <td style={{ textAlign: 'center' }}>
                  <button type="button" data-qty-control className="btn btn-danger btn-sm" onClick={() => removeLine(line)} title="Sil">
                    <Trash2 size={13} />
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <div className="card-actions" style={{ marginTop: 'var(--space-4)' }}>
        <button type="button" className="btn btn-secondary" onClick={() => navigate('/inventory/products')}>
          💾 Taslak Kaydet
        </button>
        <button type="button" className="btn btn-primary" onClick={completeCount} disabled={saving}>
          ⚡ Sayimi Tamamla
        </button>
      </div>
    </div>
  )
}
