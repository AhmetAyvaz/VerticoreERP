package com.serp.support;

import com.serp.engine.AccountingStrictnessPolicy;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

/**
 * Muhasebe Hesap Tanımları: üretimde ürün hesap bağlantısı yoksa belge onayı engellenir. Eski test
 * paketi ise bağlantısız ürün fixture'ları üretir; bu yüzden testlerde (varsayılan olarak) eski
 * formül-fallback'i açan bu bileşen kullanılır. Engelleme davranışını doğrulayan testler
 * {@code serp.test.strict-accounting=true} ile GERÇEK politikayı devreye alır.
 */
@Configuration
@ConditionalOnProperty(name = "serp.test.strict-accounting", havingValue = "false", matchIfMissing = true)
public class LenientAccountingStrictnessTestConfig {

    @Bean
    @Primary
    public AccountingStrictnessPolicy lenientAccountingStrictnessPolicy() {
        return new AccountingStrictnessPolicy() {
            @Override
            public boolean allowPartyAccountFallback() {
                return true;
            }

            @Override
            public boolean allowVatAccountFormulaFallback() {
                return true;
            }

            @Override
            public boolean allowProductAccountFormulaFallback() {
                return true;
            }
        };
    }
}
