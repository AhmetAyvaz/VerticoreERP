package com.serp.engine.dynamic.component;

import com.serp.engine.PostingContext;
import com.serp.engine.ResolvedPostingLine;
import com.serp.engine.dynamic.PostingComponent;
import java.util.List;

/**
 * bkz. PROGRESS madde 241 / {@link PostingContext#getPreResolvedLines()} yorumu - "hesaba göre
 * merge" deseninin (madde 239, Amortisman/Kıdem-İhbar) tek satırlık motor karşılığı: çağıranın
 * ZATEN hesap bazında birleştirdiği satırları olduğu gibi aktarır, yeni bir hesap/tutar mantığı
 * YAZMAZ.
 */
public final class PreResolvedLinesComponent implements PostingComponent {

    @Override
    public boolean appliesTo(PostingContext context) {
        return context.getPreResolvedLines() != null && !context.getPreResolvedLines().isEmpty();
    }

    @Override
    public List<ResolvedPostingLine> contribute(PostingContext context) {
        return context.getPreResolvedLines();
    }
}
