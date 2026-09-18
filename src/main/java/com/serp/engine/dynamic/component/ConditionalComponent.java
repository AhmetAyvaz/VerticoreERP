package com.serp.engine.dynamic.component;

import com.serp.engine.PostingContext;
import com.serp.engine.ResolvedPostingLine;
import com.serp.engine.dynamic.PostingComponent;
import java.util.List;

/**
 * bkz. PROGRESS madde 241 - başka bir bileşeni SARIP, ek bir {@code extraFields} koşulu
 * (örn. {@code fx_result=GAIN}, {@code payment_type=CASH}) sağlanmadıkça hiç devreye
 * girmeyecek hale getiren dekoratör. Bu, "yapısal dallanma" (aynı olay tipi içinde, belge
 * özniteliğine göre HANGİ bileşenin geçerli olduğu - bkz. plan dosyası "yapısal iki istisna")
 * durumları için kullanılır; her yeni koşul için ayrı bir {@link PostingComponent} sınıfı
 * YAZILMAZ, mevcut bir bileşen bu dekoratörle sarılır.
 */
public final class ConditionalComponent implements PostingComponent {

    private final PostingComponent delegate;
    private final String fieldName;
    private final String requiredValue;

    public ConditionalComponent(PostingComponent delegate, String fieldName, String requiredValue) {
        this.delegate = delegate;
        this.fieldName = fieldName;
        this.requiredValue = requiredValue;
    }

    @Override
    public boolean appliesTo(PostingContext context) {
        Object value = context.getField(fieldName);
        return requiredValue.equals(String.valueOf(value)) && delegate.appliesTo(context);
    }

    @Override
    public List<ResolvedPostingLine> contribute(PostingContext context) {
        return delegate.contribute(context);
    }
}
