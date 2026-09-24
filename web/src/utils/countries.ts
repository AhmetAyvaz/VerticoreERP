/** Ülke değerleri (kayıtlı veri) ASCII yazımla saklanır; ekranda Türkçe karakterli gösterilir. */
const LABELS: Record<string, string> = {
  Turkiye: 'Türkiye',
  Ingiltere: 'İngiltere',
  Italya: 'İtalya',
  Ispanya: 'İspanya',
  Cin: 'Çin',
  Diger: 'Diğer',
}
export const countryLabel = (value: string): string => LABELS[value] ?? value
