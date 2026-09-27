import { Hash } from 'lucide-react'
import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { Numerator } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { IfPageAction } from '../../components/PermissionGuard'

/**
 * bkz. GÖREV bölüm 1 (madde 45) - Numaratör Yönetimi (`/settings/numerators`,
 * PRD'deki `/system/numerators`'ın bu projenin rota kuralına uyarlanmış hali
 * - diğer tüm Sistem Tanımlamaları ekranları da `/settings/...` altındadır).
 * `object_type` başına TEK satır zaten migration ile seed edilmiştir (bkz.
 * V23) - bu ekran öncelikle bu 9 satırı DÜZENLEMEK içindir; ekranda ayrıca
 * (ör. gelecekte yeni bir NumeratorObjectType eklendiğinde) eksik olan bir
 * nesne türü için "+ Yeni Numaratör Tanımı" ile satır da açılabilir. Backend
 * `NumeratorController` bu ekranı sabit ADMIN/MANAGER tabanıyla korur (bkz.
 * o sınıfın yorumu) - bu nedenle liste/kaydetme diğer rollerde 403 döner.
 */
const OBJECT_TYPE_LABELS: Record<string, string> = {
  PRODUCT_STOCK_CODE: 'Stok Kartı Kodu (Ürün)',
  PRODUCT_BARCODE: 'Ürün Barkodu (EAN-13)',
  SALES_INVOICE: 'Satış Faturası',
  PURCHASE_INVOICE: 'Satın Alma Faturası',
  SALES_DELIVERY_NOTE: 'Satış İrsaliyesi',
  PURCHASE_DELIVERY_NOTE: 'Satın Alma İrsaliyesi',
  JOURNAL_ENTRY: 'Yevmiye Fişi',
  CUSTOMER_CODE: 'Müşteri Kodu',
  SUPPLIER_CODE: 'Tedarikçi Kodu',
  WAREHOUSE_CODE: 'Depo Kodu',
  CUSTOMER_GROUP_CODE: 'Müşteri Grup No',
  SUPPLIER_GROUP_CODE: 'Tedarikçi Grup No',
  PRODUCT_TYPE_CODE: 'Ürün Tipi Kodu',
  UNIT_CODE: 'Birim Kodu',
  // bkz. PROGRESS madde 114 bölüm 1 - Payment.paymentNumber alanı + V70 ile GERÇEK üretime
  // bağlandı: PaymentController.create her kayıtta NumeratorService.generate ile TAH-{YYYY}-000001
  // üretir (numaratör tanımlı değilse graceful olarak boş bırakır, liste #<id> gösterir).
  PAYMENT: 'Tahsilat / Ödeme Fişi',
}

const ALL_OBJECT_TYPES = Object.keys(OBJECT_TYPE_LABELS)

// bkz. GÖREV bölüm 1 - PRD'deki tek örnek token ({KATEGORİ_KODU}) bu projede
// Category.code alanına karşılık gelen {CATEGORY_CODE} olarak uygulanmıştır;
// yıllık sıfırlamanın yıl-çakışmasız calışabilmesi için {YYYY}/{YY} de eklendi
// (bkz. NumeratorService.resolvePrefix - TEK gerçek kaynak, burası yalnızca önizler).
const SUPPORTED_TOKENS = ['{CATEGORY_CODE}', '{YYYY}', '{YY}']

/** bkz. NumeratorService.eanCheckDigit (Java) ile BİREBİR AYNI algoritma - yalnızca önizleme amaçlı. */
function eanCheckDigit(twelveDigits: string): number {
  let sum = 0
  for (let i = 0; i < 12; i++) {
    const digit = twelveDigits.charCodeAt(i) - 48
    sum += i % 2 === 0 ? digit : digit * 3
  }
  return (10 - (sum % 10)) % 10
}

/** bkz. NumeratorService.resolvePrefix + generate (Java) ile AYNI mantık - örnek kategori kodu "ORN" kullanılır. */
function computePreview(prefix: string, separator: string, padding: number, isEan13: boolean, sampleCounter: number): { value?: string; error?: string } {
  const today = new Date()
  const resolved = prefix
    .replace(/\{CATEGORY_CODE\}/g, 'ORN')
    .replace(/\{YYYY\}/g, String(today.getFullYear()))
    .replace(/\{YY\}/g, String(today.getFullYear() % 100).padStart(2, '0'))
  const sep = isEan13 ? '' : separator
  const p = Number.isFinite(padding) && padding > 0 ? padding : 1
  const counterPart = String(sampleCounter).padStart(p, '0')
  const body = resolved + sep + counterPart
  if (!isEan13) return { value: body }
  if (!/^\d{12}$/.test(body)) {
    return { error: `EAN-13 için önek+dolgu TAM 12 haneli rakam olmalı (şu an ${body.length} karakter: '${body}')` }
  }
  return { value: body + String(eanCheckDigit(body)) }
}

