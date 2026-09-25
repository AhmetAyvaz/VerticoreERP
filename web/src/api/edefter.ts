import { apiClient } from './client'

/** bkz. PROGRESS madde 127 FAZ 10 - e-Defter Management Engine istemci sarmalayıcısı. */

export interface EdefterPeriod {
  id: number
  fiscalYearId: number
  periodYear: number
  periodMonth: number
  startDate: string
  endDate: string
  status: string
  accountingPeriodStatus: string
  edefterLockStatus: string
  startJournalNumber?: number
  endJournalNumber?: number
  journalEntryCount: number
  totalDebit: number
  totalCredit: number
  submissionDeadline?: string
  deadlineRuleVersion?: string
  technicalRuleVersion?: string
  lockedAt?: string
}

export interface EdefterJob {
  jobId: string
  periodId?: number
  operation: string
  status: string
  correlationId?: string
  createdAt?: string
  startedAt?: string
  finishedAt?: string
  durationMs?: number
  errorCode?: string
  errorMessage?: string
  progressJson?: string
}

export interface EdefterPrecheckResult {
  id: number
  runId: number
  checkGroup: string
  code: string
  severity: string
  entityType?: string
  entityId?: number
  message: string
  createdAt?: string
}

export interface EdefterArtifact {
  id: number
  artifactType: string
  bookType?: string
  partNumber: number
  fileName: string
  fileSize: number
  sha256Hash: string
  generatorVersion?: string
  technicalVersion?: string
  generationRunId?: number
  immutable: boolean
  createdAt?: string
}

export interface EdefterCorrectionCase {
  id: number
  originalPeriodId: number
  originalJournalEntryId?: number
  correctionType: string
  reason: string
  correctivePeriodId?: number
  correctiveJournalEntryId?: number
  status: string
  approvedBy?: number
}

/** bkz. "kilitlemeden önce içerik önizlemesi" (mali müşavir incelemesi madde 5) -
 * `EdefterNumberingEngine.preview` salt-okunur tahmini, HİÇBİR ŞEY YAZMAZ/KİLİTLEMEZ. */
export interface EdefterPreviewEntry {
  id: number
  entryNumber: string
  entryDate: string
  description?: string
  debitTotal: number
  creditTotal: number
  predictedEdefterNumber: number
}
export interface EdefterPreviewResult {
  predictedStartNumber: number
  predictedEndNumber: number
  entries: EdefterPreviewEntry[]
}

/** bkz. "kanunen bir şey değiştiğinde manuel değiştirme" (mali müşavir incelemesi madde 6). */
export interface EdefterRuleVersion {
  id: number
  companyId?: number | null
  ruleCode: string
  version: string
  effectiveFrom: string
  effectiveTo?: string | null
  valueJson: string
  sourceReference: string
  isActive: boolean
  createdAt?: string
}

const BASE = '/api/v1/edefter'

