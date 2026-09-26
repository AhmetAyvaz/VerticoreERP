import { confirmDialog } from '../../components/ConfirmDialog'
import { displayCellText } from '../../utils/date'
import { statusLabel } from '../../components/StatusBadge'
import { AlertTriangle, BookLock, Eye, FastForward, FilePlus2, Info, RefreshCw, ShieldCheck } from 'lucide-react'
import { useCallback, useEffect, useMemo, useState } from 'react'
import { apiClient } from '../../api/client'
import type { FiscalYear } from '../../api/types'
import {
  edefterApi,
  pollJob,
  type EdefterArtifact,
  type EdefterCorrectionCase,
  type EdefterJob,
  type EdefterPeriod,
  type EdefterPrecheckResult,
  type EdefterPreviewResult,
} from '../../api/edefter'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Drawer } from '../../components/Drawer'
import { HeaderActionsMenu } from '../../components/HeaderActionsMenu'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { downloadFromApi } from '../../utils/downloadBlob'

/** bkz. "mali müşavir gözüyle e-Defter incelemesi" (madde 1/2/3/4/5) - EdefterState (backend
 * enum) ile AYNI ordinal sırası: LOCKING ve sonrası "journal hard locked" (bkz. EdefterEnums.
 * isJournalHardLocked - CANCELLED hariç). Düzeltme vakası yalnızca bu durumlarda anlamlıdır;
 * önizleme yalnızca bu durumlara ULAŞILMADAN önce anlamlıdır. */
const HARD_LOCKED_STATUSES = new Set([
  'LOCKING', 'LOCKED', 'GENERATING', 'GENERATED', 'GENERATION_FAILED', 'SIGNING', 'SIGNED',
  'SIGNING_FAILED', 'SUBMITTING', 'SUBMITTED', 'GIB_PROCESSING', 'GIB_APPROVED', 'GIB_REJECTED',
  'ARCHIVING', 'ARCHIVED', 'ARCHIVE_FAILED',
])
/** Bu durumlara ulaşmış bir dönem artık "geç kaldım" uyarısı GEREKTİRMEZ - iş zaten ilerliyor/bitti. */
const DEADLINE_SATISFIED_STATUSES = new Set(['SUBMITTED', 'GIB_PROCESSING', 'GIB_APPROVED', 'ARCHIVING', 'ARCHIVED'])

const UPLOAD_PREFERENCE_LABEL: Record<string, string> = {
  MONTHLY: 'Aylık',
  TAX_PERIOD_BASED: 'Vergilendirme Dönemine Göre',
}
const SIGNATURE_METHOD_LABEL: Record<string, string> = {
  LOCAL_QUALIFIED: 'Yerel Nitelikli e-İmza',
  LOCAL_MALI_MUHUR: 'Yerel Mali Mühür',
  CLOUD_HSM: 'Bulut HSM',
  INTEGRATOR: 'Entegratör Üzerinden',
}

const CORRECTION_TYPE_LABEL: Record<string, string> = {
  REVERSAL: 'Ters Kayıt (otomatik, sonraki açık dönemde)',
  ADJUSTMENT: 'Düzeltme Kaydı',
  OMITTED_ENTRY: 'Unutulan/Eksik Fiş',
  WRONG_ACCOUNT: 'Yanlış Hesap',
  WRONG_AMOUNT: 'Yanlış Tutar',
  WRONG_DOCUMENT_REFERENCE: 'Yanlış Belge Referansı',
  TECHNICAL_REGENERATION: 'Teknik Yeniden Üretim',
  OTHER: 'Diğer',
}
const CORRECTION_STATUS_LABEL: Record<string, string> = {
  DRAFT: 'Taslak',
  PENDING_APPROVAL: 'Onay Bekliyor',
  APPROVED: 'Onaylandı',
  APPLIED: 'Uygulandı',
  REJECTED: 'Reddedildi',
  CANCELLED: 'İptal',
}
const CORRECTION_STATUS_CLASS: Record<string, string> = {
  DRAFT: 'status-badge-gray',
  PENDING_APPROVAL: 'status-badge-amber',
  APPROVED: 'status-badge-blue',
  APPLIED: 'status-badge-green',
  REJECTED: 'status-badge-red',
  CANCELLED: 'status-badge-red',
}

function isOverdue(p: EdefterPeriod): boolean {
  if (!p.submissionDeadline || DEADLINE_SATISFIED_STATUSES.has(p.status) || p.status === 'ARCHIVED') return false
  return p.submissionDeadline < new Date().toISOString().slice(0, 10)
}

const MONTHS = ['Ocak', 'Şubat', 'Mart', 'Nisan', 'Mayıs', 'Haziran', 'Temmuz', 'Ağustos', 'Eylül', 'Ekim', 'Kasım', 'Aralık']

const STATUS_LABEL: Record<string, string> = {
  DRAFT: 'Taslak',
  PRECHECK_RUNNING: 'Ön Kontrol Yapılıyor',
  PRECHECK_FAILED: 'Ön Kontrol Hatalı',
  PRECHECK_PASSED: 'Ön Kontrol Başarılı',
  NUMBERING: 'Numaralandırılıyor',
  NUMBERED: 'Numaralandırıldı',
  LOCKING: 'Kilitleniyor',
  LOCKED: 'Kilitli',
  GENERATING: 'XML Üretiliyor',
  GENERATED: 'XML Hazır',
  GENERATION_FAILED: 'XML Üretim Hatası',
  SIGNING: 'İmzalanıyor',
  SIGNED: 'İmzalandı',
  SIGNING_FAILED: 'İmza Hatası',
  SUBMITTING: "GİB'e Gönderiliyor",
  SUBMITTED: 'GİB İşliyor',
  GIB_PROCESSING: 'GİB İşliyor',
  GIB_APPROVED: 'GİB Onaylandı',
  GIB_REJECTED: 'GİB Reddetti',
  ARCHIVING: 'Arşivleniyor',
  ARCHIVED: 'Arşivlendi',
  ARCHIVE_FAILED: 'Arşiv Hatası',
  CANCELLED: 'İptal',
}

const STATUS_CLASS: Record<string, string> = {
  DRAFT: 'status-badge-gray',
  PRECHECK_FAILED: 'status-badge-red',
  PRECHECK_PASSED: 'status-badge-blue',
  NUMBERED: 'status-badge-blue',
  LOCKED: 'status-badge-purple',
  GENERATED: 'status-badge-blue',
  GENERATION_FAILED: 'status-badge-red',
  SIGNED: 'status-badge-blue',
  SIGNING_FAILED: 'status-badge-red',
  SUBMITTED: 'status-badge-amber',
  GIB_PROCESSING: 'status-badge-amber',
  GIB_APPROVED: 'status-badge-green',
  GIB_REJECTED: 'status-badge-red',
  ARCHIVED: 'status-badge-green',
  ARCHIVE_FAILED: 'status-badge-red',
  CANCELLED: 'status-badge-red',
}
const badgeClass = (s: string) =>
  STATUS_CLASS[s] ?? (s.endsWith('_RUNNING') || s.endsWith('ING') ? 'status-badge-amber' : 'status-badge-gray')

