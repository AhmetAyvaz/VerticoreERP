/**
 * Sayfa/bölüm yardım içeriği (her ekranın başlığındaki (i) düğmesinin açtığı panel).
 * İçerik `content/*.ts` modül dosyalarındadır; `registry.ts` rotaya göre bulur.
 */
export interface HelpFlowStep {
  label: string
  /** Kutunun altındaki kısa açıklama. */
  note?: string
  tone?: 'ok' | 'warn' | 'end'
  /** Aynı adımdan çıkan alternatif sonuçlar (ör. Kabul / Red). */
  alt?: HelpFlowStep[]
}

export interface HelpFlow {
  title?: string
  steps: HelpFlowStep[]
}

export interface HelpTable {
  title?: string
  headers: string[]
  rows: string[][]
}

export interface HelpEntry {
  /** Yalnızca sayfa kayıtlarında: eşleşecek rota deseni (ör. `/sales/customers/:id/edit`). */
  route?: string
  /** Yalnızca bölüm kayıtlarında: `FormSectionCard helpKey` anahtarı. */
  key?: string
  title: string
  /** Bu ekran ne işe yarar (1-3 cümle, sade dil). */
  summary: string
  whenToUse?: string[]
  /** Adım adım nasıl kullanılır. */
  steps?: string[]
  /** Butonlar ve tıklayınca ne olduğu. */
  buttons?: { name: string; effect: string }[]
  /** Alanlar / sütunlar ve anlamları. */
  fields?: { name: string; meaning: string }[]
  flow?: HelpFlow
  tables?: HelpTable[]
  /** Dikkat edilecekler, geri alınamayan işlemler, sık hatalar. */
  warnings?: string[]
  related?: { label: string; to: string }[]
}
