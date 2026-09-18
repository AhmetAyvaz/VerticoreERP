package com.serp.engine.token;

import com.serp.engine.PostingContext;
import org.springframework.stereotype.Component;

/** {TARGET_ACCOUNT} -&gt; bkz. {@link SourceAccountTokenStrategy} AYNI mantık, hedef hesap için. */
@Component
public class TargetAccountTokenStrategy implements AccountTokenResolverStrategy {

    public static final String TOKEN = "{TARGET_ACCOUNT}";

    @Override
    public boolean supports(String accountCodeOrToken) {
        return TOKEN.equals(accountCodeOrToken);
    }

    @Override
    public String resolve(PostingContext context) {
        Object code = context.getField("target_account_code");
        if (code == null) {
            throw new IllegalStateException(AccountFieldGuidance.describe("target_account_code")
                    + " (teknik: " + TOKEN + " -> extraFields.target_account_code, olay: " + context.getEventType() + ")");
        }
        return code.toString();
    }
}