// bkz. PROGRESS madde 128 - ham backend enum'ları insan-okur Türkçe etiketlere çevirir.
// Backend enum'ları/API payload'ları DEĞİŞMEZ; yalnızca render katmanı.

/** `XML / Berat Dosyaları` tablosu - dosya türü etiketleri. */
const ARTIFACT_TYPE_LABEL: Record<string, string> = {
  JOURNAL_XML: 'Yevmiye Defteri XML Dosyası',
  GENERAL_LEDGER_XML: 'Defter-i Kebir XML Dosyası',
  JOURNAL_BERAT: 'Yevmiye Defteri Beratı',
  GENERAL_LEDGER_BERAT: 'Defter-i Kebir Beratı',
  GIB_APPROVED_JOURNAL_BERAT: 'Yevmiye Defteri Beratı (GİB Onaylı)',
  GIB_APPROVED_GENERAL_LEDGER_BERAT: 'Defter-i Kebir Beratı (GİB Onaylı)',
  SUBMISSION_RESPONSE: 'GİB Gönderim Yanıtı',
  SIGNATURE_ENVELOPE: 'İmza Zarfı',
}
const artifactTypeLabel = (t: string) => ARTIFACT_TYPE_LABEL[t] ?? t

/** `İşlem Geçmişi` tablosu - `İŞLEM` kolonu (job operasyonu). */
const JOB_OPERATION_LABEL: Record<string, string> = {
  EDEFTER_PRECHECK: 'Ön Kontrol Değerlendirmesi',
  EDEFTER_NUMBERING: 'Yevmiye Numaralandırma',
  EDEFTER_GENERATION: 'e-Defter XML Oluşturma',
  EDEFTER_SIGNING: 'İmzalama / Mali Mühür İşlemi',
  EDEFTER_SUBMISSION: "GİB'e Gönderim",
  EDEFTER_GIB_STATUS_CHECK: 'GİB Durum Sorgusu',
  EDEFTER_DOWNLOAD: 'Dosya İndirme',
  EDEFTER_ARCHIVE: 'Arşivleme',
  EDEFTER_INTEGRITY_SCAN: 'Bütünlük Taraması',
}
const jobOperationLabel = (op: string) => JOB_OPERATION_LABEL[op] ?? op

/** `İşlem Geçmişi` tablosu - `DURUM` kolonu (job durumu). QUEUED/RUNNING → "İşleniyor". */
const JOB_STATUS_LABEL: Record<string, string> = {
  QUEUED: 'İşleniyor',
  RUNNING: 'İşleniyor',
  SUCCEEDED: 'Başarılı',
  FAILED: 'Başarısız / Hata',
  CANCELLED: 'İptal Edildi',
}
const JOB_STATUS_CLASS: Record<string, string> = {
  QUEUED: 'status-badge-amber',
  RUNNING: 'status-badge-amber',
  SUCCEEDED: 'status-badge-green',
  FAILED: 'status-badge-red',
  CANCELLED: 'status-badge-gray',
}
const jobStatusLabel = (s: string) => JOB_STATUS_LABEL[s] ?? s
const jobStatusClass = (s: string) => JOB_STATUS_CLASS[s] ?? 'status-badge-gray'

/** Aksiyon odaklı hata bildirimleri (`SONUÇ / HATA` kolonu + bildirimler). */
function humanizeErrorCode(code?: string, message?: string): string {
  switch (code) {
    case 'SIGNER_NOT_CONFIGURED':
      return 'İmzalama Sağlayıcısı Eksik: Sistem > Entegrasyonlar menüsünden geçerli bir imza/mühür sağlayıcısı tanımlayın.'
    case 'SUBMISSION_NOT_CONFIGURED':
      return "GİB Gönderim Sağlayıcısı Eksik: Sistem > Entegrasyonlar menüsünden bir GİB gönderim/entegratör sağlayıcısı tanımlayın."
    case 'SUBMISSION_TRANSIENT_FAILURE':
      return 'GİB servisine geçici olarak ulaşılamadı. İşlem daha sonra yeniden denenebilir.' + (message ? ` (${message})` : '')
    case 'EARLIER_PERIOD_NOT_NUMBERED':
      return 'Önceki ay(lar) henüz numaralandırılmadı. Yevmiye numaralandırma aylar arasında kesintisiz ilerlemelidir.'
    case 'CONCURRENT_OPERATION':
      return 'Bu mali yıl için başka bir e-Defter işlemi sürüyor. Lütfen tamamlanmasını bekleyin.'
    default:
      return (code ? `[${code}] ` : '') + (message ?? 'İşlem başarısız.')
  }
}

/** `{"summary":"run=209 journalParts=1 ..."}` gibi geliştirici loglarını profesyonel Türkçe cümleye çevirir. */
function summaryText(progressJson?: string): string {
  if (!progressJson) return ''
  try {
    const parsed = JSON.parse(progressJson) as { summary?: unknown }
    return typeof parsed.summary === 'string' ? parsed.summary : progressJson
  } catch {
    return progressJson
  }
}

