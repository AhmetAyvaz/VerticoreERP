package com.serp.engine.token;

import com.serp.engine.PostingContext;
import org.springframework.stereotype.Component;

/** {SOURCE_ACCOUNT} -&gt; kaynak belgenin `extraFields.source_account_code`sine çözümlenir
 * (bkz. "KASA/BANKA İÇ TRANSFER (VİRMAN)..." master promptu bölüm 4 - {@code
 * InternalTransferService} işlem anında kullanıcının SEÇTİĞİ Çıkış Hesabı'nın gerçek TDHP
 * kodunu buraya yazar; {@link DefaultCashAccountTokenStrategy}'nin AKSİNE şirket-çapında
 * SABİT bir varsayılan DEĞİL, İŞLEME ÖZGÜ bir hesaptır). */
@Component
public class SourceAccountTokenStrategy implements AccountTokenResolverStrategy {

    public static final String TOKEN = "{SOURCE_ACCOUNT}";

    @Override
    public boolean supports(String accountCodeOrToken) {
        return TOKEN.equals(accountCodeOrToken);
    }

    @Override
    public String resolve(PostingContext context) {
        Object code = context.getField("source_account_code");
        if (code == null) {
            throw new IllegalStateException(AccountFieldGuidance.describe("source_account_code")
                    + " (teknik: " + TOKEN + " -> extraFields.source_account_code, olay: " + context.getEventType() + ")");
        }
        return code.toString();
    }
}
