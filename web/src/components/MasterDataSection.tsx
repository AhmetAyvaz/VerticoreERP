import { forwardRef, useEffect, useImperativeHandle, useState, type FormEvent } from 'react'
import { apiClient } from '../api/client'
import type { MasterDataItem } from '../api/types'
import { useNotification } from '../layout/NotificationContext'
import { Modal } from './Modal'
import { SearchableSelect } from './SearchableSelect'

interface IsoCurrencyCode {
  code: string
  name: string
  symbol: string
}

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

  const { showNotification } = useNotification()

  const toggleActive = async (item: MasterDataItem) => {
    try {
      await apiClient.put(`/api/master-data/${item.id}`, { ...item, isActive: !item.isActive })
      load()
    } catch (err: any) {
      showNotification({
        type: 'error',
        title: 'Durum Değiştirilemedi',
        message: err.response?.data?.message ?? err.response?.data?.error ?? 'Durum değiştirilemedi',
      })
    }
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
                <td>
                  {item.name}
                  {item.isSystem && (
                    <span className="status-badge status-default" style={{ marginLeft: '0.4rem', fontSize: '0.7rem' }}>
                      ÇEKİRDEK
                    </span>
                  )}
                </td>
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
                    title={
                      item.isSystemCurrency
                        ? 'Sistem para birimi (TRY) pasife alınamaz'
                        : item.isActive
                          ? 'Pasife Al'
                          : 'Aktife Al'
                    }
                    disabled={!!item.isSystemCurrency && !!item.isActive}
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
  const [nameTouched, setNameTouched] = useState(!!item)
  const [extraText, setExtraText] = useState(item?.extraText ?? extraOptions?.[0] ?? '')
  const [extraTextTouched, setExtraTextTouched] = useState(!!item)
  const [isActive, setIsActive] = useState(item?.isActive ?? true)
  const [saving, setSaving] = useState(false)
  const { showNotification } = useNotification()
  const isSystemRow = !!item?.isSystem
  // bkz. "Muhasebe Hesap Tanımları" araştırması - Para Birimi Ekle'de ISO kodu artık ezbere
  // yazılmıyor, gerçek ISO 4217 listesinden seçiliyor (Birim Tanımlama'daki GİB kodu seçici ile
  // AYNI desen); ad/sembol otomatik dolar, kullanıcı isterse yine de elle değiştirebilir.
  const isCurrency = category === 'CURRENCY'
  const [isoCodes, setIsoCodes] = useState<IsoCurrencyCode[]>([])
  useEffect(() => {
    if (isCurrency) {
      apiClient.get<IsoCurrencyCode[]>('/api/master-data/currency-codes').then((res) => setIsoCodes(res.data)).catch(() => {})
    }
  }, [isCurrency])
  const onIsoSelect = (idx: number) => {
    const c = isoCodes[idx - 1]
    if (!c) return
    setCode(c.code)
    if (!nameTouched) setName(c.name)
    if (!extraTextTouched) setExtraText(c.symbol)
  }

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

  const codeIndex = isCurrency ? isoCodes.findIndex((c) => c.code === code) + 1 : 0

  return (
    <form className="invoice-form-header" onSubmit={onSubmit} style={{ flexDirection: 'column' }}>
      {showCode && (
        <label>
          {codeLabel ?? 'Kod'}
          {isSystemRow ? (
            <>
              <input value={code} disabled readOnly />
              <span className="form-hint">Bu çekirdek bir tanımdır, kodu değiştirilemez.</span>
            </>
          ) : isCurrency ? (
            <>
              <SearchableSelect
                options={isoCodes}
                getId={(c) => isoCodes.indexOf(c) + 1}
                getLabel={(c) => `${c.code} — ${c.name}`}
                value={codeIndex || ''}
                onChange={onIsoSelect}
                placeholder="ISO 4217 kodunu arayın (ör. USD, EUR)..."
              />
              <span className="form-hint">Listede yoksa aşağıdaki kutuya elle yazabilirsiniz.</span>
              <input value={code} onChange={(e) => setCode(e.target.value.toUpperCase())} placeholder="Ör. XAF" />
            </>
          ) : (
            <input value={code} onChange={(e) => setCode(e.target.value)} />
          )}
        </label>
      )}
      <label>
        Ad *
        <input
          value={name}
          onChange={(e) => {
            setName(e.target.value)
            setNameTouched(true)
          }}
          required
        />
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
            <input value={extraText} onChange={(e) => { setExtraText(e.target.value); setExtraTextTouched(true) }} />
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
