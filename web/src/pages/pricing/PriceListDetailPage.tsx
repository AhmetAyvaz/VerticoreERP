import { ArrowLeft, Percent, Plus, Save, Trash2 } from 'lucide-react'
import { useEffect, useMemo, useState, type FormEvent } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { PriceList, PriceListItem, Product } from '../../api/types'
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
        code: code.trim(),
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

  return (
    <div className="form-page" style={{ maxWidth: 'none' }}>
      <div style={{ display: 'flex', alignItems: 'center', gap: '0.75rem', marginBottom: '1rem' }}>
        <button type="button" className="form-page-back" onClick={() => navigate('/pricing/price-lists')}>
          <ArrowLeft size={16} /> Fiyat Listeleri
        </button>
        <h2 style={{ margin: 0 }}>{id ? `Fiyat Listesi: ${code}` : 'Yeni Fiyat Listesi'}</h2>
      </div>

      <form onSubmit={onSubmit}>
        <div className="card">
          <div className="form-grid-2">
            <label>
              Kod <span style={{ color: 'var(--color-danger)' }}>*</span>
              <input value={code} onChange={(e) => setCode(e.target.value)} required disabled={!!id} />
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
        </div>

        <div className="card" style={{ marginTop: '1rem' }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '0.5rem' }}>
            <h3 style={{ margin: 0 }}>Kademeli Fiyat Satırları ({rows.length})</h3>
            {id && (
              <button type="button" className="btn btn-secondary btn-sm" onClick={() => setBatchOpen(true)}>
                <Percent size={14} /> Toplu Güncelle
              </button>
            )}
          </div>
          <div style={{ overflowX: 'auto' }}>
            <table className="items-table" style={{ minWidth: '860px' }}>
              <thead>
                <tr>
                  <th style={{ width: '30%' }}>Ürün *</th>
                  <th>Birim</th>
                  <th>Min. Miktar</th>
                  <th>Maks. Miktar</th>
                  <th>Birim Fiyat *</th>
                  <th>Para Br.</th>
                  <th title="Açık 0,00 fiyat = bilinçli bedelsiz kalem">Bedelsiz</th>
                  <th />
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
                    <td>
                      <input
                        type="number"
                        step="0.0001"
                        value={r.minimumQuantity ?? 1}
                        onChange={(e) => setRow(r.key, { minimumQuantity: Number(e.target.value) })}
                        style={{ width: '90px' }}
                      />
                    </td>
                    <td>
                      <input
                        type="number"
                        step="0.0001"
                        value={r.maximumQuantity ?? ''}
                        onChange={(e) => setRow(r.key, { maximumQuantity: e.target.value === '' ? null : Number(e.target.value) })}
                        placeholder="∞"
                        style={{ width: '90px' }}
                      />
                    </td>
                    <td>
                      <input
                        type="number"
                        step="0.0001"
                        value={r.unitPrice}
                        onChange={(e) => setRow(r.key, { unitPrice: Number(e.target.value) })}
                        style={{ width: '110px' }}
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
                    <td style={{ textAlign: 'center' }}>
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
          <button type="button" className="btn btn-secondary" style={{ marginTop: '0.5rem' }} onClick={addRow}>
            <Plus size={14} /> Kademe Ekle
          </button>
        </div>

        <div className="card-actions" style={{ marginTop: '1rem' }}>
          <button type="submit" className="btn btn-primary" disabled={saving}>
            <Save size={15} /> {saving ? 'Kaydediliyor...' : 'Kaydet'}
          </button>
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
