import { BookLock, Info, RefreshCw, ShieldCheck } from 'lucide-react'
import { useCallback, useEffect, useMemo, useState } from 'react'
import { apiClient } from '../../api/client'
import type { FiscalYear } from '../../api/types'
import {
  edefterApi,
  pollJob,
  type EdefterArtifact,
  type EdefterJob,
  type EdefterPeriod,
  type EdefterPrecheckResult,
} from '../../api/edefter'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { downloadFromApi } from '../../utils/downloadBlob'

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
  const [fyId, setFyId] = useState<number | ''>('')
  const [periods, setPeriods] = useState<EdefterPeriod[]>([])
  const [selectedId, setSelectedId] = useState<number | null>(null)
  const [busy, setBusy] = useState(false)
  const [precheck, setPrecheck] = useState<EdefterPrecheckResult[]>([])
  const [artifacts, setArtifacts] = useState<EdefterArtifact[]>([])
  const [jobs, setJobs] = useState<EdefterJob[]>([])

  const fy = useMemo(() => fiscalYears.find((f) => f.id === fyId), [fiscalYears, fyId])
  const selected = useMemo(() => periods.find((p) => p.id === selectedId) ?? null, [periods, selectedId])

  useEffect(() => {
    apiClient.get<FiscalYear[]>('/api/accounting/fiscal-years').then((res) => {
      setFiscalYears(res.data)
      if (res.data.length && fyId === '') setFyId(res.data[0].id!)
    })
  }, [fyId])

  const loadPeriods = useCallback(() => {
    if (!fyId) return
    edefterApi.periods(fyId).then((p) => {
      setPeriods(p)
      if (p.length && selectedId == null) setSelectedId(p[0].id)
    })
  }, [fyId, selectedId])
  useEffect(loadPeriods, [loadPeriods])

  const loadDetail = useCallback(() => {
    if (!selectedId) return
    edefterApi.preCheckResults(selectedId).then(setPrecheck).catch(() => setPrecheck([]))
    edefterApi.artifacts(selectedId).then(setArtifacts).catch(() => setArtifacts([]))
    edefterApi.jobsForPeriod(selectedId).then(setJobs).catch(() => setJobs([]))
  }, [selectedId])
  useEffect(loadDetail, [loadDetail])

  const enable = async () => {
    if (!fyId) return
    setBusy(true)
    try {
      await edefterApi.enable(fyId, { uploadPreference: 'MONTHLY', signatureMethod: 'INTEGRATOR' })
      showNotification({ type: 'success', title: 'e-Defter Etkinleştirildi', message: '12 aylık dönem oluşturuldu.' })
      loadPeriods()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Hata', message: err.response?.data?.message ?? 'Etkinleştirilemedi' })
    } finally {
      setBusy(false)
    }
  }

  const runAction = async (key: string) => {
    if (!selectedId) return
    setBusy(true)
    try {
      const fn: Record<string, () => Promise<{ jobId?: string }>> = {
        'pre-check': () => edefterApi.preCheck(selectedId),
        'lock-and-number': () => edefterApi.lockAndNumber(selectedId),
        generate: () => edefterApi.generate(selectedId),
        sign: () => edefterApi.sign(selectedId),
        submit: () => edefterApi.submit(selectedId),
        'submission-status': () => edefterApi.submissionStatus(selectedId),
        archive: () => edefterApi.archive(selectedId),
      }
      const { jobId } = await fn[key]()
      if (jobId) {
        const done = await pollJob(jobId)
        if (done.status === 'FAILED') {
          showNotification({ type: 'error', title: 'İşlem Başarısız', message: humanizeErrorCode(done.errorCode, done.errorMessage) })
        } else {
          showNotification({ type: 'success', title: 'İşlem Tamamlandı', message: humanizeJobResult(done) })
        }
      }
      loadPeriods()
      loadDetail()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Hata', message: err.response?.data?.message ?? err.response?.data?.code ?? 'İşlem başarısız' })
    } finally {
      setBusy(false)
    }
  }

  const action = selected ? nextAction(selected.status) : null

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe', 'İşlemler', 'e-Defter Listesi']}
        title="e-Defter Listesi"
        badge={{ icon: BookLock, text: fy ? `Mali Yıl ${fy.year ?? ''}` : '' }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <select value={fyId} onChange={(e) => { setFyId(Number(e.target.value)); setSelectedId(null) }}>
              {fiscalYears.map((f) => (
                <option key={f.id} value={f.id}>
                  {f.year ?? f.startDate?.slice(0, 4)} {f.edefterEnabled ? '• e-Defter aktif' : ''}
                </option>
              ))}
            </select>
            <button type="button" className="btn btn-secondary" onClick={() => { loadPeriods(); loadDetail() }}>
              <RefreshCw size={14} /> Yenile
            </button>
          </div>
        }
      />

      {fy && !fy.edefterEnabled && (
        <div className="card" style={{ borderLeft: '4px solid var(--color-primary, #4f46e5)' }}>
          <p style={{ margin: 0 }}>
            Bu mali yıl için e-Defter henüz etkinleştirilmedi. Etkinleştirildiğinde <strong>12 aylık</strong> e-Defter
            dönemi oluşturulur (yükleme tercihi: aylık).
          </p>
          <div className="card-actions">
            <button type="button" className="btn btn-primary" onClick={enable} disabled={busy}>
              e-Defter'i Etkinleştir
            </button>
          </div>
        </div>
      )}

      {fy && fy.edefterEnabled && (
        <div style={{ display: 'grid', gridTemplateColumns: 'minmax(280px, 360px) 1fr', gap: '1rem', marginTop: '1rem' }}>
          {/* dönem kartları */}
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '0.5rem', alignContent: 'start' }}>
            {periods.map((p) => (
              <button
                key={p.id}
                type="button"
                onClick={() => setSelectedId(p.id)}
                className="card"
                style={{
                  textAlign: 'left',
                  padding: '0.65rem',
                  cursor: 'pointer',
                  border: p.id === selectedId ? '2px solid var(--color-primary, #4f46e5)' : '1px solid var(--color-border)',
                }}
              >
                <div style={{ fontWeight: 700, fontSize: '0.85rem' }}>{MONTHS[p.periodMonth - 1]}</div>
                <span className={`status-badge ${badgeClass(p.status)}`} style={{ marginTop: '0.25rem', display: 'inline-block' }}>
                  {STATUS_LABEL[p.status] ?? p.status}
                </span>
                <div style={{ fontSize: '0.72rem', color: 'var(--color-text-muted)', marginTop: '0.3rem' }}>
                  {p.journalEntryCount} fiş
                  {p.startJournalNumber ? ` · No ${p.startJournalNumber}-${p.endJournalNumber}` : ''}
                  {p.submissionDeadline ? ` · Son: ${p.submissionDeadline}` : ''}
                </div>
              </button>
            ))}
          </div>

          {/* seçili dönem detayı */}
          {selected && (
            <div className="card">
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '0.5rem' }}>
                <h3 style={{ margin: 0 }}>
                  {MONTHS[selected.periodMonth - 1]} {selected.periodYear}{' '}
                  <span className={`status-badge ${badgeClass(selected.status)}`}>{STATUS_LABEL[selected.status] ?? selected.status}</span>
                </h3>
                <div style={{ display: 'flex', gap: '0.4rem' }}>
                  {selected.status === 'PRECHECK_PASSED' && (
                    <button type="button" className="btn btn-primary" disabled={busy} onClick={() => runAction('lock-and-number')}>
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

              <dl style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '0.4rem 1.5rem', marginTop: '0.75rem', fontSize: '0.85rem' }}>
                <Field label="Muhasebe Dönemi" value={selected.accountingPeriodStatus} />
                <Field label="e-Defter Kilidi" value={selected.edefterLockStatus} />
                <Field label="Fiş Sayısı" value={String(selected.journalEntryCount)} />
                <Field label="Borç / Alacak" value={`${money(selected.totalDebit)} / ${money(selected.totalCredit)}`} />
                <Field label="Müteselsil No" value={selected.startJournalNumber ? `${selected.startJournalNumber} – ${selected.endJournalNumber}` : '—'} />
                <Field label="Yükleme Son Tarihi" value={selected.submissionDeadline ?? '—'} />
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
                      <tr><th>Grup</th><th>Kod</th><th>Seviye</th><th>Mesaj</th></tr>
                    </thead>
                    <tbody>
                      {precheck.slice(0, 40).map((r) => (
                        <tr key={r.id}>
                          <td>{r.checkGroup}</td>
                          <td>{r.code}</td>
                          <td>
                            <span className={`status-badge ${r.severity === 'ERROR' ? 'status-badge-red' : r.severity === 'WARNING' ? 'status-badge-amber' : 'status-badge-gray'}`}>
                              {r.severity}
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
            </div>
          )}
        </div>
      )}
    </div>
  )
}

function Field({ label, value }: { label: string; value: string }) {
  return (
    <div>
      <div style={{ fontSize: '0.7rem', color: 'var(--color-text-muted)', textTransform: 'uppercase', letterSpacing: '0.03em' }}>{label}</div>
      <div style={{ fontWeight: 500 }}>{value}</div>
    </div>
  )
}

function money(n?: number) {
  return (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}
