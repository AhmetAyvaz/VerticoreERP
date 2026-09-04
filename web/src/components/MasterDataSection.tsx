import { forwardRef, useEffect, useImperativeHandle, useState, type FormEvent } from 'react'
import { apiClient } from '../api/client'
import type { MasterDataItem } from '../api/types'
import { useNotification } from '../layout/NotificationContext'
import { Modal } from './Modal'

/** bkz. PROGRESS madde 140 - "+ Yeni ... Ekle" tetikleyicisi artık bu bileşenin İÇİNDE bir
 * satır DEĞİL, üst sağ aksiyon alanında (bkz. MasterDataSetupPage.tsx); bu handle üzerinden
 * o butonun onClick'i buradaki `openNew`'i tetikler. */
export interface MasterDataSectionHandle {
  openNew: () => void
}

/**
 * bkz. PROGRESS.md madde 38 - "Sistem Tanimlamalari" modulundeki her
 * parametre grubunun (Musteri Grubu, Vergi Dairesi, Para Birimi, KDV Orani,
 * Fatura Senaryosu, Fatura Tipi, Odeme Tipi) Listeleme + Ekle/Duzenle
 * ekranini TEK ORTAK bilesenden uretir - 7 ayri bespoke ekran yerine, alan
 * konfigurasyonu (showCode/codeLabel/extraLabel) ile parametrelenir
 * (field_definitions/system_parameters'taki jenerik/parametrik felsefeyle
 * tutarli).
 *
 * Kritik Veri Guvenligi Kurali: bu bilesende FIZIKSEL SILME (delete) ile
 * ilgili HICBIR aksiyon/buton yoktur - yalnizca Aktif/Pasif (isActive)
 * degistirilebilir (hem satirdaki hizli toggle hem duzenleme formunda).
 * Pasife alinan bir satir bu listede (Kurulum tam liste) gorunmeye devam
 * eder, yalnizca MasterDataConfigController'in besledigi YENI dropdown'larda
 * (useMasterData) gizlenir.
 */
export const MasterDataSection = forwardRef<MasterDataSectionHandle, {
  category: string
  /** Tekil isim - "Yeni Musteri Grubu Ekle" gibi baslıklarda kullanilir. */
  itemLabel: string
  showCode?: boolean
  codeLabel?: string
  extraLabel?: string
  /** bkz. "İNSAN KAYNAKLARI KURULUM MODÜLÜ..." master prompt bölüm 2.D (İzin Türü "Ücret
   * Durumu": Ücretli/Ücretsiz) - verilirse `extraLabel` alanı serbest metin yerine bu sabit
   * seçeneklerden oluşan bir `<select>` olarak render edilir (bkz. MasterDataItemForm). */
  extraOptions?: string[]
}>(function MasterDataSection({
  category,
  itemLabel,
  showCode,
  codeLabel,
  extraLabel,
  extraOptions,
}, ref) {
  const [items, setItems] = useState<MasterDataItem[]>([])
  const [modalOpen, setModalOpen] = useState(false)
  const [editing, setEditing] = useState<MasterDataItem | undefined>(undefined)

  const load = () => {
    apiClient.get<MasterDataItem[]>('/api/master-data', { params: { category } }).then((res) => setItems(res.data))
  }

  useEffect(load, [category])

  const openNew = () => {
    setEditing(undefined)
    setModalOpen(true)
  }

  useImperativeHandle(ref, () => ({ openNew }))

  const openEdit = (item: MasterDataItem) => {
    setEditing(item)
    setModalOpen(true)
  }

  const toggleActive = async (item: MasterDataItem) => {
    await apiClient.put(`/api/master-data/${item.id}`, { ...item, isActive: !item.isActive })
    load()
  }

  return (
    <div>
      {/* bkz. PROGRESS madde 140 - "+ Yeni ... Ekle" tetikleyicisi + kayıt sayacı satırı
          KALDIRILDI; buton artık üst sağ aksiyon alanında (bkz. MasterDataSetupPage.tsx),
          gereksiz dikey boşluk temizlendi. */}
      <div className="data-table-container">
        <table>
          <thead>
            <tr>
              {showCode && <th>{codeLabel ?? 'Kod'}</th>}
              <th>Ad</th>
              {extraLabel && <th>{extraLabel}</th>}
              <th>Durum</th>
              <th>Islemler</th>
            </tr>
          </thead>
          <tbody>
            {items.map((item) => (
              <tr key={item.id}>
                {showCode && <td>{item.code ?? '-'}</td>}
                <td>{item.name}</td>
                {extraLabel && <td>{item.extraText ?? '-'}</td>}
                <td>
                  <span className={`status-badge ${item.isActive ? 'status-approved' : 'status-default'}`}>
                    {item.isActive ? 'Aktif' : 'Pasif'}
                  </span>
                </td>
                <td>
                  <button type="button" className="grid-action-btn" title="Duzenle" onClick={() => openEdit(item)}>
                    &#9998;
                  </button>
                  <button
                    type="button"
                    className="grid-action-btn"
                    title={item.isActive ? 'Pasife Al' : 'Aktife Al'}
                    onClick={() => toggleActive(item)}
                  >
                    {item.isActive ? '⏻' : '✔'}
                  </button>
                </td>
              </tr>
            ))}
            {items.length === 0 && (
              <tr>
                <td colSpan={(showCode ? 1 : 0) + (extraLabel ? 1 : 0) + 3}>Kayit bulunamadi.</td>
              </tr>
            )}
          </tbody>
        </table>
      </div>
      {modalOpen && (
        <Modal title={editing ? `${itemLabel} Duzenle` : `Yeni ${itemLabel} Ekle`} onClose={() => setModalOpen(false)}>
          <MasterDataItemForm
            category={category}
            item={editing}
            showCode={showCode}
            codeLabel={codeLabel}
            extraLabel={extraLabel}
            extraOptions={extraOptions}
            onSaved={() => {
              setModalOpen(false)
              load()
            }}
          />
        </Modal>
      )}
    </div>
  )
})

