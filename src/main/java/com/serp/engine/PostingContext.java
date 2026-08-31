package com.serp.engine;

import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.common.DocumentSource;
import com.serp.domain.common.PartyType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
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
    /** bkz. AUDIT_REPORT.md v5 - doğrulama sırasında bulunan gerçek bir hata: {@link
     * JournalPostingService} (PostingRuleEngine üzerinden otomatik postalama - Fatura/Bordro/
     * Stok Sayımı/İç Transfer) satırlara ASLA `partyType`/`partyId` yazmıyordu ({@link
     * com.serp.service.FinanceJournalPostingService}'in (Tahsilat/Ödeme/Çek-Senet) AKSİNE) -
     * bu da `/api/accounting/reports/ledger`in yeni partyId filtresinin fatura kaynaklı
     * 120/320 satırlarında (yani GERÇEK cari hacminin büyük çoğunluğunda) HİÇ İŞE YARAMAMASI
     * anlamına geliyordu. `partyType`/`partyId` burada taşınır, {@link JournalPostingService}
     * hesap kodu 120/320 ile başlayan HER satıra bunu otomatik damgalar. */
    private final PartyType partyType;
    private final Long partyId;

    @Builder.Default
    private final Map<String, Object> extraFields = new HashMap<>();

    /**
     * bkz. PROGRESS madde 115 QA bulgusu (FINDING-26) - belgenin KDV oranına göre kırılmış
     * matrah/KDV/maliyet toplamı. Yalnızca Satış/Satın Alma Faturası (onay+iptal) ve İade
     * akışları doldurur; boşsa {@link VatRateAccountRouter} hiçbir satırı bölmez (tam geriye
     * uyumlu). {@code net/vat/cost} tutarları belge para birimindedir; {@link
     * com.serp.service.JournalPostingService} TRY dışı belgelerde bu listeyi de çevirir.
     */
    @Builder.Default
    private final List<VatBreakdownLine> vatBreakdown = List.of();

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
