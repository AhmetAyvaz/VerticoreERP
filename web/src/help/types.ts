/**
 * Sayfa/bölüm yardım içeriği (her ekranın başlığındaki (i) düğmesinin açtığı panel).
 * İçerik `content/*.ts` modül dosyalarındadır; `registry.ts` rotaya göre bulur.
 *
 * Yazım ilkesi: bilgisayar bilmeyen biri okuyup ekranı rehbersiz kullanabilmeli. Her kayıt
 * (1) sayfanın ne olduğunu ve iş sürecindeki yerini, (2) nasıl kullanıldığını, (3) hangi
 * ekranlardan beslendiğini / hangilerini etkilediğini, (4) işlem yapınca stok, cari bakiye,
 * kasa, muhasebe gibi yerlerde ne arttığını/azaldığını, (5) bir örneği anlatır.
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
  /** Tablonun üstündeki açıklama cümlesi. */
  intro?: string
  headers: string[]
  rows: string[][]
}

export interface HelpLinkGroup {
  title: string
  items: { label: string; to?: string; note: string }[]
}

export interface HelpEntry {
  /** Yalnızca sayfa kayıtlarında: eşleşecek rota deseni (ör. `/sales/customers/:id/edit`). */
  route?: string
  /** Aynı içeriği paylaşan ek rotalar (ör. yeni/düzenle formu aynı rehberi kullanır). */
  alsoRoutes?: string[]
  /** Yalnızca bölüm kayıtlarında: `FormSectionCard helpKey` anahtarı. */
  key?: string
  title: string
  /** Bu ekran nedir, iş sürecinde nerede durur (her öğe ayrı paragraf). */
  summary: string | string[]
  whenToUse?: string[]
  /** Adım adım nasıl kullanılır. */
  steps?: string[]
  flow?: HelpFlow
  /** Butonlar ve tıklayınca ne olduğu. */
  buttons?: { name: string; effect: string }[]
  /** Alanlar / sütunlar ve anlamları. */
  fields?: { name: string; meaning: string }[]
  /** "İşlem yapınca nereler etkilenir? Ne artar, ne azalır?" gibi tablolar. */
  tables?: HelpTable[]
  /** Sayı içeren adım adım örnek senaryo. */
  example?: { title: string; steps: string[] }
  /** Bu ekranın davranışını değiştiren sistem ayarları (Kontrol Paneli'ndeki adlarıyla). */
  settings?: { name: string; where: string; effect: string }[]
  /** Bağlantılı ekranlar: buraya veri getirenler, buradan etkilenenler. */
  links?: HelpLinkGroup[]
  /** Sözlük: ekranda geçen terimler. */
  glossary?: { term: string; meaning: string }[]
  /** Dikkat edilecekler, geri alınamayan işlemler, sık hatalar. */
  warnings?: string[]
}
