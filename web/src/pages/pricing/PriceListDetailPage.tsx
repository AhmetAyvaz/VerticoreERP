import { Layers, ListTree, Percent, Plus, Tag, Trash2 } from 'lucide-react'
import { Fragment, useEffect, useMemo, useState, type FormEvent } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { PriceList, PriceListItem, Product } from '../../api/types'
import { FormPageHeader } from '../../components/FormPageHeader'
import { FormSectionCard } from '../../components/FormSectionCard'
import { Modal } from '../../components/Modal'
import { LookupField } from '../../components/LookupField'
import { productLookupColumns, productDisplayLabel, productSearchText } from '../../components/lookupColumns'
import { useNotification } from '../../layout/NotificationContext'
import { todayLocalDate } from '../../utils/date'
import { DateField } from '../../components/DateField'

/** bkz. PROGRESS madde 126 FAZ 4 - Fiyat Listesi başlık + kademeli satır editörü + toplu güncelleme.
 * bkz. UI/UX Yeniden Tasarım Paketi madde 5 - boş-durum gate butonu kaldırıldı, Birim ürün seçilince
 * oto-dolan salt-okunur alan oldu, Min/Maks Miktar varsayılan gizli (satır bazlı "Kademe" ikonuyla
 * açılır), Bedelsiz işaretlenince Birim Fiyat gizlenir, header Para Birimi/Durum kaldırıldı (Durum artık
 * liste sayfasında satır-bazlı anahtar), KDV checkbox'ı KDV Hariç/Dahil ikili seçime döndü. */
type Row = PriceListItem & { key: number }