export const edefterApi = {
  periods: (fiscalYearId: number) =>
    apiClient.get<EdefterPeriod[]>(`${BASE}/fiscal-years/${fiscalYearId}/periods`).then((r) => r.data),
  period: (periodId: number) =>
    apiClient.get<EdefterPeriod>(`${BASE}/periods/${periodId}`).then((r) => r.data),
  enable: (fiscalYearId: number, body: { uploadPreference: string; signatureMethod?: string; edefterStartDate?: string }) =>
    apiClient.post<EdefterPeriod[]>(`${BASE}/fiscal-years/${fiscalYearId}/enable`, body).then((r) => r.data),
  changePreference: (fiscalYearId: number, uploadPreference: string, effectiveDate?: string) =>
    apiClient.put(`${BASE}/fiscal-years/${fiscalYearId}/upload-preference`, { uploadPreference, effectiveDate }).then((r) => r.data),
  preferenceChangeAllowed: (fiscalYearId: number) =>
    apiClient.get<{ allowed: boolean }>(`${BASE}/fiscal-years/${fiscalYearId}/preference-change-allowed`).then((r) => r.data.allowed),
  recompute: (periodId: number) =>
    apiClient.post<EdefterPeriod>(`${BASE}/periods/${periodId}/recompute`).then((r) => r.data),

  preCheck: (periodId: number) => enqueue(`${BASE}/periods/${periodId}/pre-check`),
  preCheckResults: (periodId: number, runId?: number) =>
    apiClient
      .get<EdefterPrecheckResult[]>(`${BASE}/periods/${periodId}/pre-check-results`, { params: runId ? { runId } : {} })
      .then((r) => r.data),
  lockAndNumber: (periodId: number) => enqueue(`${BASE}/periods/${periodId}/lock-and-number`),
  generate: (periodId: number) => enqueue(`${BASE}/periods/${periodId}/generate`),
  sign: (periodId: number) => enqueue(`${BASE}/periods/${periodId}/sign`),
  submit: (periodId: number) => enqueue(`${BASE}/periods/${periodId}/submit`),
  submissionStatus: (periodId: number) => enqueue(`${BASE}/periods/${periodId}/submission-status`, 'get'),
  archive: (periodId: number) => enqueue(`${BASE}/periods/${periodId}/archive`),
  verifyArchive: (periodId: number) =>
    apiClient.post<{ checked: number; ok: number; mismatch: number; missing: number }>(
      `${BASE}/periods/${periodId}/verify-archive`,
    ).then((r) => r.data),

  artifacts: (periodId: number) =>
    apiClient.get<EdefterArtifact[]>(`${BASE}/periods/${periodId}/artifacts`).then((r) => r.data),
  downloadUrl: (artifactId: number) => `${BASE}/artifacts/${artifactId}/download`,
  exportUrl: (periodId: number) => `${BASE}/periods/${periodId}/export`,
  inventoryExportUrl: (date: string) => `${BASE}/inventory/export?date=${date}`,

  job: (jobId: string) => apiClient.get<EdefterJob>(`${BASE}/jobs/${jobId}`).then((r) => r.data),
  jobsForPeriod: (periodId: number) =>
    apiClient.get<EdefterJob[]>(`${BASE}/jobs`, { params: { periodId } }).then((r) => r.data),

  corrections: () => apiClient.get<EdefterCorrectionCase[]>(`${BASE}/corrections`).then((r) => r.data),
  createCorrection: (body: { originalPeriodId: number; originalJournalEntryId?: number; correctionType: string; reason: string }) =>
    apiClient.post<EdefterCorrectionCase>(`${BASE}/corrections`, body).then((r) => r.data),
  approveCorrection: (id: number) =>
    apiClient.post<EdefterCorrectionCase>(`${BASE}/corrections/${id}/approve`).then((r) => r.data),
  applyCorrection: (id: number, body: { correctivePeriodId?: number; correctiveJournalEntryId?: number }) =>
    apiClient.post<EdefterCorrectionCase>(`${BASE}/corrections/${id}/apply`, body).then((r) => r.data),

  preview: (periodId: number) => apiClient.get<EdefterPreviewResult>(`${BASE}/periods/${periodId}/preview`).then((r) => r.data),

  ruleVersions: () => apiClient.get<EdefterRuleVersion[]>(`${BASE}/rule-versions`).then((r) => r.data),
  createRuleVersion: (body: {
    global: boolean
    ruleCode: string
    version: string
    effectiveFrom: string
    effectiveTo?: string
    valueJson: string
    sourceReference: string
  }) => apiClient.post<EdefterRuleVersion>(`${BASE}/rule-versions`, body).then((r) => r.data),
  deactivateRuleVersion: (id: number) =>
    apiClient.put<EdefterRuleVersion>(`${BASE}/rule-versions/${id}/deactivate`).then((r) => r.data),
}

async function enqueue(url: string, method: 'post' | 'get' = 'post'): Promise<{ jobId?: string; status?: string }> {
  const res = method === 'get' ? await apiClient.get(url) : await apiClient.post(url)
  return res.data as { jobId?: string; status?: string }
}

/** Bir job'u SUCCEEDED/FAILED olana kadar poll eder (basit; UI'da spinner + bu). */
export async function pollJob(jobId: string, onTick?: (j: EdefterJob) => void, intervalMs = 1200, timeoutMs = 120000): Promise<EdefterJob> {
  const deadline = Date.now() + timeoutMs
  for (;;) {
    const j = await edefterApi.job(jobId)
    onTick?.(j)
    if (j.status === 'SUCCEEDED' || j.status === 'FAILED' || j.status === 'CANCELLED') return j
    if (Date.now() > deadline) return j
    await new Promise((r) => setTimeout(r, intervalMs))
  }
}
