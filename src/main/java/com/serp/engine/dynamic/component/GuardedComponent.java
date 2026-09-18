package com.serp.engine.dynamic.component;

import com.serp.engine.PostingContext;
import com.serp.engine.ResolvedPostingLine;
import com.serp.engine.dynamic.PostingComponent;
import java.util.List;
import java.util.function.Predicate;

/**
 * bkz. PROGRESS madde 241 - {@link ConditionalComponent}'in genelleştirilmiş hali: bir bileşeni
 * SERBEST bir {@link Predicate} ile sarar (extraField eşitliğiyle sınırlı değil). Örn. Kıdem/
 * İhbar Tazminatı'nın "eşleştirme yoksa sabit 3 hesaba düş" (bkz. madde 238/239'un
 * {@code hasAnyMapping} opt-in deseni) mantığı - {@code preResolvedLines boşsa} guard'ı.
 */
public final class GuardedComponent implements PostingComponent {

    private final PostingComponent delegate;
    private final Predicate<PostingContext> guard;

    public GuardedComponent(PostingComponent delegate, Predicate<PostingContext> guard) {
        this.delegate = delegate;
        this.guard = guard;
    }

    @Override
    public boolean appliesTo(PostingContext context) {
        return guard.test(context) && delegate.appliesTo(context);
    }

    @Override
    public List<ResolvedPostingLine> contribute(PostingContext context) {
        return delegate.contribute(context);
    }
}