export function PriceListDetailPage() {
  const { id: idParam } = useParams()
  const id = idParam && idParam !== 'new' ? Number(idParam) : undefined
  const navigate = useNavigate()
  const { showNotification } = useNotification()

  const [products, setProducts] = useState<Product[]>([])
  const [code, setCode] = useState('')
  const [name, setName] = useState('')
  const [priceType, setPriceType] = useState<'SALES' | 'PURCHASE'>('SALES')
  // bkz. madde 5.6 - artık formda gösterilmiyor (satır bazlı Para Br. yeterli); yeni satırların
  // varsayılan para birimi ve backend'in zorunlu (nullable=false) header alanı için içeride tutulur.
  const [currency, setCurrency] = useState('TRY')
  // bkz. madde 5.6 - Durum artık bu formda düzenlenmiyor (liste sayfasında satır-bazlı Aktif/Pasif
  // anahtarına taşındı); mevcut değeri kaybetmemek için okunup aynen geri gönderilir.
  const [status, setStatus] = useState('DRAFT')
  const [priority, setPriority] = useState('10')
  const [isDefault, setIsDefault] = useState(false)
  const [fixedExchangeRate, setFixedExchangeRate] = useState('') // bkz. madde 158 F3
  const [vatIncluded, setVatIncluded] = useState(false) // bkz. madde 158 F4
  const [validFrom, setValidFrom] = useState(todayLocalDate())
  const [validTo, setValidTo] = useState('')
  const [rows, setRows] = useState<Row[]>([])
  const [expandedKeys, setExpandedKeys] = useState<Set<number>>(new Set())
  const [saving, setSaving] = useState(false)
  const [batchOpen, setBatchOpen] = useState(false)
  const keyRef = useMemo(() => ({ n: 1 }), [])

  useEffect(() => {
    apiClient.get<Product[]>('/api/inventory/products').then((res) => setProducts(res.data))
  }, [])

  useEffect(() => {
    if (!id) return
    apiClient.get<PriceList>(`/api/v1/pricing/price-lists/${id}`).then((res) => {
      const pl = res.data
      setCode(pl.code)
      setName(pl.name)
      setPriceType(pl.priceType)
      setCurrency(pl.currency ?? 'TRY')
      setStatus(pl.status ?? 'DRAFT')
      setPriority(String(pl.priority ?? 10))
      setIsDefault(!!pl.isDefault)
      setFixedExchangeRate(pl.fixedExchangeRate != null ? String(pl.fixedExchangeRate) : '')
      setVatIncluded(!!pl.vatIncluded)
      setValidFrom((pl.validFrom ?? '').slice(0, 10) || todayLocalDate())
      setValidTo((pl.validTo ?? '')?.slice(0, 10) ?? '')
      const loadedRows = (pl.items ?? []).map((it) => ({ ...it, key: keyRef.n++ }))
      setRows(loadedRows)
      // bkz. madde 5.4 - kademesi olan (varsayılan Min 1 / Maks ∞ dışına çıkan) satırlar açık gelir.
      setExpandedKeys(
        new Set(
          loadedRows
            .filter((r) => (r.minimumQuantity != null && r.minimumQuantity !== 1) || r.maximumQuantity != null)
            .map((r) => r.key),
        ),
      )
    })
  }, [id, keyRef])

  const addRow = () =>
    setRows((prev) => [
      ...prev,
      { key: keyRef.n++, productId: 0, unit: null, minimumQuantity: 1, maximumQuantity: null, unitPrice: 0, currency },
    ])
  const setRow = (key: number, patch: Partial<Row>) =>
    setRows((prev) => prev.map((r) => (r.key === key ? { ...r, ...patch } : r)))
  const toggleExpand = (key: number) =>
    setExpandedKeys((prev) => {
      const next = new Set(prev)
      if (next.has(key)) next.delete(key)
      else next.add(key)
      return next
    })
  // bkz. UI/UX Yeniden Tasarım Paketi madde 6 ek düzeltme - "Kademe Ekle" tek satırda min/max
  // GİZLEMEK/GÖSTERMEK yerine artık AYNI ürün için KENDİ Birim Fiyatı olan YENİ bir kademe satırı
  // ekler (1-5:100 / 6-10:90 / 11-50:80 / kalanı Birim Fiyat kutusundaki "genel" fiyat gibi
  // zincirleme kademe listeleri kurulabilsin diye) - backend zaten (productId,unit) başına birden
  // fazla [min,max] aralığı destekliyordu (validateNoTierOverlap), eksik olan yalnızca UI akışıydı.
  const addTier = (r: Row) => {
    const newKey = keyRef.n++
    const nextMin = r.maximumQuantity != null ? Number(r.maximumQuantity) + 1 : Number(r.minimumQuantity ?? 1) + 1
    setRows((prev) => {
      const idx = prev.findIndex((x) => x.key === r.key)
      const newRow: Row = {
        key: newKey,
        productId: r.productId,
        unit: r.unit,
        minimumQuantity: nextMin,
        maximumQuantity: null,
        unitPrice: 0,
        currency: r.currency || currency,
        isFoc: false,
      }
      const next = [...prev]
      next.splice(idx + 1, 0, newRow)
      return next
    })
    setExpandedKeys((prev) => new Set(prev).add(r.key).add(newKey))
  }

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setSaving(true)
    try {
      const payload = {
        // bkz. PROGRESS madde 158 — "Kod" elle girilmez; yeni kayıtta backend PRC-{yıl}-NNNNNN üretir.
        code: id ? code.trim() : undefined,
        name: name.trim(),
        priceType,
        currency,
        status,
        priority: Number(priority) || 10,
        isDefault,
        fixedExchangeRate: fixedExchangeRate.trim() ? Number(fixedExchangeRate) : null,
        vatIncluded,
        validFrom: `${validFrom}T00:00:00`,
        validTo: validTo ? `${validTo}T00:00:00` : null,
        items: rows
          .filter((r) => r.productId)
          .map((r) => ({
            productId: r.productId,
            unit: r.unit || null,
            minimumQuantity: Number(r.minimumQuantity) || 1,
            maximumQuantity: r.maximumQuantity === null || r.maximumQuantity === undefined ? null : Number(r.maximumQuantity),
            unitPrice: Number(r.unitPrice) || 0,
            currency: r.currency || currency,
            isFoc: !!r.isFoc,
          })),
      }
      const res = id
        ? await apiClient.put<PriceList>(`/api/v1/pricing/price-lists/${id}`, payload)
        : await apiClient.post<PriceList>('/api/v1/pricing/price-lists', payload)
      showNotification({ type: 'success', title: 'Kaydedildi', message: `${res.data.code} kaydedildi.` })
      navigate('/pricing/price-lists')
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: err.response?.data?.message ?? 'Fiyat listesi kaydedilemedi.' })
    } finally {
      setSaving(false)
    }
  }

  const numCol = { width: '110px' }

  return (
    <div className="form-page" style={{ maxWidth: 'none' }}>
      <form id="price-list-form" onSubmit={onSubmit}>
        <FormPageHeader
          backRoute="/pricing/price-lists"
          backLabel="Fiyat Listeleri"
          title={id ? `Fiyat Listesi: ${code}` : 'Yeni Fiyat Listesi'}
          formId="price-list-form"
          saving={saving}
          extraActions={
            id ? (
              <button type="button" className="btn btn-secondary" onClick={() => setBatchOpen(true)}>
                <Percent size={14} /> Toplu Güncelle
              </button>
            ) : undefined
          }
        />

        <div className="form-page-body">
          <FormSectionCard icon={Tag} title="Liste Bilgileri">
            <div className="form-grid-3">
              <label>
                Kod
                <input
                  value={id ? code : ''}
                  disabled
                  placeholder="Otomatik atanacak (PRC-...)"
                  title="Kod kayıt sırasında otomatik üretilir."
                />
              </label>
              <label>
                Ad <span style={{ color: 'var(--color-danger)' }}>*</span>
                <input value={name} onChange={(e) => setName(e.target.value)} required />
              </label>
              <label>
                Tip
                <select value={priceType} onChange={(e) => setPriceType(e.target.value as 'SALES' | 'PURCHASE')}>
                  <option value="SALES">Satış</option>
                  <option value="PURCHASE">Satın Alma</option>
                </select>
              </label>
              <label>
                Öncelik
                <input type="number" value={priority} onChange={(e) => setPriority(e.target.value)} />
                <span className="form-hint">
                  Küçük sayı daha yüksek önceliğe sahiptir (örn. 1 &gt; 10). Aynı ürün için birden fazla
                  aktif liste varsa önceliği yüksek olan kullanılır.
                </span>
              </label>
              <label>
                Geçerlilik Başlangıç
                <DateField value={validFrom} onChange={(e) => setValidFrom(e.target.value)} />
              </label>
              <label>
                Geçerlilik Bitiş
                <DateField value={validTo} onChange={(e) => setValidTo(e.target.value)} />
              </label>
              <label>
                Sabit Kur <span className="form-hint">(boş = günlük TCMB kuru)</span>
                <input
                  type="number"
                  step="0.000001"
                  min="0"
                  value={fixedExchangeRate}
                  onChange={(e) => setFixedExchangeRate(e.target.value)}
                  placeholder="örn. 45,00"
                />
              </label>
              <label>
                KDV Durumu
                <div style={{ display: 'flex', gap: '0.4rem', marginTop: '0.3rem' }}>
                  <button
                    type="button"
                    className={`btn btn-sm ${!vatIncluded ? 'btn-primary' : 'btn-secondary'}`}
                    onClick={() => setVatIncluded(false)}
                  >
                    KDV Hariç
                  </button>
                  <button
                    type="button"
                    className={`btn btn-sm ${vatIncluded ? 'btn-primary' : 'btn-secondary'}`}
                    onClick={() => setVatIncluded(true)}
                  >
                    KDV Dahil
                  </button>
                </div>
                <span className="form-hint">Motor KDV Dahil girilen fiyatları KDV hariç net fiyata çevirir.</span>
              </label>
              <label className="field-checkbox">
                <input type="checkbox" checked={isDefault} onChange={(e) => setIsDefault(e.target.checked)} />
                Varsayılan liste (cari sözleşmesi yoksa bu kullanılır)
              </label>
            </div>
          </FormSectionCard>

          <FormSectionCard
            icon={ListTree}
            title={`Fiyat Listesi (${rows.length})`}
            description="Varsayılan kademe (Min 1 – Maks ∞) tüm miktarlar için geçerlidir. Miktara göre farklı fiyat vermek isterseniz satırın yanındaki katman simgesinden Min./Maks. Miktar aralığını açıp 'Bu Ürüne Kademe Ekle' ile aynı ürüne AYRI birim fiyatlı ek aralıklar tanımlayın (örn. 1-5 → 100, 6-10 → 90, 11-50 → 80) - son aralığın Maks. Miktarı boş (∞) bırakılırsa o, aralığın ötesindeki tüm miktarlar için genel fiyat olur."
          >
            <div style={{ overflowX: 'auto' }}>
              <table className="items-table" style={{ minWidth: '820px', marginTop: 0 }}>
                <thead>
                  <tr>
                    <th style={{ minWidth: '220px' }}>Ürün *</th>
                    <th style={{ minWidth: '70px' }}>Birim</th>
                    <th className="num" style={{ minWidth: '120px' }}>Birim Fiyat *</th>
                    <th style={{ minWidth: '70px' }}>Para Br.</th>
                    <th className="center" style={{ minWidth: '90px' }} title="Açık 0,00 fiyat = bilinçli bedelsiz kalem">
                      Bedelsiz
                    </th>
                    <th className="center" style={{ width: '54px' }} title="Miktar kademesi (Min./Maks.) ekle">
                      Kademe
                    </th>
                    <th style={{ width: '48px' }} />
                  </tr>
                </thead>
                <tbody>
                  {rows.length === 0 && (
                    <tr>
                      <td colSpan={7} style={{ textAlign: 'center', color: 'var(--color-text-muted)', padding: '1.25rem' }}>
                        Henüz satır eklenmedi.
                      </td>
                    </tr>
                  )}
                  {rows.map((r, rowIndex) => {
                    const expanded =
                      expandedKeys.has(r.key) ||
                      (r.minimumQuantity != null && r.minimumQuantity !== 1) ||
                      r.maximumQuantity != null
                    // bkz. addTier - aynı ürünün art arda gelen kademe satırlarını görsel olarak
                    // gruplamak için, bir üstteki satırla aynı productId'ye sahipse küçük bir
                    // "↳ aynı ürün" ipucu gösterilir (veri modelinde HİÇBİR gruplama yok, sadece UI).
                    const isTierOfPrevious = rowIndex > 0 && rows[rowIndex - 1].productId === r.productId && r.productId !== 0
                    return (
                      <Fragment key={r.key}>
                        <tr style={isTierOfPrevious ? { background: 'var(--color-bg-subtle, #f8f8fb)' } : undefined}>
                          <td>
                            {isTierOfPrevious && (
                              <span className="form-hint" style={{ display: 'block', marginBottom: '0.15rem' }}>
                                ↳ aynı ürün - ek kademe
                              </span>
                            )}
                            <LookupField
                              options={products}
                              getId={(p) => p.id!}
                              columns={productLookupColumns}
                              getDisplayLabel={productDisplayLabel}
                              searchText={productSearchText}
                              value={r.productId || ''}
                              onChange={(v) => {
                                const prod = products.find((p) => p.id === v)
                                setRow(r.key, { productId: v, unit: prod?.unit ?? null })
                              }}
                              placeholder="Ürün ara..."
                              tableCell
                            />
                          </td>
                          <td>
                            <input
                              value={r.unit ?? '-'}
                              disabled
                              readOnly
                              title="Seçilen ürünün birimi - otomatik dolar"
                              style={{ width: '70px' }}
                            />
                          </td>
                          <td className="num">
                            {r.isFoc ? (
                              <span className="form-hint">Bedelsiz</span>
                            ) : (
                              <input
                                type="number"
                                step="0.0001"
                                value={r.unitPrice}
                                onChange={(e) => setRow(r.key, { unitPrice: Number(e.target.value) })}
                                style={{ ...numCol, textAlign: 'right' }}
                              />
                            )}
                          </td>
                          <td>
                            <input
                              value={r.currency ?? currency}
                              onChange={(e) => setRow(r.key, { currency: e.target.value.toUpperCase() })}
                              maxLength={3}
                              style={{ width: '55px' }}
                            />
                          </td>
                          <td className="center">
                            <input
                              type="checkbox"
                              checked={!!r.isFoc}
                              onChange={(e) => setRow(r.key, { isFoc: e.target.checked, unitPrice: e.target.checked ? 0 : r.unitPrice })}
                              title="Bedelsiz (FOC) kalem - 0,00 fiyat kasıtlı"
                            />
                          </td>
                          <td className="center">
                            <button
                              type="button"
                              className="icon-btn"
                              title={expanded ? 'Miktar kademesini gizle' : 'Miktar kademesi ekle'}
                              onClick={() => toggleExpand(r.key)}
                            >
                              <Layers size={15} />
                            </button>
                          </td>
                          <td>
                            <button type="button" className="btn-icon" onClick={() => setRows((prev) => prev.filter((x) => x.key !== r.key))}>
                              <Trash2 size={15} />
                            </button>
                          </td>
                        </tr>
                        {expanded && (
                          <tr className="tier-subrow">
                            <td colSpan={7} style={{ paddingTop: 0, paddingBottom: '0.65rem' }}>
                              <div style={{ display: 'flex', gap: '1rem', alignItems: 'flex-end', paddingLeft: '0.5rem' }}>
                                <label style={{ display: 'flex', flexDirection: 'column', fontSize: '0.78rem', color: 'var(--color-text-muted)' }}>
                                  Min. Miktar
                                  <input
                                    type="number"
                                    step="0.0001"
                                    value={r.minimumQuantity ?? 1}
                                    onChange={(e) => setRow(r.key, { minimumQuantity: Number(e.target.value) })}
                                    style={{ width: '110px', textAlign: 'right', marginTop: '0.2rem' }}
                                  />
                                </label>
                                <label style={{ display: 'flex', flexDirection: 'column', fontSize: '0.78rem', color: 'var(--color-text-muted)' }}>
                                  Maks. Miktar
                                  <input
                                    type="number"
                                    step="0.0001"
                                    value={r.maximumQuantity ?? ''}
                                    onChange={(e) => setRow(r.key, { maximumQuantity: e.target.value === '' ? null : Number(e.target.value) })}
                                    placeholder="∞"
                                    style={{ width: '110px', textAlign: 'right', marginTop: '0.2rem' }}
                                  />
                                </label>
                                {!!r.productId && (
                                  <button
                                    type="button"
                                    className="btn btn-secondary btn-sm"
                                    title="Bu ürüne, kendi Birim Fiyatı olan YENİ bir kademe aralığı ekler (örn. 1-5, 6-10, 11-50, kalanı için ayrı bir satır)"
                                    onClick={() => addTier(r)}
                                  >
                                    <Plus size={13} /> Bu Ürüne Kademe Ekle
                                  </button>
                                )}
                              </div>
                            </td>
                          </tr>
                        )}
                      </Fragment>
                    )
                  })}
                </tbody>
              </table>
            </div>
            <button type="button" className="btn btn-secondary btn-sm" style={{ marginTop: '0.75rem' }} onClick={addRow}>
              <Plus size={14} /> Satır Ekle
            </button>
          </FormSectionCard>
        </div>
      </form>

      {batchOpen && id && (
        <BatchUpdateModal
          priceListId={id}
          onClose={() => setBatchOpen(false)}
          onDone={() => {
            setBatchOpen(false)
            navigate(0)
          }}
        />
      )}
    </div>
  )
}

