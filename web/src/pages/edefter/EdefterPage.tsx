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
          showNotification({ type: 'error', title: 'İşlem Başarısız', message: `[${done.errorCode}] ${done.errorMessage}` })
        } else {
          showNotification({ type: 'success', title: 'İşlem Tamamlandı', message: done.progressJson ?? done.status })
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
        breadcrumb={['e-Dönüşüm Yönetimi', 'e-Defter']}
        title="e-Defter Yönetimi"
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
                          <td>{a.artifactType}</td>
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
                          <td>{j.operation}</td>
                          <td>{j.status}</td>
                          <td>{j.durationMs != null ? `${j.durationMs} ms` : '—'}</td>
                          <td>{j.errorCode ? `[${j.errorCode}] ${j.errorMessage}` : j.progressJson ?? '—'}</td>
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
