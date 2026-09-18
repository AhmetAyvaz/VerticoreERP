package com.serp.engine.token;

import com.serp.engine.PostingContext;

/**
 * bkz. {@link SourceAccountTokenStrategy} ile AYNI desen (PROGRESS madde 114 bölüm 4) -
 * işleme özgü (şirket-çapında sabit DEĞİL) bir TDHP hesap kodunu PostingContext'in
 * {@code extraFields} haritasından çözer. PaymentController/BalanceOffsetController
 * kullanıcının SEÇTİĞİ Kasa/Banka/POS kartının (ve o kartın komisyon/masraf kod alanlarının)
 * gerçek {@code account_code}'unu buraya yazar.
 */
abstract class ExtraFieldAccountTokenSupport implements AccountTokenResolverStrategy {

    protected abstract String token();

    protected abstract String fieldName();

    @Override
    public boolean supports(String accountCodeOrToken) {
        return token().equals(accountCodeOrToken);
    }

    @Override
    public String resolve(PostingContext context) {
        Object code = context.getField(fieldName());
        if (code == null || code.toString().isBlank()) {
            throw new IllegalStateException(AccountFieldGuidance.describe(fieldName())
                    + " (teknik: " + token() + " -> extraFields." + fieldName()
                    + ", olay: " + context.getEventType() + ")");
        }
        return code.toString();
    }
}