export function NumeratorListPage() {
  return <NumeratorManager apiBase="/api/numerators" />
}

/**
 * bkz. kullanıcı direktifi - "Sistem" modülü şirket tarafından kaldırılır, Numaratör de dahil
 * tüm bu ekranlar yalnızca platform panelinden (Şirketler > Yönet > Yapılandırma) yönetilir.
 * Bu bileşen `apiBase`'e göre hem eski şirket rotasında (yukarıdaki thin wrapper - kaldırılacak)
 * hem platform panelinde (bkz. PlatformCompanyConfigTab) AYNEN çalışır - mantık tekrar edilmez.
 */
export function NumeratorManager({ apiBase, embedded }: { apiBase: string; embedded?: boolean }) {
  const [numerators, setNumerators] = useState<Numerator[]>([])
  const [editing, setEditing] = useState<Numerator | undefined>(undefined)
  const [modalOpen, setModalOpen] = useState(false)

  const load = () => {
    apiClient.get<Numerator[]>(apiBase).then((res) => setNumerators(res.data))
  }

  useEffect(load, [apiBase])

  const openNew = () => {
    setEditing(undefined)
    setModalOpen(true)
  }

  const openEdit = (n: Numerator) => {
    setEditing(n)
    setModalOpen(true)
  }

  const onSaved = () => {
    setModalOpen(false)
    load()
  }

  const definedObjectTypes = new Set(numerators.map((n) => n.objectType))
  const availableObjectTypes = ALL_OBJECT_TYPES.filter((t) => !definedObjectTypes.has(t))

  const columns: ColumnDef<Numerator>[] = [
    { key: 'label', header: 'Etiket', accessor: (n) => n.label, filterType: 'text' },
    {
      key: 'objectType',
      header: 'Modül / Nesne',
      accessor: (n) => OBJECT_TYPE_LABELS[n.objectType] ?? n.objectType,
      filterType: 'text',
    },
    {
      key: 'format',
      header: 'Biçim',
      accessor: (n) => `${n.prefix}${n.isEan13 ? '' : n.separator}${'0'.repeat(n.padding)}`,
      render: (n) => <code>{`${n.prefix}${n.isEan13 ? '' : n.separator}${'0'.repeat(n.padding)}${n.isEan13 ? 'C' : ''}`}</code>,
    },
    { key: 'currentCounter', header: 'Güncel Sayaç', accessor: (n) => n.currentCounter ?? 0 },
    {
      key: 'yearlyReset',
      header: 'Yıllık Sıfırlama',
      accessor: (n) => (n.yearlyReset ? 'Evet' : 'Hayır'),
      filterType: 'enum',
      enumOptions: ['Evet', 'Hayır'],
    },
    {
      key: 'isEan13',
      header: 'EAN-13',
      accessor: (n) => (n.isEan13 ? 'Evet' : 'Hayır'),
      filterType: 'enum',
      enumOptions: ['Evet', 'Hayır'],
      render: (n) => (
        <span className={`status-badge ${n.isEan13 ? 'status-approved' : 'status-default'}`}>{n.isEan13 ? 'Evet' : 'Hayır'}</span>
      ),
    },
  ]

  const newButton = (
    // bkz. PROGRESS madde 114 bölüm 1 - "+ Yeni Ekle butonu hiçbir senaryoda kaybolmamalı":
    // tüm nesne türleri tanımlıyken de görünür kalır, modül parametrik/güncellenebilir kalır.
    <button
      type="button"
      className="btn btn-primary"
      onClick={openNew}
      disabled={availableObjectTypes.length === 0}
      title={availableObjectTypes.length === 0 ? 'Tüm nesne türleri için numaratör zaten tanımlı - mevcut satırları "İşlemler > Düzenle" ile güncelleyin.' : undefined}
    >
      + Yeni Numaratör Tanımı
    </button>
  )

  return (
    <div>
      {embedded ? (
        <div className="card-actions" style={{ justifyContent: 'space-between' }}>
          <p className="form-hint" style={{ margin: 0 }}>Toplam {numerators.length} numaratör.</p>
          {newButton}
        </div>
      ) : (
        <PageHeader
          breadcrumb={['Sistem', 'Kurulum', 'Numaratör Yönetimi']}
          title="Numaratör Yönetimi"
          badge={{ icon: Hash, text: `Toplam: ${numerators.length} Numaratör` }}
          actions={<IfPageAction action="CREATE">{newButton}</IfPageAction>}
        />
      )}
      <p className="form-hint">
        Her modül/nesne türü için önek, ayraç, dolgu ve sayaç biçimini burada tanımlayın. Önekte <code>{'{CATEGORY_CODE}'}</code>,{' '}
        <code>{'{YYYY}'}</code> ve <code>{'{YY}'}</code> dinamik tokenları kullanılabilir. Yalnızca <strong>Stok Kartı Kodu</strong> ve{' '}
        <strong>tüm nesne türleri</strong> (Fatura, İrsaliye, Yevmiye Fişi, Müşteri/Tedarikçi Kodu, Ürün Kodu/Barkodu, Depo Kodu,
        İade, Tahsilat/Ödeme) gerçek üretim akışlarına bağlıdır ve buradan tek merkezden yönetilir (bkz. PROGRESS madde 115).
      </p>
      <DataTable
        rows={numerators}
        columns={columns}
        getRowId={(n) => n.id!}
        onEdit={openEdit}
        searchPlaceholder="Numaratör ara..."
        storageKey={embedded ? undefined : 'table_numerators_v1'}
      />
      {modalOpen && (
        <Modal title={editing ? `${editing.label} - Düzenle` : 'Yeni Numaratör Tanımı'} onClose={() => setModalOpen(false)}>
          <NumeratorForm apiBase={apiBase} numerator={editing} availableObjectTypes={availableObjectTypes} onSaved={onSaved} />
        </Modal>
      )}
    </div>
  )
}

