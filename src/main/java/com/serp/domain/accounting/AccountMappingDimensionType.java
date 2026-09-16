package com.serp.domain.accounting;

/**
 * bkz. "Hesap Eşleştirme Kuralları" Faz 1 - {@link AccountMappingRule} kaydının hangi boyuta
 * (kimin/neyin) özel bir hesap kodu tanımladığını belirtir. Faz 1 yalnızca CARI ve CARI_GRUBU
 * değerlerini kullanır; Faz 2'de Ürün Kategorisi/Tipi ve Özel Vergi Tanımı gibi yeni değerler
 * eklenebilir - kolon zaten bir enum/string olduğundan şema değişikliği gerekmez.
 */
public enum AccountMappingDimensionType {
    CARI,
    CARI_GRUBU
}
