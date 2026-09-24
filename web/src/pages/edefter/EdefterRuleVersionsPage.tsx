import { confirmDialog } from '../../components/ConfirmDialog'
import { ScrollText } from 'lucide-react'
import { useEffect, useState } from 'react'
import { edefterApi, type EdefterRuleVersion } from '../../api/edefter'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { IfPageAction } from '../../components/PermissionGuard'

/** Şu ana kadar tanımlı bilinen kural kodları (bkz. V85 seed'leri / `EdefterTechnicalRuleProvider`/
 * `EdefterDeadlineRuleProvider`) - serbest metin alanına yalnızca ÖNERİ olarak sunulur, yeni bir
 * kod da girilebilir (GİB ileride yeni bir kural türü tanımlarsa kod DEĞİŞMEDEN kullanılabilsin). */
const KNOWN_RULE_CODES = [
  'DEADLINE_FORMULA', 'MAX_FILE_SIZE_BYTES', 'MAX_RECORD_COUNT', 'PREFERENCE_CHANGE_WINDOW',
  'RETENTION_YEARS', 'SCHEMATRON_VERSION', 'SUBMITTABLE_ARTIFACTS', 'XSD_VERSION',
]

/**
 * bkz. "mali müşavir gözüyle e-Defter incelemesi" madde 6 - "kanunen bir şey değiştiğinde
 * manuel değiştirmeler yapılabilmesi". `edefter_rule_versions` (GİB'in deadline/dosya boyutu/
 * saklama süresi/XSD sürümü gibi değerlerinin versiyonlu, tarihe-göre-geçerli kaynağı) daha önce
 * yalnızca SQL/migration ile değiştirilebiliyordu - bu ekran onu açar.
 *
 * <p>Kayıtlar HİÇBİR ZAMAN silinmez/üzerine yazılmaz (append-only, backend ile AYNI ilke) -
 * "değiştirmek" yeni bir versiyon EKLEMEK demektir; "Pasife Al" yalnızca eski satırı devre dışı
 * bırakır, silmez (geçmiş dönemler o satırla üretilmiş olabilir - iz kaybolmamalı).
 */
export function EdefterRuleVersionsPage() {
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<EdefterRuleVersion[]>([])
  const [modalOpen, setModalOpen] = useState(false)

  const load = () => { edefterApi.ruleVersions().then(setRows).catch(() => setRows([])) }
  useEffect(load, [])

  const deactivate = async (r: EdefterRuleVersion) => {
    if (!await confirmDialog(`"${r.ruleCode}" (${r.version}) versiyonunu pasife almak istediğinize emin misiniz? Kayıt silinmez, yalnızca artık geçerli sürüm olarak kullanılmaz.`)) return
    try {
      await edefterApi.deactivateRuleVersion(r.id)
      showNotification({ type: 'success', title: 'Pasife Alındı', message: `${r.ruleCode} (${r.version})` })
      load()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Hata', message: err.response?.data?.message ?? 'Pasife alınamadı' })
    }
  }

  const columns: ColumnDef<EdefterRuleVersion>[] = [
    { key: 'ruleCode', header: 'Kural Kodu', accessor: (r) => r.ruleCode, filterType: 'enum', enumOptions: [...new Set(rows.map((r) => r.ruleCode))], width: '200px' },
    { key: 'version', header: 'Versiyon', accessor: (r) => r.version, filterType: 'text', width: '110px' },
    {
      key: 'scope', header: 'Kapsam', accessor: (r) => (r.companyId ? 'Bu Şirket' : 'Küresel (Tüm Şirketler)'),
      filterType: 'enum', enumOptions: ['Bu Şirket', 'Küresel (Tüm Şirketler)'], width: '170px',
      render: (r) => <span className={`status-badge ${r.companyId ? 'status-badge-blue' : 'status-badge-amber'}`}>{r.companyId ? 'Bu Şirket' : 'Küresel'}</span>,
    },
    { key: 'effectiveFrom', header: 'Geçerlilik Başlangıcı', accessor: (r) => r.effectiveFrom, filterType: 'dateRange', width: '150px' },
    { key: 'effectiveTo', header: 'Geçerlilik Bitişi', accessor: (r) => r.effectiveTo ?? '', width: '150px' },
    {
      key: 'isActive', header: 'Durum', accessor: (r) => (r.isActive ? 'Aktif' : 'Pasif'), filterType: 'enum', enumOptions: ['Aktif', 'Pasif'], width: '100px',
      render: (r) => <span className={`status-badge ${r.isActive ? 'status-approved' : 'status-default'}`}>{r.isActive ? 'Aktif' : 'Pasif'}</span>,
    },
    { key: 'valueJson', header: 'Değer', accessor: (r) => r.valueJson, width: '220px', render: (r) => <code style={{ fontSize: '.75rem' }}>{r.valueJson}</code> },
    { key: 'sourceReference', header: 'Kaynak', accessor: (r) => r.sourceReference, filterType: 'text' },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe', 'Kurulum', 'e-Defter Kural Parametreleri']}
        title="e-Defter Kural Parametreleri"
        badge={{ icon: ScrollText, text: `${rows.filter((r) => r.isActive).length} aktif versiyon` }}
        actions={
          <IfPageAction action="CREATE">
            <button type="button" className="btn btn-primary" onClick={() => setModalOpen(true)}>
              + Yeni Kural Versiyonu
            </button>
          </IfPageAction>
        }
      />
      <p className="form-hint" style={{ marginTop: 0 }}>
        GİB'in son tarih formülü / dosya boyutu limiti / saklama süresi / XSD sürümü gibi değerlerinin
        <strong> tarihe göre geçerli, versiyonlu</strong> kaynağı. Bir kural değiştiğinde yeni bir versiyon EKLENİR
        (mevcut satırlar SİLİNMEZ/değiştirilmez) - geçmiş dönemler işlendikleri andaki kural sürümüyle
        değerlendirilmeye devam eder. Küresel (tüm şirketleri etkileyen) bir kural eklemek yalnızca
        Platform Yöneticisi'ne açıktır.
      </p>
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => r.id}
        searchPlaceholder="Kural kodu / kaynak ara..."
        storageKey="table_edefter_rule_versions_v1"
        emptyMessage="Henüz kural versiyonu yok."
        actionsWidth="110px"
        renderRowActions={(r) => (
          r.isActive
            ? <button type="button" className="icon-btn icon-btn-danger" title="Pasife Al" onClick={() => deactivate(r)}>✕</button>
            : null
        )}
      />
      {modalOpen && (
        <Modal title="Yeni Kural Versiyonu" onClose={() => setModalOpen(false)}>
          <RuleVersionForm onDone={() => { setModalOpen(false); load() }} onError={(msg) => showNotification({ type: 'error', title: 'Hata', message: msg })} />
        </Modal>
      )}
    </div>
  )
}

