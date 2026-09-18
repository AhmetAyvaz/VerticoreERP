package com.serp.engine.dynamic;

import com.serp.domain.accounting.AmountBasis;
import com.serp.domain.accounting.PostingSide;
import com.serp.engine.ProductAccountRouter;
import com.serp.engine.amount.AmountBasisResolver;
import com.serp.engine.PostingContext;
import com.serp.engine.dynamic.component.ConditionalComponent;
import com.serp.engine.dynamic.component.ExtraFieldAccountComponent;
import com.serp.engine.dynamic.component.FixedAccountComponent;
import com.serp.engine.dynamic.component.GuardedComponent;
import com.serp.engine.dynamic.component.PreResolvedLinesComponent;
import com.serp.engine.dynamic.component.ProductSubAccountComponent;
import java.util.function.Predicate;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 241 - {@link PostingComponent} örneklerini üreten tek fabrika. Blueprint
 * kayıt defterleri (bkz. {@link PostingBlueprintRegistry}) bir olayın satırlarını bu fabrikanın
 * metodlarını zincirleyerek tanımlar - Spring bean'lerini (router/resolver) burada bir kez
 * enjekte edip her çağrıda yeni, parametreli bir bileşen örneği döner (aynı `ConditionEvaluator`/
 * `AmountBasisResolver`'ın Strategy deseniyle TUTARLI, farkı: bileşenler singleton DEĞİL, blueprint
 * başına PARAMETRELİ örneklenir).
 */
@Component
public class PostingComponentFactory {

    private final AmountBasisResolver amountBasisResolver;
    private final ProductAccountRouter productAccountRouter;

    public PostingComponentFactory(AmountBasisResolver amountBasisResolver, ProductAccountRouter productAccountRouter) {
        this.amountBasisResolver = amountBasisResolver;
        this.productAccountRouter = productAccountRouter;
    }

    /** bkz. FixedAccountComponent - literal TDHP kodlu satır (ör. 689.05, 679.02, 500.01). */
    public PostingComponent fixedAccount(String accountCode, PostingSide side, AmountBasis basis) {
        return new FixedAccountComponent(accountCode, side, basis, amountBasisResolver);
    }

    /** bkz. ExtraFieldAccountComponent - çağıran servisin ÖNCEDEN çözüp extraFields'e yazdığı
     * hesap kodu (ör. {@code party_account_code}, {@code selected_account_code}). */
    public PostingComponent extraFieldAccount(String accountFieldName, PostingSide side, AmountBasis basis) {
        return new ExtraFieldAccountComponent(accountFieldName, side, basis, amountBasisResolver);
    }

    /** bkz. ConditionalComponent - bir bileşeni ek bir extraField koşuluyla (ör. fx_result=GAIN)
     * sarar; aynı olay tipi içindeki yapısal dallanmalar için. */
    public PostingComponent when(String fieldName, String requiredValue, PostingComponent delegate) {
        return new ConditionalComponent(delegate, fieldName, requiredValue);
    }

    /** bkz. ProductSubAccountComponent - ürün/kategori override'lı TDHP tabanı (600/621/153). */
    public PostingComponent productSubAccount(String tdhpBase, PostingSide side, AmountBasis basis) {
        return new ProductSubAccountComponent(tdhpBase, side, basis, amountBasisResolver, productAccountRouter);
    }

    /** bkz. PreResolvedLinesComponent - "hesaba göre merge" desenli (Amortisman/Kıdem-İhbar)
     * çağıranın ÖNCEDEN birleştirdiği satırları taşır. */
    public PostingComponent preResolvedLines() {
        return new PreResolvedLinesComponent();
    }

    /** bkz. GuardedComponent - serbest bir koşulla (extraField eşitliğiyle sınırlı olmayan) sarar. */
    public PostingComponent guardedBy(Predicate<PostingContext> guard, PostingComponent delegate) {
        return new GuardedComponent(delegate, guard);
    }
}
