import { confirmDialog } from './ConfirmDialog'
import { ArrowLeft, ArrowRight, Star, Trash2, Upload } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { apiClient } from '../api/client'
import type { ProductImage } from '../api/types'
import { useNotification } from '../layout/NotificationContext'

const MAX_DIMENSION = 1000
const JPEG_QUALITY = 0.75

/** Tarayıcıda (Canvas) görseli makul bir boyuta küçültüp JPEG data URI'a çevirir - DB'de
 * `Company.logoDataUri` ile AYNI desen (bkz. ProductImage.java sınıf yorumu), satır boyutu
 * kontrol altında kalır. */
function resizeToDataUri(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader()
    reader.onerror = () => reject(new Error('Dosya okunamadı'))
    reader.onload = () => {
      const img = new Image()
      img.onerror = () => reject(new Error('Geçersiz resim dosyası'))
      img.onload = () => {
        const scale = Math.min(1, MAX_DIMENSION / Math.max(img.width, img.height))
        const w = Math.round(img.width * scale)
        const h = Math.round(img.height * scale)
        const canvas = document.createElement('canvas')
        canvas.width = w
        canvas.height = h
        const ctx = canvas.getContext('2d')
        if (!ctx) return reject(new Error('Canvas desteklenmiyor'))
        ctx.drawImage(img, 0, 0, w, h)
        resolve(canvas.toDataURL('image/jpeg', JPEG_QUALITY))
      }
      img.src = String(reader.result)
    }
    reader.readAsDataURL(file)
  })
}

/** bkz. sınıf yorumu - yeni (henüz kaydedilmemiş) bir üründe resim henüz sunucuya YÜKLENEMEZ
 * (productId yok), bu yüzden geçici bir istemci-içi kimlikle tutulur; ürün kaydedildiğinde
 * ProductFormPage bu listeyi sırayla gerçek POST/primary çağrılarına çevirir. */
export type PendingProductImage = { tempId: number; dataUri: string; isPrimary: boolean }
let pendingSeq = 1

/**
 * bkz. UI/UX Yeniden Tasarım Paketi madde 11 - Ürün çoklu resim. Ürün formunda "Ürün Resimleri"
 * bölümünde kullanılır. `productId` verilmişse (düzenleme modu) doğrudan sunucuya karşı çalışır;
 * verilmemişse (yeni ürün, henüz kaydedilmedi) `pending`/`onPendingChange` ile İSTEMCİ-İÇİ bir
 * bekleyen-resim listesi yönetir - kaydet'e basılınca ProductFormPage bunları sunucuya yükler.
 */