function BatchUpdateModal({ priceListId, onClose, onDone }: { priceListId: number; onClose: () => void; onDone: () => void }) {
  const { showNotification } = useNotification()
  const [operation, setOperation] = useState('INCREASE_PERCENT')
  const [percent, setPercent] = useState('10')
  const [targetCurrency, setTargetCurrency] = useState('TRY')
  const [busy, setBusy] = useState(false)

  const run = async () => {
    setBusy(true)
    try {
      const res = await apiClient.post<{ updatedCount: number; message: string }>('/api/v1/pricing/batch-update', {
        priceListId,
        operation,
        percent: Number(percent) || 0,
        targetCurrency,
      })
      showNotification({ type: 'success', title: 'Toplu Güncelleme', message: res.data.message })
      onDone()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Başarısız', message: err.response?.data?.message ?? 'Toplu güncelleme başarısız.' })
    } finally {
      setBusy(false)
    }
  }

  return (
    <Modal title="Toplu Fiyat Güncelleme" onClose={onClose}>
      <div className="form-grid" style={{ display: 'flex', flexDirection: 'column', gap: '0.75rem' }}>
        <label>
          İşlem
          <select value={operation} onChange={(e) => setOperation(e.target.value)}>
            <option value="INCREASE_PERCENT">Yüzde Zam</option>
            <option value="DECREASE_PERCENT">Yüzde İskonto</option>
            <option value="SET_FROM_PRODUCT_CARD">Ürün Kartı Fiyatından Al</option>
            <option value="CONVERT_CURRENCY">Para Birimi Çevir</option>
          </select>
        </label>
        {(operation === 'INCREASE_PERCENT' || operation === 'DECREASE_PERCENT') && (
          <label>
            Yüzde (%)
            <input type="number" value={percent} onChange={(e) => setPercent(e.target.value)} />
          </label>
        )}
        {operation === 'CONVERT_CURRENCY' && (
          <label>
            Hedef Para Birimi
            <input value={targetCurrency} onChange={(e) => setTargetCurrency(e.target.value.toUpperCase())} maxLength={3} />
          </label>
        )}
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.5rem' }}>
          <button type="button" className="btn btn-secondary" onClick={onClose} disabled={busy}>
            Vazgeç
          </button>
          <button type="button" className="btn btn-primary" onClick={run} disabled={busy}>
            {busy ? 'Uygulanıyor...' : 'Uygula'}
          </button>
        </div>
      </div>
    </Modal>
  )
}
