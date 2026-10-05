import { Plus, Trash2 } from 'lucide-react'
import { useEffect, useState } from 'react'
import { apiClient } from '../api/client'
import type { Product } from '../api/types'
import { useNotification } from '../layout/NotificationContext'
import { LookupField } from './LookupField'
import { productDisplayLabel, productLookupColumns, productSearchText } from './lookupColumns'

type Attribute = { name: string; value: string }
type Relation = { relatedProductId: number | ''; relationType: string }
type Commerce = { variantGroup: string | null; attributes: Attribute[]; relations: Relation[]; desi: number | null }

const RELATION_TYPES: Record<string, string> = {
  SIMILAR: 'Benzer / İkame',
  COMPLEMENTARY: 'Tamamlayıcı / Aksesuar',
  UPGRADE: 'Üst Model',
  GENERAL: 'Genel',
}

/** bkz. Faz S / S1a - ürün kartında özellikler, varyant grubu ve ilişkili ürünler (kendi Kaydet'i vardır; ürün kaydedilmiş olmalı). */
export function ProductCommercePanel({ productId }: { productId: number }) {
  const { showNotification } = useNotification()
  const [variantGroup, setVariantGroup] = useState('')
  const [desi, setDesi] = useState('')
  const [attributes, setAttributes] = useState<Attribute[]>([])
  const [relations, setRelations] = useState<Relation[]>([])
  const [products, setProducts] = useState<Product[]>([])
  const [saving, setSaving] = useState(false)

  const apply = (c: Commerce) => {
    setVariantGroup(c.variantGroup ?? '')
    setDesi(c.desi == null ? '' : String(c.desi))
    setAttributes(c.attributes)
    setRelations(c.relations)
  }

  useEffect(() => {
    apiClient.get<Commerce>(`/api/inventory/products/${productId}/commerce`).then((res) => apply(res.data))
    apiClient.get<Product[]>('/api/inventory/products').then((res) => setProducts(res.data.filter((p) => p.id !== productId)))
  }, [productId])

  const save = async () => {
    setSaving(true)
    try {
      const res = await apiClient.put<Commerce>(`/api/inventory/products/${productId}/commerce`, {
        variantGroup,
        desi: desi === '' ? null : Number(desi),
        attributes,
        relations: relations.filter((r) => r.relatedProductId !== ''),
      })
      apply(res.data)
      showNotification({ type: 'success', title: 'Kaydedildi', message: 'Özellikler ve ilişkili ürünler kaydedildi.' })
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: err?.response?.data?.message ?? err?.message ?? 'Hata' })
    } finally {
      setSaving(false)
    }
  }

  const setAttr = (i: number, patch: Partial<Attribute>) =>
    setAttributes((prev) => prev.map((a, j) => (j === i ? { ...a, ...patch } : a)))
  const setRel = (i: number, patch: Partial<Relation>) =>
    setRelations((prev) => prev.map((r, j) => (j === i ? { ...r, ...patch } : r)))

  return (
    <div>
      <label>
        Varyant Grubu
        <input value={variantGroup} maxLength={100} placeholder="Aynı gruptaki ürünler vitrinde tek sayfada toplanır"
          onChange={(e) => setVariantGroup(e.target.value)} />
      </label>

      <label>
        Desi (kargo ücreti hesabı)
        <input type="number" min={0} step="0.01" value={desi} placeholder="Boş = 0 sayılır" onChange={(e) => setDesi(e.target.value)} />
      </label>

      <h4>Özellikler</h4>
      {attributes.map((a, i) => (
        <div key={i} style={{ display: 'flex', gap: 8, marginBottom: 6 }}>
          <input value={a.name} maxLength={100} placeholder="Özellik (örn. Renk)" onChange={(e) => setAttr(i, { name: e.target.value })} />
          <input value={a.value} maxLength={255} placeholder="Değer (örn. Kırmızı)" onChange={(e) => setAttr(i, { value: e.target.value })} />
          <button type="button" className="icon-btn icon-btn-danger" title="Sil" onClick={() => setAttributes((p) => p.filter((_, j) => j !== i))}>
            <Trash2 size={14} />
          </button>
        </div>
      ))}
      <button type="button" className="btn btn-secondary btn-sm" onClick={() => setAttributes((p) => [...p, { name: '', value: '' }])}>
        <Plus size={14} /> Özellik Ekle
      </button>

      <h4>İlişkili Ürünler</h4>
      {relations.map((r, i) => (
        <div key={i} style={{ display: 'flex', gap: 8, marginBottom: 6 }}>
          <LookupField options={products} getId={(p) => p.id!} columns={productLookupColumns}
            getDisplayLabel={productDisplayLabel} searchText={productSearchText} value={r.relatedProductId}
            onChange={(id) => setRel(i, { relatedProductId: id })} placeholder="Ürün seçin" />
          <select value={r.relationType} onChange={(e) => setRel(i, { relationType: e.target.value })}>
            {Object.entries(RELATION_TYPES).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
          </select>
          <button type="button" className="icon-btn icon-btn-danger" title="Sil" onClick={() => setRelations((p) => p.filter((_, j) => j !== i))}>
            <Trash2 size={14} />
          </button>
        </div>
      ))}
      <button type="button" className="btn btn-secondary btn-sm" onClick={() => setRelations((p) => [...p, { relatedProductId: '', relationType: 'SIMILAR' }])}>
        <Plus size={14} /> İlişkili Ürün Ekle
      </button>

      <div style={{ marginTop: 12 }}>
        <button type="button" className="btn btn-primary" onClick={save} disabled={saving}>Özellikleri Kaydet</button>
      </div>
    </div>
  )
}