function humanizeJobResult(j: EdefterJob): string {
  if (j.errorCode) return humanizeErrorCode(j.errorCode, j.errorMessage)
  const s = summaryText(j.progressJson)
  if (!s) return '—'
  const num = (re: RegExp, dflt = 0) => {
    const m = re.exec(s)
    return m ? Number(m[1]) : dflt
  }
  switch (j.operation) {
    case 'EDEFTER_PRECHECK':
      return `Ön kontrol ${num(/errors=(\d+)/)} hata ve ${num(/warnings=(\d+)/)} uyarı ile tamamlandı.`
    case 'EDEFTER_NUMBERING': {
      const m = /numbered (\d+)\.\.(\d+) \((\d+) fiş/.exec(s)
      return m
        ? `Yevmiye maddeleri numaralandırıldı (No ${m[1]}–${m[2]}, ${m[3]} fiş) ve dönem kilitlendi.`
        : 'Yevmiye maddeleri numaralandırıldı ve dönem kilitlendi.'
    }
    case 'EDEFTER_GENERATION': {
      const journal = num(/journalParts=(\d+)/, 1)
      const berats = num(/berats=(\d+)/)
      const total = num(/artifacts=(\d+)/)
      const kebir = Math.max(total - journal - berats, 0)
      return `Defter dosyaları üretildi (${journal} parça Yevmiye, ${kebir} parça Kebir, ${berats} Berat).`
    }
    case 'EDEFTER_SIGNING': {
      const m = /signed (\d+) berat/.exec(s)
      return m ? `${m[1]} berat imzalandı / mühürlendi.` : 'Beratlar imzalandı / mühürlendi.'
    }
    case 'EDEFTER_SUBMISSION':
      if (/outcome=ALREADY_SUBMITTED/.test(s)) return 'Beratlar zaten gönderilmişti; yeni bir gönderim yapılmadı.'
      if (/outcome=GIB_REJECTED/.test(s)) return 'GİB gönderimi reddetti. Ayrıntılar için gönderim kaydına bakın.'
      if (/outcome=SUBMITTED/.test(s)) {
        const ref = /ref=([^\s]+)/.exec(s)
        return "Beratlar GİB'e gönderildi." + (ref ? ` (Referans: ${ref[1]})` : '')
      }
      return s
    case 'EDEFTER_GIB_STATUS_CHECK':
      if (/approved=true/.test(s))
        return 'GİB beratları onayladı. (Berat KABUL edildi; muhasebe kayıtlarının içerik/vergi denetimi anlamına gelmez.)'
      return `GİB durumu: ${/state=(\w+)/.exec(s)?.[1] ?? 'bilinmiyor'}.`
    case 'EDEFTER_ARCHIVE': {
      const m = /primary=(\d+) secondary=(\d+)/.exec(s)
      return m ? `Dosyalar arşivlendi (${m[1]} birincil, ${m[2]} ikincil kopya).` : 'Dosyalar arşivlendi.'
    }
    case 'EDEFTER_INTEGRITY_SCAN': {
      const m = /checked=(\d+) ok=(\d+) mismatch=(\d+) missing=(\d+)/.exec(s)
      return m
        ? `Bütünlük taraması: ${m[1]} dosya kontrol edildi, ${m[2]} sağlam, ${m[3]} bozuk, ${m[4]} eksik.`
        : 'Bütünlük taraması tamamlandı.'
    }
    default:
      return s
  }
}

/** Aşama çubuğu: yasal sürecin sırası ve seçili ayın hangi aşamada olduğu. */
const FLOW_STEPS = ['Ön Kontrol', 'Numaralandır ve Kilitle', 'XML / Berat Üret', 'İmzala', 'GİB’e Gönder', 'GİB Sonucu', 'Arşiv']
function flowStepIndex(status: string): number {
  switch (status) {
    case 'DRAFT': case 'PRECHECK_RUNNING': case 'PRECHECK_FAILED': return 0
    case 'PRECHECK_PASSED': case 'NUMBERING': case 'NUMBERED': return 1
    case 'LOCKING': case 'LOCKED': case 'GENERATING': case 'GENERATION_FAILED': return 2
    case 'GENERATED': case 'SIGNING': case 'SIGNING_FAILED': return 3
    case 'SIGNED': case 'SUBMITTING': return 4
    case 'ARCHIVED': return FLOW_STEPS.length
    default: return 5
  }
}
function FlowStepBar({ status }: { status: string }) {
  const current = flowStepIndex(status)
  return (
    <ol style={{ display: 'flex', flexWrap: 'wrap', gap: '0.35rem', listStyle: 'none', padding: 0, margin: '0.75rem 0 0' }} aria-label="e-Defter aşamaları">
      {FLOW_STEPS.map((label, i) => {
        const done = i < current
        const active = i === current
        return (
          <li
            key={label}
            aria-current={active ? 'step' : undefined}
            style={{
              padding: '0.2rem 0.6rem',
              borderRadius: 999,
              fontSize: '0.75rem',
              border: '1px solid var(--color-border-strong)',
              background: active ? 'var(--color-primary)' : done ? 'var(--color-success-bg-soft)' : 'transparent',
              color: active ? '#fff' : done ? 'var(--color-success)' : 'var(--color-text-muted)',
              fontWeight: active ? 600 : 400,
            }}
          >
            {done ? '✓ ' : `${i + 1}. `}
            {label}
          </li>
        )
      })}
    </ol>
  )
}

/** Ön kontrol bulgularındaki ham kodların okunur karşılıkları. */
const CHECK_GROUP_LABEL: Record<string, string> = { ACCOUNTING: 'Muhasebe', TECHNICAL: 'Teknik', DOCUMENT: 'Belge' }
const SEVERITY_LABEL: Record<string, string> = { INFO: 'Bilgi', WARNING: 'Uyarı', ERROR: 'Hata' }

/** Duruma göre bir sonraki aksiyon. */
function nextAction(status: string): { key: string; label: string } | null {
  switch (status) {
    case 'DRAFT':
    case 'PRECHECK_FAILED':
    case 'PRECHECK_PASSED':
      return { key: 'pre-check', label: 'Ön Kontrol' }
    case 'NUMBERED':
      return null
    case 'LOCKED':
    case 'GENERATION_FAILED':
      return { key: 'generate', label: 'XML / Berat Üret' }
    case 'GENERATED':
      return { key: 'sign', label: 'İmzala' }
    case 'SIGNING_FAILED':
    case 'SIGNED':
      return { key: 'submit', label: "GİB'e Gönder" }
    case 'SUBMITTED':
    case 'GIB_PROCESSING':
      return { key: 'submission-status', label: 'GİB Durumunu Kontrol Et' }
    case 'GIB_APPROVED':
      return { key: 'archive', label: 'Arşivle' }
    case 'GIB_REJECTED':
      return { key: 'generate', label: 'Düzelt ve Yeniden Üret' }
    default:
      return null
  }
}

export function EdefterPage() {
  const { showNotification } = useNotification()
  const [fiscalYears, setFiscalYears] = useState<FiscalYear[]>([])
  const [inventoryDate, setInventoryDate] = useState(() => `${new Date().getFullYear()}-01-01`)
  const [fyId, setFyId] = useState<number | ''>('')
  const [periods, setPeriods] = useState<EdefterPeriod[]>([])
  const [selectedId, setSelectedId] = useState<number | null>(null)
  const [busy, setBusy] = useState(false)
  const [enableOpen, setEnableOpen] = useState(false)
  const [inventoryOpen, setInventoryOpen] = useState(false)
  const [precheck, setPrecheck] = useState<EdefterPrecheckResult[]>([])
  const [artifacts, setArtifacts] = useState<EdefterArtifact[]>([])
  const [jobs, setJobs] = useState<EdefterJob[]>([])
  const [corrections, setCorrections] = useState<EdefterCorrectionCase[]>([])

  // bkz. madde 3 ("yükleme tercihi + e-Defter başlangıç tarihi UI'dan seçilemiyor") - Etkinleştir formu.
  const [enableUploadPreference, setEnableUploadPreference] = useState('MONTHLY')
  const [enableSignatureMethod, setEnableSignatureMethod] = useState('INTEGRATOR')
  const [enableStartDate, setEnableStartDate] = useState('')

  // bkz. madde 1 (Düzeltme Vakası UI).
  const [correctionModalOpen, setCorrectionModalOpen] = useState(false)
  const [applyModalFor, setApplyModalFor] = useState<EdefterCorrectionCase | null>(null)

  // bkz. madde 5 (kilitlemeden önce içerik önizlemesi).
  const [previewOpen, setPreviewOpen] = useState(false)
  const [previewData, setPreviewData] = useState<EdefterPreviewResult | null>(null)
  const [previewLoading, setPreviewLoading] = useState(false)

  // bkz. madde 4 (aylar için toplu/sıralı işlem).
  const [batchRunning, setBatchRunning] = useState(false)
  const [batchLog, setBatchLog] = useState<string[]>([])

  const fy = useMemo(() => fiscalYears.find((f) => f.id === fyId), [fiscalYears, fyId])
  const selected = useMemo(() => periods.find((p) => p.id === selectedId) ?? null, [periods, selectedId])

  const loadFiscalYears = useCallback(() => {
    apiClient.get<FiscalYear[]>('/api/accounting/fiscal-years').then((res) => {
      setFiscalYears(res.data)
      if (res.data.length && fyId === '') setFyId(res.data[0].id!)
    })
  }, [fyId])
  useEffect(loadFiscalYears, [loadFiscalYears])

  // Etkinleştir formunun başlangıç tarihi varsayılanı: seçili mali yılın başlangıcı.
  useEffect(() => {
    if (fy && !fy.edefterEnabled) setEnableStartDate(fy.startDate?.slice(0, 10) ?? '')
  }, [fy])

  const loadPeriods = useCallback(() => {
    if (!fyId) return
    edefterApi.periods(fyId).then((p) => {
      setPeriods(p)
    })
  }, [fyId])
  useEffect(loadPeriods, [loadPeriods])

  const loadDetail = useCallback(() => {
    if (!selectedId) return
    edefterApi.preCheckResults(selectedId).then(setPrecheck).catch(() => setPrecheck([]))
    edefterApi.artifacts(selectedId).then(setArtifacts).catch(() => setArtifacts([]))
    edefterApi.jobsForPeriod(selectedId).then(setJobs).catch(() => setJobs([]))
    edefterApi.corrections().then((all) => setCorrections(all.filter((c) => c.originalPeriodId === selectedId))).catch(() => setCorrections([]))
  }, [selectedId])
  useEffect(loadDetail, [loadDetail])

  const enable = async () => {
    if (!fyId) return
    setBusy(true)
    try {
      await edefterApi.enable(fyId, {
        uploadPreference: enableUploadPreference,
        signatureMethod: enableSignatureMethod,
        edefterStartDate: enableStartDate || undefined,
      })
      showNotification({ type: 'success', title: 'e-Defter Etkinleştirildi', message: '12 aylık dönem oluşturuldu.' })
      // bkz. görsel doğrulama sırasında bulunan hata: `fy.edefterEnabled` ayrı bir state'ten
      // (fiscalYears) geliyor - yalnızca loadPeriods() çağrılırsa etkinleştirme formu SESSİZCE
      // ekranda kalmaya devam ediyordu (kullanıcı sayfayı elle yenilemeden dönem ızgarasını
      // GÖREMEZDİ). fiscalYears de tazelenmeli.
      loadFiscalYears()
      loadPeriods()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Hata', message: err.response?.data?.message ?? 'Etkinleştirilemedi' })
    } finally {
      setBusy(false)
    }
  }

  const openPreview = async () => {
    if (!selectedId) return
    setPreviewOpen(true)
    setPreviewLoading(true)
    try {
      setPreviewData(await edefterApi.preview(selectedId))
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Önizleme Alınamadı', message: err.response?.data?.message ?? 'Hata' })
      setPreviewOpen(false)
    } finally {
      setPreviewLoading(false)
    }
  }

  /** bkz. madde 4 - `periodId` verilirse (toplu işlem) o dönem için çalışır, aksi halde şu an
   * seçili dönem için. Sonucu `{ok, message}` olarak döner (toplu işlemde durup durmayacağına
   * karar vermek için) - tekil kullanımda olduğu gibi ayrıca bildirim de gösterir. */
  const runStep = async (key: string, periodId: number, notify = true): Promise<{ ok: boolean; message: string }> => {
    try {
      const fn: Record<string, () => Promise<{ jobId?: string }>> = {
        'pre-check': () => edefterApi.preCheck(periodId),
        'lock-and-number': () => edefterApi.lockAndNumber(periodId),
        generate: () => edefterApi.generate(periodId),
        sign: () => edefterApi.sign(periodId),
        submit: () => edefterApi.submit(periodId),
        'submission-status': () => edefterApi.submissionStatus(periodId),
        archive: () => edefterApi.archive(periodId),
      }
      const { jobId } = await fn[key]()
      if (jobId) {
        const done = await pollJob(jobId)
        if (done.status === 'FAILED') {
          const msg = humanizeErrorCode(done.errorCode, done.errorMessage)
          if (notify) showNotification({ type: 'error', title: 'İşlem Başarısız', message: msg })
          return { ok: false, message: msg }
        }
        const msg = humanizeJobResult(done)
        if (notify) showNotification({ type: 'success', title: 'İşlem Tamamlandı', message: msg })
        return { ok: true, message: msg }
      }
      return { ok: true, message: 'Tamamlandı.' }
    } catch (err: any) {
      const msg = err.response?.data?.message ?? err.response?.data?.code ?? 'İşlem başarısız'
      if (notify) showNotification({ type: 'error', title: 'Hata', message: msg })
      return { ok: false, message: msg }
    }
  }

  const runAction = async (key: string) => {
    if (!selectedId) return
    setBusy(true)
    try {
      await runStep(key, selectedId)
      loadPeriods()
      loadDetail()
    } finally {
      setBusy(false)
    }
  }

  /** bkz. madde 4 ("Aylar için toplu/sıralı işlem butonu yok") - müteselsil kural zaten ayları
   * sıra zorunlu kıldığından, seçili mali yıldaki TÜM bekleyen (henüz ARCHIVED/CANCELLED olmayan)
   * dönemleri, her biri için o anki durumun izin verdiği bir sonraki adımı sırayla çalıştırarak
   * ilerletir - bir dönem/adım BAŞARISIZ olursa (ör. imza/gönderim sağlayıcısı yapılandırılmamış)
   * DURUR ve nerede kaldığını bildirir (sessizce atlamaz). GİB'e gönderim DAHİL otomatik ilerler -
   * bu, "işlemi bilerek başlatan" kullanıcının onayı sayılır (buton kendisi açık bir eylemdir). */
  const runBatch = async () => {
    if (!fyId) return
    const ok = await confirmDialog('Bekleyen tüm aylar sırayla ilerletilecek; numaralandırma ve kilitleme adımları GERİ ALINAMAZ. Devam edilsin mi?')
    if (!ok) return
    setBatchRunning(true)
    setBatchLog([])
    const log = (line: string) => setBatchLog((prev) => [...prev, line])
    try {
      let current = await edefterApi.periods(fyId)
      const pending = current
        .filter((p) => p.status !== 'ARCHIVED' && p.status !== 'CANCELLED')
        .sort((a, b) => a.periodMonth - b.periodMonth)
      if (pending.length === 0) {
        log('Bekleyen dönem yok - tüm aylar zaten arşivlenmiş.')
        return
      }
      for (const p0 of pending) {
        // her adımdan sonra dönemi TAZE oku (durum bir önceki adımla değişmiş olabilir).
        let guard = 0
        for (;;) {
          if (++guard > 8) {
            log(`${MONTHS[p0.periodMonth - 1]}: çok fazla adım (olası döngü) - durduruldu.`)
            return
          }
          const fresh = (await edefterApi.periods(fyId)).find((p) => p.id === p0.id)
          if (!fresh) break
          const act = nextAction(fresh.status)
          if (!act) {
            log(`${MONTHS[fresh.periodMonth - 1]}: ${STATUS_LABEL[fresh.status] ?? fresh.status} - bu durumda otomatik ilerlenecek bir sonraki adım yok, sıradaki aya geçiliyor.`)
            break
          }
          log(`${MONTHS[fresh.periodMonth - 1]}: ${act.label}...`)
          const r = await runStep(act.key, fresh.id, false)
          if (!r.ok) {
            log(`${MONTHS[fresh.periodMonth - 1]}: DURDU - ${r.message}`)
            showNotification({ type: 'error', title: 'Toplu İşlem Durdu', message: `${MONTHS[fresh.periodMonth - 1]}: ${r.message}` })
            return
          }
          log(`${MONTHS[fresh.periodMonth - 1]}: ✓ ${r.message}`)
          if (act.key === 'submission-status') break // GİB henüz PROCESSING olabilir - sonsuz döngüye girmesin, sıradaki aya geç.
        }
      }
      log('Tüm bekleyen aylar işlendi.')
      showNotification({ type: 'success', title: 'Toplu İşlem Tamamlandı', message: 'Bekleyen aylar sırayla işlendi.' })
    } finally {
      loadPeriods()
      loadDetail()
      setBatchRunning(false)
    }
  }

  const approveCorrection = async (id: number) => {
    setBusy(true)
    try {
      await edefterApi.approveCorrection(id)
      showNotification({ type: 'success', title: 'Onaylandı', message: 'Düzeltme vakası onaylandı - şimdi uygulanabilir.' })
      loadDetail()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Hata', message: err.response?.data?.message ?? 'Onaylanamadı' })
    } finally {
      setBusy(false)
    }
  }

  const periodColumns: ColumnDef<EdefterPeriod>[] = [
    {
      key: 'periodMonth',
      header: 'Ay',
      accessor: (p) => `${String(p.periodMonth).padStart(2, '0')} ${MONTHS[p.periodMonth - 1]}`,
      filterType: 'text',
      render: (p) => (
        <button type="button" className="doc-number-badge" onClick={() => setSelectedId(p.id)}>
          {MONTHS[p.periodMonth - 1]} {p.periodYear}
        </button>
      ),
    },
    {
      key: 'status',
      header: 'Durum',
      accessor: (p) => STATUS_LABEL[p.status] ?? p.status,
      filterType: 'enum',
      enumOptions: [...new Set(periods.map((p) => STATUS_LABEL[p.status] ?? p.status))],
      render: (p) => <span className={`status-badge ${badgeClass(p.status)}`}>{STATUS_LABEL[p.status] ?? p.status}</span>,
    },
    { key: 'journalEntryCount', header: 'Fiş Sayısı', accessor: (p) => p.journalEntryCount, filterType: 'numberRange' },
    {
      key: 'journalRange',
      header: 'Fiş No Aralığı',
      accessor: (p) => (p.startJournalNumber ? `${p.startJournalNumber}-${p.endJournalNumber}` : ''),
      filterType: 'text',
      render: (p) => (p.startJournalNumber ? `${p.startJournalNumber}-${p.endJournalNumber}` : '-'),
    },
    {
      key: 'submissionDeadline',
      header: 'Son Gönderim',
      accessor: (p) => p.submissionDeadline ?? '',
      filterType: 'dateRange',
      render: (p) => {
        const overdue = isOverdue(p)
        return p.submissionDeadline ? (
          <span style={overdue ? { color: 'var(--color-danger, #dc2626)', fontWeight: 700 } : undefined}>
            {overdue && <AlertTriangle size={13} style={{ verticalAlign: '-2px' }} />} {displayCellText(p.submissionDeadline)}{overdue ? ' (SÜRESİ GEÇTİ)' : ''}
          </span>
        ) : '-'
      },
    },
  ]

  const action = selected ? nextAction(selected.status) : null

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe Yönetimi', 'İşlemler', 'e-Defter Listesi']}
        title="e-Defter Listesi"
        badge={{ icon: BookLock, text: fy ? `Mali Yıl ${fy.year ?? ''}` : '' }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <HeaderActionsMenu
              items={[
                { key: 'refresh', label: 'Yenile', icon: <RefreshCw size={14} />, onClick: () => { loadFiscalYears(); loadPeriods(); loadDetail() } },
                { key: 'inventory', label: 'Envanter Defteri (E/EB) İndir', icon: <BookLock size={14} />, onClick: () => setInventoryOpen(true) },
                ...(fy?.edefterEnabled
                  ? [{ key: 'batch', label: batchRunning ? 'İşleniyor…' : 'Bekleyen Ayları Sırayla İşlet', icon: <FastForward size={14} />, onClick: runBatch, disabled: batchRunning || busy }]
                  : []),
              ]}
            />
            {fy && !fy.edefterEnabled && (
              <button type="button" className="btn btn-primary" onClick={() => setEnableOpen(true)}>
                + e-Defter'i Etkinleştir
              </button>
            )}
          </div>
        }
      />

      <div className="report-toolbar">
        <label>
          Mali Yıl
          <select value={fyId} onChange={(e) => { setFyId(Number(e.target.value)); setSelectedId(null) }}>
            {fiscalYears.map((f) => (
              <option key={f.id} value={f.id}>
                {f.year ?? f.startDate?.slice(0, 4)} {f.edefterEnabled ? '• e-Defter aktif' : ''}
              </option>
            ))}
          </select>
        </label>
      </div>

      {batchLog.length > 0 && (
        <div className="card" style={{ marginBottom: '0.75rem', fontSize: '0.8rem', fontFamily: 'monospace', maxHeight: 160, overflow: 'auto' }}>
          {batchLog.map((l, i) => <div key={i}>{l}</div>)}
        </div>
      )}

      {fy && !fy.edefterEnabled && (
        <p className="form-hint">
          Bu mali yıl için e-Defter henüz etkinleştirilmedi. Etkinleştirildiğinde <strong>12 aylık</strong> e-Defter dönemi oluşturulur.
        </p>
      )}

      {enableOpen && (
        <Modal title="e-Defter'i Etkinleştir" onClose={() => setEnableOpen(false)}>
          <p className="form-hint" style={{ marginTop: 0 }}>
            Etkinleştirildiğinde <strong>12 aylık</strong> e-Defter dönemi oluşturulur.
          </p>
          <div className="form-grid-2">
            <label>
              Yükleme Tercihi
              <select value={enableUploadPreference} onChange={(e) => setEnableUploadPreference(e.target.value)}>
                {Object.entries(UPLOAD_PREFERENCE_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
              </select>
            </label>
            <label>
              İmza Yöntemi
              <select value={enableSignatureMethod} onChange={(e) => setEnableSignatureMethod(e.target.value)}>
                {Object.entries(SIGNATURE_METHOD_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
              </select>
            </label>
            <label className="form-col-span-2">
              e-Defter Başlangıç Tarihi
              <input type="date" value={enableStartDate} onChange={(e) => setEnableStartDate(e.target.value)} />
              <span className="form-hint" style={{ display: 'block', marginTop: 2 }}>
                Şirket yıl ortasında kurulduysa/yükümlü olduysa, ilk ayı buradan seçin (varsayılan: mali yıl başlangıcı).
              </span>
            </label>
          </div>
          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={() => setEnableOpen(false)}>Vazgeç</button>
            <button type="button" className="btn btn-primary" onClick={enable} disabled={busy}>e-Defter'i Etkinleştir</button>
          </div>
        </Modal>
      )}

      {inventoryOpen && (
        <Modal title="Envanter Defteri (E) ve Beratı (EB)" onClose={() => setInventoryOpen(false)}>
          <p className="form-hint" style={{ marginTop: 0 }}>
            Seçilen tarihteki bilanço bakiyeleri ve ürün stoklarından Envanter Defteri (E) ve Beratı (EB) üretir, yerel imzayla imzalar, GİB adlı zip olarak indirir.
          </p>
          <label>
            Envanter Tarihi
            <input type="date" value={inventoryDate} onChange={(e) => setInventoryDate(e.target.value)} aria-label="Envanter tarihi" />
          </label>
          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={() => setInventoryOpen(false)}>Vazgeç</button>
            <button
              type="button"
              className="btn btn-primary"
              disabled={!inventoryDate}
              onClick={() => {
                setInventoryOpen(false)
                downloadFromApi(edefterApi.inventoryExportUrl(inventoryDate), `envanter-${inventoryDate}.zip`).catch(() => showNotification({ type: 'error', title: 'Envanter üretilemedi', message: 'Envanter Defteri (E/EB) üretilemedi.' }))
              }}
            >
              İndir
            </button>
          </div>
        </Modal>
      )}

      {fy && fy.edefterEnabled && (
        <DataTable
          rows={periods}
          columns={periodColumns}
          getRowId={(p) => p.id}
          searchPlaceholder="Dönem ara..."
          storageKey="table_edefter_periods_v1"
          emptyMessage="Bu mali yıl için e-Defter dönemi yok."
          renderRowActions={(p) => (
            <button type="button" title="Dönem Detayı" onClick={() => setSelectedId(p.id)}>
              <Eye size={16} />
            </button>
          )}
        />
      )}

      {selected && (
        <Drawer title={`${MONTHS[selected.periodMonth - 1]} ${selected.periodYear} — e-Defter Dönemi`} onClose={() => setSelectedId(null)} width="960px">
          <div>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '0.5rem' }}>
                <h3 style={{ margin: 0 }}>
                  {MONTHS[selected.periodMonth - 1]} {selected.periodYear}{' '}
                  <span className={`status-badge ${badgeClass(selected.status)}`}>{STATUS_LABEL[selected.status] ?? selected.status}</span>
                </h3>
                <div style={{ display: 'flex', gap: '0.4rem', flexWrap: 'wrap' }}>
                  {!HARD_LOCKED_STATUSES.has(selected.status) && (
                    <button type="button" className="btn btn-secondary" disabled={busy} onClick={openPreview}
                      title="Numaralandırıp kilitlemeden önce hangi fişlerin hangi sırayla/numarayla dahil edileceğinin tahmini önizlemesi.">
                      <Eye size={14} /> Önizle
                    </button>
                  )}
                  {HARD_LOCKED_STATUSES.has(selected.status) && (
                    <button type="button" className="btn btn-secondary" disabled={busy} onClick={() => setCorrectionModalOpen(true)}>
                      <FilePlus2 size={14} /> Düzeltme Vakası Oluştur
                    </button>
                  )}
                  {selected.status === 'PRECHECK_PASSED' && (
                    <button
                      type="button"
                      className="btn btn-primary"
                      disabled={busy}
                      onClick={async () => {
                        const empty = selected.journalEntryCount === 0 ? '\n\nBu ayda hiç fiş yok; BOŞ bir ay kilitlenecek.' : ''
                        const ok = await confirmDialog(
                          `${MONTHS[selected.periodMonth - 1]} ${selected.periodYear} numaralandırılıp kilitlensin mi? Kilitlenen ayın fişleri artık değiştirilemez; düzeltme yalnızca Düzeltme Vakası ile yapılır.${empty}`,
                        )
                        if (ok) runAction('lock-and-number')
                      }}
                    >
                      Numaralandır ve Kilitle
                    </button>
                  )}
                  {action && (
                    <button type="button" className="btn btn-primary" disabled={busy} onClick={() => runAction(action.key)}>
                      {action.label}
                    </button>
                  )}
                </div>
              </div>

              <FlowStepBar status={selected.status} />
              {selected.journalEntryCount === 0 && !HARD_LOCKED_STATUSES.has(selected.status) && (
                <div className="status-badge-amber" style={{ padding: '0.5rem 0.8rem', borderRadius: 8, marginTop: '0.6rem', fontSize: '0.82rem' }}>
                  Bu ayda kesinleşmiş yevmiye fişi yok. Boş bir ayı kilitlemeden önce fişlerin gerçekten girilmemiş olduğundan emin olun.
                </div>
              )}

              <dl style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '0.4rem 1.5rem', marginTop: '0.75rem', fontSize: '0.85rem' }}>
                <Field label="Muhasebe Dönemi" value={statusLabel(selected.accountingPeriodStatus)} />
                <Field label="e-Defter Kilidi" value={statusLabel(selected.edefterLockStatus)} />
                <Field label="Fiş Sayısı" value={String(selected.journalEntryCount)} />
                <Field label="Borç / Alacak" value={`${money(selected.totalDebit)} / ${money(selected.totalCredit)}`} />
                <Field label="Müteselsil No" value={selected.startJournalNumber ? `${selected.startJournalNumber} – ${selected.endJournalNumber}` : '—'} />
                <Field
                  label="Yükleme Son Tarihi"
                  value={selected.submissionDeadline ? `${displayCellText(selected.submissionDeadline)}${isOverdue(selected) ? ' — SÜRESİ GEÇTİ' : ''}` : '—'}
                  danger={isOverdue(selected)}
                />
              </dl>

              {selected.status === 'GIB_APPROVED' && (
                <div className="status-badge-green" style={{ padding: '0.6rem 0.8rem', borderRadius: 8, marginTop: '0.5rem', fontSize: '0.82rem' }}>
                  <ShieldCheck size={14} style={{ verticalAlign: 'middle' }} />{' '}
                  <strong>GİB Onaylandı.</strong>{' '}
                  <span title="GİB tarafından berat dosyasının kabul edildiğini ifade eder. Muhasebe kayıtlarının içerik veya vergi yönünden incelendiği anlamına gelmez.">
                    <Info size={12} style={{ verticalAlign: 'middle' }} /> Bu, beratın KABUL edildiğini gösterir; kayıtların
                    içerik/vergi denetimi anlamına <em>gelmez</em>.
                  </span>
                </div>
              )}

              {/* ön kontrol bulguları */}
              {precheck.length > 0 && (
                <>
                  <h4 style={{ margin: '1rem 0 0.4rem' }}>Ön Kontrol Bulguları</h4>
                  <table className="items-table" style={{ fontSize: '0.8rem' }}>
                    <thead>
                      <tr><th>Konu</th><th>Referans</th><th>Seviye</th><th>Açıklama</th></tr>
                    </thead>
                    <tbody>
                      {precheck.slice(0, 40).map((r) => (
                        <tr key={r.id}>
                          <td>{CHECK_GROUP_LABEL[r.checkGroup] ?? r.checkGroup}</td>
                          <td style={{ color: 'var(--color-text-muted)' }}>{r.code}</td>
                          <td>
                            <span className={`status-badge ${r.severity === 'ERROR' ? 'status-badge-red' : r.severity === 'WARNING' ? 'status-badge-amber' : 'status-badge-gray'}`}>
                              {SEVERITY_LABEL[r.severity] ?? r.severity}
                            </span>
                          </td>
                          <td>{r.message}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </>
              )}

              {/* artifact'ler */}
              {artifacts.length > 0 && (
                <>
                  <h4 style={{ margin: '1rem 0 0.4rem' }}>XML / Berat Dosyaları</h4>
                  {artifacts.some((a) => a.artifactType.endsWith('_SIGNED')) && (
                    <button
                      type="button"
                      className="btn btn-primary btn-sm"
                      style={{ marginBottom: '0.5rem' }}
                      onClick={() => downloadFromApi(edefterApi.exportUrl(selectedId!), 'e-defter.zip').catch(() => showNotification({ type: 'error', title: 'İndirilemedi', message: 'İmzalı dosyalar indirilemedi.' }))}
                    >
                      İmzalı Dosyaları İndir (GİB yükleme zip)
                    </button>
                  )}
                  <table className="items-table" style={{ fontSize: '0.8rem' }}>
                    <thead>
                      <tr><th>Tür</th><th>Parça</th><th>Dosya</th><th>Boyut</th><th>SHA-256</th><th></th></tr>
                    </thead>
                    <tbody>
                      {artifacts.map((a) => (
                        <tr key={a.id}>
                          <td>{artifactTypeLabel(a.artifactType)}</td>
                          <td>{a.partNumber}</td>
                          <td>{a.fileName}</td>
                          <td>{(a.fileSize / 1024).toFixed(1)} KB</td>
                          <td title={a.sha256Hash} style={{ fontFamily: 'monospace' }}>{a.sha256Hash.slice(0, 12)}…</td>
                          <td>
                            <button
                              type="button"
                              className="btn btn-secondary btn-sm"
                              onClick={() =>
                                downloadFromApi(edefterApi.downloadUrl(a.id), a.fileName).catch(() =>
                                  showNotification({ type: 'error', title: 'Hata', message: 'Dosya indirilemedi' }),
                                )
                              }
                            >
                              İndir
                            </button>
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </>
              )}

              {/* iş geçmişi */}
              {jobs.length > 0 && (
                <>
                  <h4 style={{ margin: '1rem 0 0.4rem' }}>İşlem Geçmişi</h4>
                  <table className="items-table" style={{ fontSize: '0.78rem' }}>
                    <thead><tr><th>İşlem</th><th>Durum</th><th>Süre</th><th>Sonuç / Hata</th></tr></thead>
                    <tbody>
                      {jobs.slice(0, 15).map((j) => (
                        <tr key={j.jobId}>
                          <td>{jobOperationLabel(j.operation)}</td>
                          <td>
                            <span className={`status-badge ${jobStatusClass(j.status)}`}>{jobStatusLabel(j.status)}</span>
                          </td>
                          <td>{j.durationMs != null ? `${(j.durationMs / 1000).toFixed(1)} sn` : '—'}</td>
                          <td>{humanizeJobResult(j)}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </>
              )}

              {/* bkz. madde 1 - Düzeltme Vakaları (backend'de zaten vardı, önceden hiç UI'ı yoktu) */}
              {corrections.length > 0 && (
                <>
                  <h4 style={{ margin: '1rem 0 0.4rem' }}>Düzeltme Vakaları</h4>
                  <table className="items-table" style={{ fontSize: '0.8rem' }}>
                    <thead>
                      <tr><th>Tür</th><th>Gerekçe</th><th>Durum</th><th>Düzeltici Fiş</th><th></th></tr>
                    </thead>
                    <tbody>
                      {corrections.map((c) => (
                        <tr key={c.id}>
                          <td>{CORRECTION_TYPE_LABEL[c.correctionType] ?? c.correctionType}</td>
                          <td>{c.reason}</td>
                          <td><span className={`status-badge ${CORRECTION_STATUS_CLASS[c.status] ?? 'status-badge-gray'}`}>{CORRECTION_STATUS_LABEL[c.status] ?? c.status}</span></td>
                          <td>{c.correctiveJournalEntryId ?? (c.correctionType === 'REVERSAL' ? '(uygulanınca otomatik)' : '—')}</td>
                          <td>
                            {(c.status === 'DRAFT' || c.status === 'PENDING_APPROVAL') && (
                              <button type="button" className="btn btn-sm btn-secondary" disabled={busy} onClick={() => approveCorrection(c.id)}>Onayla</button>
                            )}
                            {c.status === 'APPROVED' && (
                              <button type="button" className="btn btn-sm btn-primary" disabled={busy} onClick={() => setApplyModalFor(c)}>Uygula</button>
                            )}
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </>
              )}
          </div>
        </Drawer>
      )}

      {previewOpen && (
        <Modal title={selected ? `${MONTHS[selected.periodMonth - 1]} ${selected.periodYear} — İçerik Önizlemesi` : 'Önizleme'} onClose={() => setPreviewOpen(false)}>
          <p className="form-hint" style={{ marginTop: 0 }}>
            Bu, <strong>tahmini</strong> bir önizlemedir - hiçbir şey kaydedilmez/kilitlenmez. Gerçek numaralandırmaya
            kadar arada yeni fiş eklenir/silinirse gösterilen numaralar değişebilir.
          </p>
          {previewLoading ? (
            <div>Yükleniyor…</div>
          ) : previewData && previewData.entries.length === 0 ? (
            <div style={{ color: 'var(--color-text-muted)' }}>Bu dönemde henüz onaylı (POSTED) fiş yok - boş dönem olarak numaralandırılabilir.</div>
          ) : previewData ? (
            <>
              <p style={{ fontWeight: 600 }}>Tahmini numara aralığı: {previewData.predictedStartNumber} – {previewData.predictedEndNumber} ({previewData.entries.length} fiş)</p>
              <div className="report-table-scroll" style={{ maxHeight: 360 }}>
                <table className="items-table" style={{ fontSize: '0.8rem' }}>
                  <thead><tr><th>Tahmini No</th><th>Fiş No</th><th>Tarih</th><th>Açıklama</th><th>Borç</th><th>Alacak</th></tr></thead>
                  <tbody>
                    {previewData.entries.map((e) => (
                      <tr key={e.id}>
                        <td>{e.predictedEdefterNumber}</td>
                        <td>{e.entryNumber}</td>
                        <td>{e.entryDate}</td>
                        <td>{e.description ?? '—'}</td>
                        <td>{money(e.debitTotal)}</td>
                        <td>{money(e.creditTotal)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </>
          ) : null}
        </Modal>
      )}

      {correctionModalOpen && selected && (
        <Modal title={`${MONTHS[selected.periodMonth - 1]} ${selected.periodYear} — Yeni Düzeltme Vakası`} onClose={() => setCorrectionModalOpen(false)}>
          <CorrectionCreateForm
            periodId={selected.id}
            onDone={() => { setCorrectionModalOpen(false); loadDetail() }}
            onError={(msg) => showNotification({ type: 'error', title: 'Hata', message: msg })}
          />
        </Modal>
      )}

      {applyModalFor && (
        <Modal title="Düzeltme Vakasını Uygula" onClose={() => setApplyModalFor(null)}>
          <CorrectionApplyForm
            correctionCase={applyModalFor}
            periods={periods}
            onDone={() => { setApplyModalFor(null); loadDetail() }}
            onError={(msg) => showNotification({ type: 'error', title: 'Hata', message: msg })}
          />
        </Modal>
      )}
    </div>
  )
}

/** bkz. madde 1 - `correctionType`'a göre `reason` her zaman zorunlu; `originalJournalEntryId`
 * yalnızca REVERSAL için gerçekten zorunludur (backend `apply` sırasında bunu ister) ama diğer
 * tiplerde de "hangi fişle ilgili" bağlamı faydalı olduğundan opsiyonel olarak sorulur. */
function CorrectionCreateForm({ periodId, onDone, onError }: { periodId: number; onDone: () => void; onError: (msg: string) => void }) {
  const [correctionType, setCorrectionType] = useState('ADJUSTMENT')
  const [originalJournalEntryId, setOriginalJournalEntryId] = useState('')
  const [reason, setReason] = useState('')
  const [saving, setSaving] = useState(false)

  const submit = async () => {
    if (!reason.trim()) {
      onError('Düzeltme gerekçesi zorunludur.')
      return
    }
    if (correctionType === 'REVERSAL' && !originalJournalEntryId.trim()) {
      onError('Ters Kayıt için orijinal yevmiye fişinin id\'si zorunludur.')
      return
    }
    setSaving(true)
    try {
      await edefterApi.createCorrection({
        originalPeriodId: periodId,
        originalJournalEntryId: originalJournalEntryId.trim() ? Number(originalJournalEntryId) : undefined,
        correctionType,
        reason: reason.trim(),
      })
      onDone()
    } catch (err: any) {
      onError(err.response?.data?.message ?? 'Düzeltme vakası oluşturulamadı.')
    } finally {
      setSaving(false)
    }
  }

  return (
    <div>
      <div className="form-grid-2">
        <label className="form-col-span-2">
          Düzeltme Türü
          <select value={correctionType} onChange={(e) => setCorrectionType(e.target.value)}>
            {Object.entries(CORRECTION_TYPE_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
          </select>
        </label>
        <label className="form-col-span-2">
          Orijinal Yevmiye Fişi ID {correctionType === 'REVERSAL' && <span style={{ color: 'var(--color-danger)' }}>*</span>}
          <input type="number" value={originalJournalEntryId} onChange={(e) => setOriginalJournalEntryId(e.target.value)}
            placeholder="Yevmiye Fiş Listesi'nden ilgili fişin id'si" />
        </label>
        <label className="form-col-span-2">
          Gerekçe <span style={{ color: 'var(--color-danger)' }}>*</span>
          <textarea rows={3} value={reason} onChange={(e) => setReason(e.target.value)} placeholder="Hatanın ne olduğu ve neden düzeltildiği..." />
        </label>
      </div>
      <div className="card-actions">
        <button type="button" className="btn btn-primary" onClick={submit} disabled={saving}>Oluştur (Taslak)</button>
      </div>
    </div>
  )
}

function CorrectionApplyForm({ correctionCase, periods, onDone, onError }: {
  correctionCase: EdefterCorrectionCase; periods: EdefterPeriod[]; onDone: () => void; onError: (msg: string) => void
}) {
  const isReversal = correctionCase.correctionType === 'REVERSAL'
  const isTechnical = correctionCase.correctionType === 'TECHNICAL_REGENERATION'
  const openPeriods = periods.filter((p) => !HARD_LOCKED_STATUSES.has(p.status))
  const [correctivePeriodId, setCorrectivePeriodId] = useState('')
  const [correctiveJournalEntryId, setCorrectiveJournalEntryId] = useState('')
  const [saving, setSaving] = useState(false)

  const submit = async () => {
    if (!isReversal && !isTechnical && !correctiveJournalEntryId.trim()) {
      onError('Bu düzeltme türü için düzeltici yevmiye fişinin id\'si zorunludur.')
      return
    }
    setSaving(true)
    try {
      await edefterApi.applyCorrection(correctionCase.id, {
        correctivePeriodId: correctivePeriodId.trim() ? Number(correctivePeriodId) : undefined,
        correctiveJournalEntryId: correctiveJournalEntryId.trim() ? Number(correctiveJournalEntryId) : undefined,
      })
      onDone()
    } catch (err: any) {
      onError(err.response?.data?.message ?? 'Düzeltme uygulanamadı.')
    } finally {
      setSaving(false)
    }
  }

  return (
    <div>
      <p className="form-hint" style={{ marginTop: 0 }}>
        {CORRECTION_TYPE_LABEL[correctionCase.correctionType] ?? correctionCase.correctionType} — {correctionCase.reason}
      </p>
      <div className="form-grid-2">
        <label className="form-col-span-2">
          Düzeltme Dönemi {!isReversal && '(boş bırakılırsa orijinalden sonraki ilk açık ay seçilir)'}
          <select value={correctivePeriodId} onChange={(e) => setCorrectivePeriodId(e.target.value)}>
            <option value="">(otomatik)</option>
            {openPeriods.map((p) => (
              <option key={p.id} value={p.id}>{MONTHS[p.periodMonth - 1]} {p.periodYear}</option>
            ))}
          </select>
        </label>
        {!isReversal && !isTechnical && (
          <label className="form-col-span-2">
            Düzeltici Yevmiye Fişi ID <span style={{ color: 'var(--color-danger)' }}>*</span>
            <input type="number" value={correctiveJournalEntryId} onChange={(e) => setCorrectiveJournalEntryId(e.target.value)}
              placeholder="Düzeltmeyi yapan (sizin önceden oluşturduğunuz) fişin id'si" />
          </label>
        )}
        {isReversal && (
          <p className="form-col-span-2 form-hint">Ters kayıt (orijinal satırların Borç/Alacak yer değiştirmiş hali) otomatik oluşturulacak.</p>
        )}
        {isTechnical && (
          <p className="form-col-span-2 form-hint">Bu vaka yalnızca kayıt amaçlıdır - gerçek yeniden üretim "XML / Berat Üret" akışından yapılır.</p>
        )}
      </div>
      <div className="card-actions">
        <button type="button" className="btn btn-primary" onClick={submit} disabled={saving}>Uygula</button>
      </div>
    </div>
  )
}

function Field({ label, value, danger }: { label: string; value: string; danger?: boolean }) {
  return (
    <div>
      <div style={{ fontSize: '0.7rem', color: 'var(--color-text-muted)', textTransform: 'uppercase', letterSpacing: '0.03em' }}>{label}</div>
      <div style={{ fontWeight: danger ? 700 : 500, color: danger ? 'var(--color-danger, #dc2626)' : undefined }}>{value}</div>
    </div>
  )
}

function money(n?: number) {
  return (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}