function RuleVersionForm({ onDone, onError }: { onDone: () => void; onError: (msg: string) => void }) {
  const [ruleCode, setRuleCode] = useState('')
  const [version, setVersion] = useState('')
  const [effectiveFrom, setEffectiveFrom] = useState(new Date().toISOString().slice(0, 10))
  const [effectiveTo, setEffectiveTo] = useState('')
  const [valueJson, setValueJson] = useState('{\n  \n}')
  const [sourceReference, setSourceReference] = useState('')
  const [global, setGlobal] = useState(false)
  const [saving, setSaving] = useState(false)

  const submit = async () => {
    if (!ruleCode.trim() || !version.trim() || !sourceReference.trim()) {
      onError('Kural kodu, versiyon ve kaynak referansı zorunludur.')
      return
    }
    try {
      JSON.parse(valueJson)
    } catch {
      onError('Değer alanı geçerli bir JSON olmalıdır (ör. {"value": 100000000}).')
      return
    }
    setSaving(true)
    try {
      await edefterApi.createRuleVersion({
        global,
        ruleCode: ruleCode.trim(),
        version: version.trim(),
        effectiveFrom,
        effectiveTo: effectiveTo || undefined,
        valueJson,
        sourceReference: sourceReference.trim(),
      })
      onDone()
    } catch (err: any) {
      onError(err.response?.data?.message ?? 'Kural versiyonu oluşturulamadı.')
    } finally {
      setSaving(false)
    }
  }

  return (
    <div>
      <div className="form-grid-2">
        <label className="form-col-span-2">
          Kural Kodu <span style={{ color: 'var(--color-danger)' }}>*</span>
          <input list="edefter-rule-codes" value={ruleCode} onChange={(e) => setRuleCode(e.target.value)} placeholder="ör. DEADLINE_FORMULA" />
          <datalist id="edefter-rule-codes">
            {KNOWN_RULE_CODES.map((c) => <option key={c} value={c} />)}
          </datalist>
        </label>
        <label>
          Versiyon Etiketi <span style={{ color: 'var(--color-danger)' }}>*</span>
          <input value={version} onChange={(e) => setVersion(e.target.value)} placeholder="ör. v1-gib-2026" />
        </label>
        <label>
          Geçerlilik Başlangıcı <span style={{ color: 'var(--color-danger)' }}>*</span>
          <input type="date" value={effectiveFrom} onChange={(e) => setEffectiveFrom(e.target.value)} />
        </label>
        <label className="form-col-span-2">
          Geçerlilik Bitişi (opsiyonel)
          <input type="date" value={effectiveTo} onChange={(e) => setEffectiveTo(e.target.value)} />
        </label>
        <label className="form-col-span-2">
          Değer (JSON) <span style={{ color: 'var(--color-danger)' }}>*</span>
          <textarea rows={4} style={{ fontFamily: 'monospace' }} value={valueJson} onChange={(e) => setValueJson(e.target.value)} />
        </label>
        <label className="form-col-span-2">
          Kaynak Referansı <span style={{ color: 'var(--color-danger)' }}>*</span>
          <input value={sourceReference} onChange={(e) => setSourceReference(e.target.value)}
            placeholder="Hangi GİB duyurusuna/tebliğe/kılavuza dayandığı (denetlenebilirlik için)" />
        </label>
        <label className="field-checkbox form-col-span-2">
          <input type="checkbox" checked={global} onChange={(e) => setGlobal(e.target.checked)} />
          Bu değişiklik TÜM şirketleri etkilesin (küresel kural — yalnızca Platform Yöneticisi ekleyebilir)
        </label>
      </div>
      <div className="card-actions">
        <button type="button" className="btn btn-primary" onClick={submit} disabled={saving}>Kaydet</button>
      </div>
    </div>
  )
}
