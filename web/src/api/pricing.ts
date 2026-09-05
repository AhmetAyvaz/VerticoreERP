import { apiClient } from './client'
import type { PricingLineInput, PricingLineResult } from './types'

/**
 * bkz. PROGRESS madde 126 FAZ 5 (spec §2/§9) - Fiyatlandırma Motoru istemci sarmalayıcısı.
 *
 * <p>RULE-001: fiyat hesabının TEK NİHAİ OTORİTESİ backend {@code PricingEngine}'dir; bu
 * fonksiyon yalnızca sonucu taşır. Belge formu, dönen {@code netUnitPrice}'ı satırın birim
 * fiyatına yazar ve {@code pricingSnapshot} + kaynak alanlarını kayıt payload'ına ekler.
 */
export async function calculatePricingBatch(lines: PricingLineInput[]): Promise<PricingLineResult[]> {
  if (lines.length === 0) return []
  const { data } = await apiClient.post<{ lines: PricingLineResult[] }>(
    '/api/v1/pricing/calculate-batch',
    { lines },
  )
  return data.lines ?? []
}

/** LineResult'tan InvoiceItemDto'ya taşınan snapshot alanları (spec §5). */
export function pricingSnapshotFields(r: PricingLineResult) {
  return {
    baseUnitPrice: r.baseUnitPrice,
    netUnitPrice: r.netUnitPrice,
    pricingCurrency: r.currency,
    exchangeRate: r.exchangeRate,
    priceSourceType: r.priceSourceType,
    priceSourceId: r.priceSourceId,
    priceRuleId: r.priceRuleId,
    agreementId: r.agreementId,
    agreementVersion: r.agreementVersion,
    pricingSnapshot: r.pricingSnapshot,
    // bkz. PROGRESS madde 143 - Kampanya (additive).
    appliedCampaignId: r.appliedCampaignId,
  }
}