export function ProductImageGallery({
  productId,
  pending,
  onPendingChange,
}: {
  productId?: number
  pending?: PendingProductImage[]
  onPendingChange?: (next: PendingProductImage[]) => void
}) {
  const { showNotification } = useNotification()
  const [serverImages, setServerImages] = useState<ProductImage[]>([])
  const [uploading, setUploading] = useState(false)
  const fileInputRef = useRef<HTMLInputElement>(null)
  const isLocal = productId == null

  const load = () => {
    if (isLocal) return
    apiClient.get<ProductImage[]>(`/api/inventory/products/${productId}/images`).then((res) => setServerImages(res.data))
  }
  useEffect(load, [productId])

  const images: ProductImage[] = isLocal
    ? (pending ?? []).map((p) => ({ id: p.tempId, productId: 0, imageDataUri: p.dataUri, isPrimary: p.isPrimary }))
    : serverImages

  const onFilesSelected = async (files: FileList | null) => {
    if (!files || files.length === 0) return
    setUploading(true)
    try {
      if (isLocal) {
        const next = [...(pending ?? [])]
        for (const file of Array.from(files)) {
          if (!file.type.startsWith('image/')) continue
          const dataUri = await resizeToDataUri(file)
          next.push({ tempId: pendingSeq++, dataUri, isPrimary: next.length === 0 })
        }
        onPendingChange?.(next)
      } else {
        for (const file of Array.from(files)) {
          if (!file.type.startsWith('image/')) continue
          const dataUri = await resizeToDataUri(file)
          await apiClient.post(`/api/inventory/products/${productId}/images`, { imageDataUri: dataUri })
        }
        load()
      }
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Yüklenemedi', message: err?.message ?? 'Resim yüklenemedi.' })
    } finally {
      setUploading(false)
      if (fileInputRef.current) fileInputRef.current.value = ''
    }
  }

  const onDelete = async (img: ProductImage) => {
    if (!await confirmDialog('Bu resim silinsin mi?')) return
    if (isLocal) {
      const next = (pending ?? []).filter((p) => p.tempId !== img.id)
      if (img.isPrimary && next.length > 0) next[0] = { ...next[0], isPrimary: true }
      onPendingChange?.(next)
      return
    }
    await apiClient.delete(`/api/inventory/products/${productId}/images/${img.id}`)
    load()
  }

  const onSetPrimary = async (img: ProductImage) => {
    if (isLocal) {
      onPendingChange?.((pending ?? []).map((p) => ({ ...p, isPrimary: p.tempId === img.id })))
      return
    }
    await apiClient.put(`/api/inventory/products/${productId}/images/${img.id}/primary`)
    load()
  }

  const move = async (index: number, dir: -1 | 1) => {
    const next = [...images]
    const target = index + dir
    if (target < 0 || target >= next.length) return
    ;[next[index], next[target]] = [next[target], next[index]]
    if (isLocal) {
      onPendingChange?.(next.map((i) => ({ tempId: i.id!, dataUri: i.imageDataUri, isPrimary: i.isPrimary ?? false })))
      return
    }
    setServerImages(next)
    await apiClient.put(`/api/inventory/products/${productId}/images/reorder`, {
      orderedImageIds: next.map((i) => i.id),
    })
  }

  return (
    <div>
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(120px, 1fr))', gap: '0.75rem', marginBottom: '0.75rem' }}>
        {images.map((img, index) => (
          <div
            key={img.id}
            style={{
              position: 'relative',
              border: img.isPrimary ? '2px solid var(--color-primary)' : '1px solid var(--color-border)',
              borderRadius: 'var(--radius-md, 6px)',
              overflow: 'hidden',
              aspectRatio: '1 / 1',
            }}
          >
            <img src={img.imageDataUri} alt="" style={{ width: '100%', height: '100%', objectFit: 'cover', display: 'block' }} />
            {img.isPrimary && (
              <span className="status-badge status-badge-green" style={{ position: 'absolute', top: 4, left: 4, fontSize: '0.65rem' }}>
                Ana Resim
              </span>
            )}
            <div style={{ position: 'absolute', bottom: 4, left: 4, right: 4, display: 'flex', justifyContent: 'space-between', gap: '0.25rem' }}>
              <div style={{ display: 'flex', gap: '0.2rem' }}>
                <button type="button" className="icon-btn" title="Sola Taşı" onClick={() => move(index, -1)} disabled={index === 0}>
                  <ArrowLeft size={13} />
                </button>
                <button type="button" className="icon-btn" title="Sağa Taşı" onClick={() => move(index, 1)} disabled={index === images.length - 1}>
                  <ArrowRight size={13} />
                </button>
              </div>
              <div style={{ display: 'flex', gap: '0.2rem' }}>
                {!img.isPrimary && (
                  <button type="button" className="icon-btn" title="Ana Resim Yap" onClick={() => onSetPrimary(img)}>
                    <Star size={13} />
                  </button>
                )}
                <button type="button" className="icon-btn icon-btn-danger" title="Sil" onClick={() => onDelete(img)}>
                  <Trash2 size={13} />
                </button>
              </div>
            </div>
          </div>
        ))}
      </div>
      <input
        ref={fileInputRef}
        type="file"
        accept="image/*"
        multiple
        style={{ display: 'none' }}
        onChange={(e) => onFilesSelected(e.target.files)}
      />
      <button type="button" className="btn btn-secondary btn-sm" onClick={() => fileInputRef.current?.click()} disabled={uploading}>
        <Upload size={14} /> {uploading ? 'Yükleniyor...' : 'Resim Yükle'}
      </button>
    </div>
  )
}
