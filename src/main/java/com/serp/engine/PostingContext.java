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
@Builder(toBuilder = true)
public class PostingContext {

    private final Long companyId;
    private final PostingEventType eventType;
    private final DocumentSource source;
    private final Long sourceDocumentId;
    private final BigDecimal netTotal;
    private final BigDecimal vatTotal;
    private final BigDecimal grandTotal;
    /** bkz. "İADE FATURALARI STOK HAREKETLERİ, CARİ BAKİYE, OTOMATİK YEVMİYE KAYDI VE İADE
     * EKRANLARI REFACTORING" master prompt bölüm 4 - STMM Ters Kaydı (153/621) için, satış
     * fiyatı DEĞİL kalemlerin BİRİM STOK MALİYETİ × miktar toplamı (yalnızca SALES_RETURN_
     * APPROVED olayında doldurulur; diğer olaylarda null/0). */
    private final BigDecimal costTotal;
    private final LocalDate entryDate;
    private final Long createdBy;
    private final String description;
    /** bkz. AUDIT_REPORT.md bulgu 1.1 - kaynak belgenin (fatura vb.) para birimi; null/"TRY"
     * ise hiçbir çevrim uygulanmaz (geriye dönük tam uyumlu). {@link
     * com.serp.service.JournalPostingService#post} bu alan TRY dışıysa netTotal/vatTotal/
     * grandTotal/costTotal'ı ExchangeRateService ile TL karşılığına çevirir. */
    private final String currency;

    @Builder.Default
    private final Map<String, Object> extraFields = new HashMap<>();

    public Object getField(String fieldName) {
        return switch (fieldName) {
            case "source" -> source != null ? source.name() : null;
            case "net_total" -> netTotal;
            case "vat_total" -> vatTotal;
            case "grand_total" -> grandTotal;
            case "cost_total" -> costTotal;
            default -> extraFields.get(fieldName);
        };
    }
}
