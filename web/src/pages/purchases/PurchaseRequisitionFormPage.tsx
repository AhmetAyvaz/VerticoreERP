import { useEffect, useMemo, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { MasterDataItem, Product, PurchaseRequisition, Warehouse } from '../../api/types'
import { Trash2 } from 'lucide-react'
import { DateField } from '../../components/DateField'
import { FormCard, HeaderGrid } from '../../components/DocumentFormLayout'
import { FormPageHeader } from '../../components/FormPageHeader'
import { LookupField } from '../../components/LookupField'
import { productLookupColumns, productDisplayLabel, productSearchText, warehouseLookupColumns, warehouseDisplayLabel, warehouseSearchText } from '../../components/lookupColumns'
import { useMasterData, masterDataValue } from '../../hooks/useMasterData'
import { useAuth } from '../../auth/AuthContext'
import { useNotification } from '../../layout/NotificationContext'

interface Line {
  productId: number | ''
  unit: string
  quantity: string
  description: string
}
const emptyLine = (): Line => ({ productId: '', unit: '', quantity: '1', description: '' })

const today = () => new Date().toISOString().slice(0, 10)

export function PurchaseRequisitionFormPage() {
  const { id: idParam } = useParams()
  const id = idParam ? Number(idParam) : undefined
  const navigate = useNavigate()
  const { username } = useAuth()
  const { showNotification } = useNotification()
  const { items: departments } = useMasterData('HR_DEPARTMENT')

  const [products, setProducts] = useState<Product[]>([])
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [saving, setSaving] = useState(false)
  const [readOnly, setReadOnly] = useState(false)
  const [loaded, setLoaded] = useState(!id)

  const [requisitionNo, setRequisitionNo] = useState('')
  const [status, setStatus] = useState<PurchaseRequisition['status']>('DRAFT')
  const [requesterName, setRequesterName] = useState('')
  const [requesterDept, setRequesterDept] = useState('')
  const [requestDate, setRequestDate] = useState(today())
  const [neededByDate, setNeededByDate] = useState('')
  const [priority, setPriority] = useState<'NORMAL' | 'ACIL' | 'KRITIK'>('NORMAL')
  const [warehouseId, setWarehouseId] = useState('')
  const [notes, setNotes] = useState('')
  const [lines, setLines] = useState<Line[]>([emptyLine()])

  useEffect(() => {
    apiClient.get<Product[]>('/api/inventory/products', { params: { activeCategoryOnly: true } }).then((r) => setProducts(r.data)).catch(() => {})
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((r) => setWarehouses(r.data)).catch(() => {})
  }, [])

  useEffect(() => {
    if (!id) {
      setRequesterName(username ?? '')
      return
    }
    apiClient.get<PurchaseRequisition>(`/api/purchases/requisitions/${id}`).then((r) => {
      const d = r.data
      setRequisitionNo(d.requisitionNo ?? '')
      setStatus(d.status)
      setReadOnly(d.status !== 'DRAFT')
      setRequesterName(d.requesterUserName ?? '')
      setRequesterDept(d.requesterDept ?? '')
      setRequestDate(d.requestDate ?? today())
      setNeededByDate(d.neededByDate ?? '')
      setPriority((d.priority as 'NORMAL' | 'ACIL' | 'KRITIK') ?? 'NORMAL')
      setWarehouseId(d.warehouseId ? String(d.warehouseId) : '')
      setNotes(d.notes ?? '')
      setLines(
        (d.items ?? []).map((it) => ({
          productId: it.productId ?? '',
          unit: it.unit ?? '',
          quantity: String(it.quantity ?? 1),
          description: it.description ?? '',
        })),
      )
      setLoaded(true)
    }).catch(() => {
      showNotification({ type: 'error', title: 'Yüklenemedi', message: 'Talep bulunamadı' })
      navigate('/purchases/requisitions')
    })
  }, [id, username, navigate, showNotification])

  const prod = (l: Line) => products.find((p) => p.id === Number(l.productId))
  const available = (p?: Product) => (p ? (Number(p.currentStock) || 0) - (Number(p.qtyReserved) || 0) : undefined)

  const setLine = (i: number, patch: Partial<Line>) => setLines((ls) => ls.map((l, x) => (x === i ? { ...l, ...patch } : l)))
  const onProduct = (i: number, pid: number) => {
    const p = products.find((x) => x.id === pid)
    setLine(i, { productId: pid, unit: p?.unit ?? '' })
  }

  const deptOptions = useMemo(() => departments.map((d: MasterDataItem) => masterDataValue(d)), [departments])

  const onSubmit = async (e: React.FormEvent) => {
    e.preventDefault()
    const validLines = lines.filter((l) => l.productId && Number(l.quantity) > 0)
    if (validLines.length === 0) {
      showNotification({ type: 'error', title: 'Eksik', message: 'En az bir geçerli kalem girin' })
      return
    }
    if (!warehouseId) {
      showNotification({ type: 'error', title: 'Eksik', message: 'Giriş / Hedef Depo zorunludur' })
      return
    }
    if (!neededByDate) {
      showNotification({ type: 'error', title: 'Eksik', message: 'İhtiyaç Duyulan Tarih zorunludur' })
      return
    }
    setSaving(true)
    const payload = {
      requestDate,
      requesterDept: requesterDept || undefined,
      warehouseId: Number(warehouseId),
      neededByDate,
      priority,
      notes: notes || undefined,
      items: validLines.map((l) => ({
        productId: Number(l.productId),
        unit: l.unit || undefined,
        quantity: Number(l.quantity),
        description: l.description || undefined,
      })),
    }
    try {
      const res = id
        ? await apiClient.put<PurchaseRequisition>(`/api/purchases/requisitions/${id}`, payload)
        : await apiClient.post<PurchaseRequisition>('/api/purchases/requisitions', payload)
      // bkz. kullanıcı talebi - "Kaydet" Taslak'ta bırakmadan Onay Bekliyor'a taşır (salt statü
      // geçişi). Başarısız olursa talep Taslak olarak GÜVENDE kalır.
      if (res.data.status === 'DRAFT' && res.data.id) {
        try {
          await apiClient.post(`/api/purchases/requisitions/${res.data.id}/submit`)
        } catch (submitErr) {
          const e3 = submitErr as { response?: { data?: { message?: string } } }
          showNotification({
            type: 'warning',
            title: 'Taslak Olarak Kaydedildi',
            message: e3.response?.data?.message ?? 'Talep kaydedildi ancak onaya gönderilemedi - Taslak durumunda kaldı.',
          })
        }
      }
      showNotification({ type: 'success', title: 'Kaydedildi', message: `${res.data.requisitionNo} kaydedildi.` })
      navigate('/purchases/requisitions')
    } catch (err) {
      const e2 = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: e2.response?.data?.message ?? 'Hata' })
    } finally {
      setSaving(false)
    }
  }

  if (!loaded) return <div className="form-page" style={{ padding: 24 }}>Yükleniyor…</div>

  return (
    <div className="form-page" style={{ maxWidth: 'none' }}>
      <form id="requisition-form" onSubmit={onSubmit}>
        <FormPageHeader
          backRoute="/purchases/requisitions"
          title={id ? (readOnly ? `Talep: ${requisitionNo}` : `Talep Düzenle: ${requisitionNo}`) : 'Yeni Satınalma Talebi'}
          formId="requisition-form"
          saving={saving}
          hideSave={readOnly}
        />
        <div className="form-page-body">
          <FormCard>
            <HeaderGrid
              left={
                <>
                  <label>
                    Talep Eden Personel
                    <input value={requesterName} disabled readOnly />
                  </label>
                  <label>
                    Talep Eden Birim
                    <select value={requesterDept} onChange={(e) => setRequesterDept(e.target.value)} disabled={readOnly}>
                      <option value="">- Seçiniz -</option>
                      {deptOptions.map((d) => (
                        <option key={d} value={d}>{d}</option>
                      ))}
                    </select>
                  </label>
                  <label>
                    Öncelik Durumu
                    <select value={priority} onChange={(e) => setPriority(e.target.value as 'NORMAL' | 'ACIL' | 'KRITIK')} disabled={readOnly}>
                      <option value="NORMAL">Normal</option>
                      <option value="ACIL">Acil</option>
                      <option value="KRITIK">Kritik</option>
                    </select>
                  </label>
                </>
              }
              right={
                <>
                  <label>
                    Giriş / Hedef Depo <span style={{ color: 'var(--color-danger)' }}> *</span>
                    <LookupField
                      options={warehouses}
                      getId={(w) => w.id!}
                      columns={warehouseLookupColumns}
                      getDisplayLabel={warehouseDisplayLabel}
                      searchText={warehouseSearchText}
                      value={warehouseId ? Number(warehouseId) : ''}
                      onChange={(id) => setWarehouseId(String(id))}
                      disabled={readOnly}
                      required
                      placeholder="Depo ara..."
                    />
                  </label>
                  <label>
                    Talep Tarihi <span style={{ color: 'var(--color-danger)' }}> *</span>
                    <DateField value={requestDate} onChange={(e) => setRequestDate(e.target.value)} disabled={readOnly} required />
                  </label>
                  <label>
                    İhtiyaç Duyulan Tarih <span style={{ color: 'var(--color-danger)' }}> *</span>
                    <DateField value={neededByDate} onChange={(e) => setNeededByDate(e.target.value)} disabled={readOnly} required />
                  </label>
                  <label className="doc-col-2">
                    Not / Açıklama
                    <textarea value={notes} onChange={(e) => setNotes(e.target.value)} rows={2} disabled={readOnly} placeholder="Talebe ilişkin açıklama…" />
                  </label>
                </>
              }
            />
          </FormCard>

          <FormCard>
            <div style={{ width: '100%', overflowX: 'auto' }}>
              <table className="items-table" style={{ minWidth: '860px' }}>
                <thead>
                  <tr>
                    <th style={{ width: '34%' }}>ÜRÜN / HİZMET</th>
                    <th>BİRİM</th>
                    <th>FİİLİ STOK</th>
                    <th>KULLANILABİLİR</th>
                    <th>TALEP EDİLEN MİKTAR <span style={{ color: 'var(--color-danger)' }}>*</span></th>
                    <th>AÇIKLAMA / NOT</th>
                    <th></th>
                  </tr>
                </thead>
                <tbody>
                  {lines.map((l, i) => {
                    const p = prod(l)
                    return (
                      <tr key={i}>
                        <td>
                          <LookupField
                            options={products}
                            getId={(x) => x.id!}
                            columns={productLookupColumns}
                            getDisplayLabel={productDisplayLabel}
                            searchText={productSearchText}
                            value={l.productId ? Number(l.productId) : ''}
                            onChange={(v) => onProduct(i, v)}
                            placeholder="Ürün ara..."
                            tableCell
                            disabled={readOnly}
                          />
                        </td>
                        <td><input value={l.unit} disabled readOnly style={{ width: '64px' }} /></td>
                        <td style={{ textAlign: 'right' }}>{p ? (Number(p.currentStock) || 0) : '-'}</td>
                        <td style={{ textAlign: 'right', fontWeight: 700, color: 'var(--color-primary, #2563eb)' }}>
                          {p ? available(p) : '-'}
                        </td>
                        <td>
                          <input
                            type="number" step="0.001" min={0}
                            value={l.quantity}
                            onChange={(e) => setLine(i, { quantity: e.target.value })}
                            disabled={readOnly}
                            style={{ width: '110px' }}
                          />
                        </td>
                        <td>
                          <input value={l.description} onChange={(e) => setLine(i, { description: e.target.value })} disabled={readOnly} style={{ width: '100%' }} />
                        </td>
                        <td>
                          {!readOnly && lines.length > 1 && (
                            <button type="button" title="Satırı sil" onClick={() => setLines((ls) => ls.filter((_, x) => x !== i))}>
                              <Trash2 size={15} />
                            </button>
                          )}
                        </td>
                      </tr>
                    )
                  })}
                </tbody>
              </table>
              {!readOnly && (
                <button type="button" style={{ marginTop: '0.6rem' }} onClick={() => setLines((ls) => [...ls, emptyLine()])}>
                  + Kalem Ekle
                </button>
              )}
            </div>
          </FormCard>

          {status && status !== 'DRAFT' && (
            <p style={{ fontSize: 13, color: 'var(--color-text-muted)' }}>
              Bu talep <b>{status}</b> durumunda olduğu için salt-okunurdur.
            </p>
          )}
        </div>
      </form>
    </div>
  )
}
