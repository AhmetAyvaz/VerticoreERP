package com.serp.engine;

import org.springframework.stereotype.Component;

/**
 * Muhasebe Hesap Tanımları (bkz. docs/muhasebe-hesap-tanimlari-tasarim.md) - hesap tanımsızsa yevmiye
 * motorunun kod içi formüle/varsayılana SESSİZCE düşüp düşmeyeceğinin TEK karar noktası. Üretimde HİÇBİR
 * varsayılan yoktur: tanım eksikse belge onayı engellenir. Yalnızca eski test paketinin (bağlantısız ürün
 * üreten yüzlerce fixture) çalışabilmesi için testlerde bu bileşen geçersiz kılınır; engelleme davranışı
 * ayrı testlerle (gerçek politika ile) doğrulanır.
 */
@Component
public class AccountingStrictnessPolicy {

    /** true → ürün/kategori bağlantısı yokken KDV-oranı formülüne düşülür (üretimde HER ZAMAN false). */
    public boolean allowProductAccountFormulaFallback() {
        return false;
    }
}
