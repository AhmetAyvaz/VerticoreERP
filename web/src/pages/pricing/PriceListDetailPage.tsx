import { ListTree, Percent, Plus, Tag, Trash2 } from 'lucide-react'
import { useEffect, useMemo, useState, type FormEvent } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { PriceList, PriceListItem, Product } from '../../api/types'
import { FormPageHeader } from '../../components/FormPageHeader'
import { FormSectionCard } from '../../components/FormSectionCard'
import { Modal } from '../../components/Modal'
import { SearchableSelect } from '../../components/SearchableSelect'
import { useNotification } from '../../layout/NotificationContext'
import { todayLocalDate } from '../../utils/date'
import { DateField } from '../../components/DateField'

/** bkz. PROGRESS madde 126 FAZ 4 - Fiyat Listesi başlık + kademeli satır editörü + toplu güncelleme. */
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
  const [currency, setCurrency] = useState('TRY')
  const [status, setStatus] = useState('DRAFT')
  const [priority, setPriority] = useState('10')
  const [isDefault, setIsDefault] = useState(false)
  const [fixedExchangeRate, setFixedExchangeRate] = useState('') // bkz. madde 158 F3
  const [vatIncluded, setVatIncluded] = useState(false) // bkz. madde 158 F4
  const [validFrom, setValidFrom] = useState(todayLocalDate())
  const [validTo, setValidTo] = useState('')
  const [rows, setRows] = useState<Row[]>([])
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
      setRows((pl.items ?? []).map((it) => ({ ...it, key: keyRef.n++ })))
    })
  }, [id, keyRef])

  const addRow = () =>
    setRows((prev) => [
      ...prev,
      { key: keyRef.n++, productId: 0, unit: null, minimumQuantity: 1, maximumQuantity: null, unitPrice: 0, currency },
    ])
  const setRow = (key: number, patch: Partial<Row>) =>
    setRows((prev) => prev.map((r) => (r.key === key ? { ...r, ...patch } : r)))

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
                Para Birimi
                <input value={currency} onChange={(e) => setCurrency(e.target.value.toUpperCase())} maxLength={3} />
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
                Durum
                <select value={status} onChange={(e) => setStatus(e.target.value)}>
                  <option value="DRAFT">Taslak</option>
                  <option value="ACTIVE">Aktif</option>
                  <option value="PASSIVE">Pasif</option>
                </select>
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
              <label className="field-checkbox">
                <input type="checkbox" checked={vatIncluded} onChange={(e) => setVatIncluded(e.target.checked)} />
                Birim fiyatlar KDV dahil (motor KDV hariç'e çevirir)
              </label>
              <label className="field-checkbox form-col-span-2">
                <input type="checkbox" checked={isDefault} onChange={(e) => setIsDefault(e.target.checked)} />
                Varsayılan liste (cari sözleşmesi yoksa bu kullanılır)
              </label>
            </div>
          </FormSectionCard>

          <FormSectionCard
            icon={ListTree}
            title={`Kademeli Fiyat Satırları (${rows.length})`}
            description="Varsayılan kademe (Min 1 – Maks ∞) tüm miktarlar için geçerlidir. Miktara göre farklı fiyat vermek için Min./Maks. Miktar aralıklarını değiştirin (örn. 1–9, 10–49, 50+)."
          >
            {rows.length === 0 ? (
              <div className="matrix-empty">
                <p>Henüz fiyat kademesi eklenmedi. Başlamak için "+ Kademe Ekle" butonuna basın.</p>
                <button type="button" className="btn btn-primary btn-sm" onClick={addRow}>
                  <Plus size={14} /> Kademe Ekle
                </button>
              </div>
            ) : (
              <>
                <div style={{ overflowX: 'auto' }}>
                  <table className="items-table" style={{ minWidth: '900px', marginTop: 0 }}>
                    <thead>
                      <tr>
                        <th style={{ minWidth: '220px' }}>Ürün *</th>
                        <th style={{ minWidth: '80px' }}>Birim</th>
                        <th className="num" style={{ minWidth: '100px' }}>Min. Miktar</th>
                        <th className="num" style={{ minWidth: '100px' }}>Maks. Miktar</th>
                        <th className="num" style={{ minWidth: '120px' }}>Birim Fiyat *</th>
                        <th style={{ minWidth: '70px' }}>Para Br.</th>
                        <th className="center" style={{ minWidth: '90px' }} title="Açık 0,00 fiyat = bilinçli bedelsiz kalem">
                          Bedelsiz
                        </th>
                        <th style={{ width: '48px' }} />
                      </tr>
                    </thead>
                    <tbody>
                      {rows.map((r) => (
                        <tr key={r.key}>
                          <td>
                            <SearchableSelect
                              options={products}
                              getId={(p) => p.id!}
                              getLabel={(p) => `${p.productName} (${p.unit ?? '-'})`}
                              value={r.productId || ''}
                              onChange={(v) => setRow(r.key, { productId: v })}
                              placeholder="Ürün ara..."
                              tableCell
                            />
                          </td>
                          <td>
                            <input
                              value={r.unit ?? ''}
                              onChange={(e) => setRow(r.key, { unit: e.target.value || null })}
                              placeholder="ana"
                              style={{ width: '70px' }}
                            />
                          </td>
                          <td className="num">
                            <input
                              type="number"
                              step="0.0001"
                              value={r.minimumQuantity ?? 1}
                              onChange={(e) => setRow(r.key, { minimumQuantity: Number(e.target.value) })}
                              style={{ ...numCol, textAlign: 'right' }}
                            />
                          </td>
                          <td className="num">
                            <input
                              type="number"
                              step="0.0001"
                              value={r.maximumQuantity ?? ''}
                              onChange={(e) => setRow(r.key, { maximumQuantity: e.target.value === '' ? null : Number(e.target.value) })}
                              placeholder="∞"
                              style={{ ...numCol, textAlign: 'right' }}
                            />
                          </td>
                          <td className="num">
                            <input
                              type="number"
                              step="0.0001"
                              value={r.unitPrice}
                              onChange={(e) => setRow(r.key, { unitPrice: Number(e.target.value) })}
                              style={{ ...numCol, textAlign: 'right' }}
                            />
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
                              onChange={(e) => setRow(r.key, { isFoc: e.target.checked })}
                              title="Bedelsiz (FOC) kalem - 0,00 fiyat kasıtlı"
                            />
                          </td>
                          <td>
                            <button type="button" className="btn-icon" onClick={() => setRows((prev) => prev.filter((x) => x.key !== r.key))}>
                              <Trash2 size={15} />
                            </button>
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
                <button type="button" className="btn btn-secondary btn-sm" style={{ marginTop: '0.75rem' }} onClick={addRow}>
                  <Plus size={14} /> Kademe Ekle
                </button>
              </>
            )}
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
