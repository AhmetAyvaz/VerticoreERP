package com.serp.engine;

import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.common.DocumentSource;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import lombok.Builder;
import lombok.Getter;

/**
 * Bir posting_rules degerlendirmesi icin gereken belge verilerini tasir.
 * condition_json icindeki "field" degerleri once bilinen alanlara (source,
 * net_total, vat_total, grand_total), bulunamazsa {@link #extraFields}'e
 * bakilarak cozumlenir (orn. "payment_type").
 */
@Getter
@Builder
public class PostingContext {

    private final Long companyId;
    private final PostingEventType eventType;
    private final DocumentSource source;
    private final Long sourceDocumentId;
    private final BigDecimal netTotal;
    private final BigDecimal vatTotal;
    private final BigDecimal grandTotal;
    private final LocalDate entryDate;
    private final Long createdBy;
    private final String description;

    @Builder.Default
    private final Map<String, Object> extraFields = new HashMap<>();

    public Object getField(String fieldName) {
        return switch (fieldName) {
            case "source" -> source != null ? source.name() : null;
            case "net_total" -> netTotal;
            case "vat_total" -> vatTotal;
            case "grand_total" -> grandTotal;
            default -> extraFields.get(fieldName);
        };
    }
}