function NumeratorForm({
  apiBase,
  numerator,
  availableObjectTypes,
  onSaved,
}: {
  apiBase: string
  numerator?: Numerator
  availableObjectTypes: string[]
  onSaved: () => void
}) {
  const [objectType, setObjectType] = useState(numerator?.objectType ?? availableObjectTypes[0] ?? '')
  const [label, setLabel] = useState(numerator?.label ?? '')
  const [prefix, setPrefix] = useState(numerator?.prefix ?? '')
  const [separator, setSeparator] = useState(numerator?.separator ?? '-')
  const [padding, setPadding] = useState(String(numerator?.padding ?? 6))
  const [yearlyReset, setYearlyReset] = useState(numerator?.yearlyReset ?? false)
  const [isEan13, setIsEan13] = useState(numerator?.isEan13 ?? false)
  const { showNotification } = useNotification()
  const [saving, setSaving] = useState(false)

  const paddingNum = Number(padding) || 0

  // bkz. GÖREV bölüm 1.A.7 (Kritik Kısıt) - EAN-13 açıkken Ayraç anlamsızlaşır, istemci
  // tarafında da GÖRSEL olarak kilitlenir (sunucu zaten `applyAndValidate`de zorluyor).
  const toggleEan13 = (checked: boolean) => {
    setIsEan13(checked)
    if (checked) setSeparator('')
  }

  // bkz. yorum - NumeratorController.applyAndValidate ile AYNI ön-kontroller; sunucu nihai
  // hakemdir, burası yalnızca kullanıcıya submit ETMEDEN önce anlık geri bildirim verir.
  const ean13Error = isEan13
    ? prefix.includes('{')
      ? 'EAN-13 numaratöründe dinamik token ({CATEGORY_CODE} vb.) kullanılamaz - önek sabit rakamlardan oluşmalıdır.'
      : !/^\d*$/.test(prefix)
        ? 'EAN-13 numaratöründe önek yalnızca rakam içerebilir.'
        : prefix.length + paddingNum !== 12
          ? `EAN-13 için önek uzunluğu + dolgu hanesi TAM 12 olmalıdır. Şu an: ${prefix.length} + ${paddingNum} = ${prefix.length + paddingNum}`
          : null
    : null

  const preview = computePreview(prefix, separator, paddingNum || 1, isEan13, (numerator?.currentCounter ?? 0) + 1)

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (!label.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Etiket zorunludur' })
      return
    }
    if (!objectType) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Modül/Nesne türü zorunludur' })
      return
    }
    if (paddingNum < 1 || paddingNum > 15) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Sayaç hane sayısı 1-15 arasında olmalıdır' })
      return
    }
    if (ean13Error) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: ean13Error })
      return
    }
    setSaving(true)
    try {
      const payload = {
        objectType,
        label: label.trim(),
        prefix,
        separator: isEan13 ? '' : separator,
        padding: paddingNum,
        yearlyReset,
        isEan13,
      }
      if (numerator?.id) {
        await apiClient.put(`${apiBase}/${numerator.id}`, payload)
      } else {
        await apiClient.post(apiBase, payload)
      }
      showNotification({ type: 'success', title: 'Numaratör Kaydedildi', message: `${label.trim()} başarıyla kaydedildi.` })
      onSaved()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Numaratör Kaydedilemedi', message: err.response?.data?.message ?? 'Numaratör kaydedilemedi' })
    } finally {
      setSaving(false)
    }
  }

  return (
    <form onSubmit={onSubmit}>
      <div className="form-grid-2">
        <label className="form-col-span-2">
          Modül / Nesne Türü <span style={{ color: 'var(--color-danger)' }}>*</span>
          {numerator?.id ? (
            <input value={OBJECT_TYPE_LABELS[objectType] ?? objectType} disabled title="Nesne türü oluşturulduktan sonra değiştirilemez" />
          ) : (
            <select value={objectType} onChange={(e) => setObjectType(e.target.value)} required>
              {availableObjectTypes.map((t) => (
                <option key={t} value={t}>
                  {OBJECT_TYPE_LABELS[t] ?? t}
                </option>
              ))}
            </select>
          )}
        </label>
        <label className="form-col-span-2">
          Etiket <span style={{ color: 'var(--color-danger)' }}>*</span>
          <input value={label} onChange={(e) => setLabel(e.target.value)} required />
        </label>
        <label>
          Önek
          <input
            value={prefix}
            onChange={(e) => setPrefix(e.target.value)}
            placeholder="örn. URN-{YYYY}"
            title={`Desteklenen tokenlar: ${SUPPORTED_TOKENS.join(', ')}`}
          />
        </label>
        <label>
          Ayraç
          <input
            value={separator}
            onChange={(e) => setSeparator(e.target.value)}
            disabled={isEan13}
            title={isEan13 ? 'EAN-13 açıkken ayraç kullanılamaz (12 hane rakam zorunlu)' : undefined}
            maxLength={5}
          />
        </label>
        <label>
          Sayaç Hane Sayısı (Dolgu) <span style={{ color: 'var(--color-danger)' }}>*</span>
          <input type="number" min={1} max={15} value={padding} onChange={(e) => setPadding(e.target.value)} required />
        </label>
        <label>
          Güncel Sayaç
          <input value={numerator?.currentCounter ?? 0} disabled title="Salt-okunur - yalnızca üretim sırasında atomik olarak artar" />
        </label>
        <label className="field-checkbox">
          <input type="checkbox" checked={yearlyReset} onChange={(e) => setYearlyReset(e.target.checked)} />
          Yıl Başında Sayaç Sıfırlansın
        </label>
        <label className="field-checkbox">
          <input type="checkbox" checked={isEan13} onChange={(e) => toggleEan13(e.target.checked)} />
          EAN-13 Kontrol Hanesi Ekle (GS1 Barkod)
        </label>
        {isEan13 && (
          <p className="form-hint form-col-span-2">
            EAN-13 açıkken: Ayraç boşa çekilir/kilitlenir, Önek yalnızca rakamlardan oluşmalı ve <strong>Önek uzunluğu + Dolgu</strong>{' '}
            TAM 12 olmalıdır (13. hane check digit üretim anında otomatik eklenir).
          </p>
        )}
        {ean13Error && <p className="form-error form-col-span-2">{ean13Error}</p>}
        <div className="form-col-span-2">
          <p className="form-hint" style={{ marginBottom: 'var(--space-1)' }}>
            Canlı Önizleme (örnek kategori kodu "ORN" ile):
          </p>
          {preview.value ? <code style={{ fontSize: '1.1em' }}>{preview.value}</code> : <span className="form-error">{preview.error}</span>}
        </div>
      </div>
      <div className="card-actions">
        <button type="submit" className="btn btn-primary" disabled={saving}>
          Kaydet
        </button>
      </div>
    </form>
  )
}