function MasterDataItemForm({
  category,
  item,
  showCode,
  codeLabel,
  extraLabel,
  extraOptions,
  onSaved,
}: {
  category: string
  item?: MasterDataItem
  showCode?: boolean
  codeLabel?: string
  extraLabel?: string
  extraOptions?: string[]
  onSaved: () => void
}) {
  const [code, setCode] = useState(item?.code ?? '')
  const [name, setName] = useState(item?.name ?? '')
  const [extraText, setExtraText] = useState(item?.extraText ?? extraOptions?.[0] ?? '')
  const [isActive, setIsActive] = useState(item?.isActive ?? true)
  const [saving, setSaving] = useState(false)
  const { showNotification } = useNotification()

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setSaving(true)
    try {
      const payload = { category, code: code || undefined, name, extraText: extraText || undefined, isActive }
      if (item?.id) {
        await apiClient.put(`/api/master-data/${item.id}`, payload)
      } else {
        await apiClient.post('/api/master-data', payload)
      }
      showNotification({ type: 'success', title: 'Kayıt Kaydedildi', message: `${name} başarıyla kaydedildi.` })
      onSaved()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Kayıt Başarısız', message: err.response?.data?.message ?? 'Kayit basarisiz oldu' })
    } finally {
      setSaving(false)
    }
  }

  return (
    <form className="invoice-form-header" onSubmit={onSubmit} style={{ flexDirection: 'column' }}>
      {showCode && (
        <label>
          {codeLabel ?? 'Kod'}
          <input value={code} onChange={(e) => setCode(e.target.value)} />
        </label>
      )}
      <label>
        Ad *
        <input value={name} onChange={(e) => setName(e.target.value)} required />
      </label>
      {extraLabel && (
        <label>
          {extraLabel}
          {extraOptions ? (
            <select value={extraText} onChange={(e) => setExtraText(e.target.value)}>
              {extraOptions.map((opt) => (
                <option key={opt} value={opt}>
                  {opt}
                </option>
              ))}
            </select>
          ) : (
            <input value={extraText} onChange={(e) => setExtraText(e.target.value)} />
          )}
        </label>
      )}
      <label className="field-checkbox">
        <input type="checkbox" checked={isActive} onChange={(e) => setIsActive(e.target.checked)} />
        Aktif
      </label>
      <div className="card-actions">
        <button type="submit" className="btn btn-primary" disabled={saving}>
          Kaydet
        </button>
      </div>
    </form>
  )
}
