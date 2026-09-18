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
    /** bkz. PROGRESS madde 132 FAZ A ([TC-VERGI-003]) - belgenin toplam tevkif edilen KDV'si.
     * Satışta: 391 bu kadar azalır (alıcının yükümlülüğü). Alışta: 360.03'e sorumlu sıfatıyla. */
    private final BigDecimal withholdingVatTotal;
    /** bkz. PROGRESS madde 135 ([TC-VERGI-050]) - belgenin ÖTV/ÖİV toplamı (600 → 360.05). */
    private final BigDecimal specialTaxTotal;
    /** bkz. PROGRESS madde 135 ([TC-VERGI-052]) - belgenin konaklama vergisi toplamı (600 → 360.06). */
    private final BigDecimal accommodationTaxTotal;
    private final LocalDate entryDate;
    /** bkz. PROGRESS madde 131 (test.md LOGIC-06) - dövizli belge tutarlarının TL karşılığı bu
     * tarihteki kurla hesaplanır (null → {@code entryDate}). Storno/iptal fişleri, orijinal
     * onay fişini TAM ters kaydeden bir kur kullansın diye orijinal belge tarihini geçirir
     * (fiş TARİHİ ise bugün kalır → dönem kilidi doğru çalışır). */
    private final LocalDate fxRateDate;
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

    /** bkz. "Hesap Eşleştirme Kuralları" - ÖTV/ÖİV Hesap Yönlendirmesi - {@link #vatBreakdown}
     * ile AYNI desen ama KDV ORANI yerine hangi {@code SpecialTaxDefinition.code}'dan geldiğine
     * göre kırılım. Yalnızca `SPECIAL_TAX_POSTED`/`SPECIAL_TAX_CANCELLED` doldurur; boşsa {@link
     * SpecialTaxAccountRouter} hiçbir satırı bölmez (tam geriye uyumlu, eski tek-hesap davranışı). */
    @Builder.Default
    private final List<SpecialTaxBreakdownLine> specialTaxBreakdown = List.of();

    /** bkz. PROGRESS madde 235 - "Stok Hesap Bağlantısı" - kalem-bazlı (GRUPLANMAMIŞ) ürün/
     * kategori + KDV oranı kırılımı. Yalnızca Satış Faturası (600/COGS 621+153) ve Alış
     * Faturası (153 stok girişi) doldurur; boşsa {@link ProductAccountRouter} {@link
     * VatRateAccountRouter}'a AYNEN delege eder (tam geriye uyumlu). bkz. {@link
     * #specialTaxBreakdown} İLE AYNI, BİLİNÇLİ sınır - {@code JournalPostingService} bu listeyi
     * (specialTaxBreakdown gibi, vatBreakdown'IN AKSİNE) TRY dışı belgelerde ÇEVİRMEZ; döviz
     * faturasında BİR override tanımlıysa o kalemin tutarı belge para biriminde kalır (dar,
     * bilinen bir sınır - ÖTV'nin ZATEN kabul edilmiş AYNI sınırıyla tutarlı). */
    @Builder.Default
    private final List<ProductAccountBreakdownLine> productAccountBreakdown = List.of();

    /** bkz. PROGRESS madde 241 - "hesaba göre merge" deseninin (madde 239'daki
     * {@code DepreciationService}/{@code SeveranceService}'in doğrudan {@code JournalEntry}
     * inşa ettiği yol) yeni motora TAŞINMASI için: çağıran servis kendi router/resolver'ını
     * (ör. {@link com.serp.service.PayrollAccountMappingResolverService}, varlığın kendi hesap
     * alanları) KULLANARAK zaten hesap bazında BİRLEŞTİRDİĞİ satırları burada taşır - motor
     * burada YENİ bir yönlendirme mantığı YAZMAZ, {@link
     * com.serp.engine.dynamic.component.PreResolvedLinesComponent} bunları OLDUĞU GİBİ
     * yevmiyeye aktarır. Boşsa (varsayılan, bugüne kadar olduğu gibi) hiçbir etkisi yok.*/
    @Builder.Default
    private final List<ResolvedPostingLine> preResolvedLines = List.of();

    /** Dövizli tutarların TL'ye çevrileceği kur tarihi ({@code fxRateDate} verilmemişse {@code entryDate}). */
    public LocalDate effectiveFxRateDate() {
        return fxRateDate != null ? fxRateDate : entryDate;
    }

    public Object getField(String fieldName) {
        return switch (fieldName) {
            case "source" -> source != null ? source.name() : null;
            case "net_total" -> netTotal;
            case "vat_total" -> vatTotal;
            case "grand_total" -> grandTotal;
            case "cost_total" -> costTotal;
            case "special_tax_total" -> specialTaxTotal;
            case "accommodation_tax_total" -> accommodationTaxTotal;
            case "withholding_vat_total" -> withholdingVatTotal;
            // bkz. PROGRESS madde 132 FAZ A - tevkifatlı yevmiye kuralının koşulu.
            case "withholding_present" -> String.valueOf(withholdingVatTotal != null && withholdingVatTotal.signum() > 0);
            default -> extraFields.get(fieldName);
        };
    }

    /**
     * bkz. PROGRESS madde 131 (test.md CODE-04) - Bordro tahakkuku, {@link PostingContext}'in
     * 4 genel tutar alanını KENDİ 4 bağımsız tutarı için yeniden kullanır (V59 HR_PAYROLL_POSTED
     * kuralı bu eşlemeye göre yazılıdır). Bu eşleme artık TEK bir yerde, isimli bir istekle
     * yapılır - {@link PayrollPostingRequest} - çağıran servis alanları elle "overload" etmez,
     * generic bir tüketici için de eşlemenin niyeti bu factory + record'da görünür kalır.
     *
     * <p>Eşleme: {@code netTotal}=işveren maliyeti · {@code vatTotal}=SGK işveren payı ·
     * {@code grandTotal}=net ödenecek · {@code costTotal}=gelir vergisi stopajı.
     */
    public static PostingContext ofPayroll(PayrollPostingRequest r) {
        // bkz. PROGRESS madde 241 FAZ 0 - net/vat/grand/cost overload'ı henüz CANLI
        // PostingRuleEngine'in (AmountBasisResolver) okuduğu tek kaynak - bu yüzden BURADA
        // SİLİNMEDİ, yanına açık isimli extraFields EKLENDİ (yeni motor bunları kullanacak; olay
        // yeni motora taşındığında eski alanlar kaldırılacak, bkz. sınıf yorumu).
        Map<String, Object> extra = new HashMap<>();
        extra.put("payroll_employer_cost", r.employerCost());
        extra.put("payroll_sgk_employer", r.sgkEmployer());
        extra.put("payroll_net_payable", r.netPayable());
        extra.put("payroll_income_tax_withholding", r.incomeTaxWithholding());
        return PostingContext.builder()
                .companyId(r.companyId())
                .eventType(r.eventType())
                .sourceDocumentId(r.sourceDocumentId())
                .netTotal(r.employerCost())
                .vatTotal(r.sgkEmployer())
                .grandTotal(r.netPayable())
                .costTotal(r.incomeTaxWithholding())
                .entryDate(r.entryDate())
                .createdBy(r.createdBy())
                .description(r.description())
                .extraFields(extra)
                .build();
    }

    /** bkz. {@link #ofPayroll} - bordro tahakkuk fişi için isimli tutar taşıyıcısı. */
    public record PayrollPostingRequest(
            Long companyId,
            PostingEventType eventType,
            Long sourceDocumentId,
            BigDecimal employerCost,
            BigDecimal sgkEmployer,
            BigDecimal netPayable,
            BigDecimal incomeTaxWithholding,
            LocalDate entryDate,
            Long createdBy,
            String description) {}

    /**
     * bkz. PROGRESS madde 140 - {@link #ofPayroll} ile AYNI desen: e-SMM/e-Müstahsil Makbuzu
     * 4 genel tutar alanını kendi 4 bağımsız tutarı için yeniden kullanır (V127 PROFESSIONAL_
     * RECEIPT_MUSTAHSIL/SMM_* kuralları bu eşlemeye göre yazılıdır).
     *
     * <p>Eşleme: {@code netTotal}=brüt tutar · {@code vatTotal}=KDV (yalnız e-SMM) ·
     * {@code costTotal}=GVK 94 stopajı (bordronun gelir vergisi stopajı ile AYNI alanın yeniden
     * kullanımı) · {@code grandTotal}=net ödenen. Ödemenin çıktığı Kasa/Banka hesabı, işleme
     * özgü olduğundan sabit bir hesap kodu DEĞİL, {@code {SELECTED_CASH_ACCOUNT}} token'ı ile
     * {@code extraFields.selected_account_code}'dan çözülür (bkz. {@link
     * com.serp.engine.token.SelectedCashAccountTokenStrategy} - Tahsilat/Ödeme akışlarıyla AYNI
     * mekanizma).
     */
    public static PostingContext ofProfessionalReceipt(ProfessionalReceiptPostingRequest r) {
        // bkz. PROGRESS madde 241 FAZ 0 - ofPayroll İLE AYNI gerekçe: eski alanlar henüz
        // SİLİNMEDİ (CANLI PostingRuleEngine hâlâ okuyor), yanına açık isimli extraFields EKLENDİ.
        Map<String, Object> extra = new HashMap<>();
        extra.put("selected_account_code", r.cashAccountCode());
        extra.put("receipt_gross_amount", r.grossAmount());
        extra.put("receipt_vat_amount", r.vatAmount());
        extra.put("receipt_withholding_amount", r.withholdingAmount());
        extra.put("receipt_net_payable", r.netPayable());
        return PostingContext.builder()
                .companyId(r.companyId())
                .eventType(r.eventType())
                .sourceDocumentId(r.sourceDocumentId())
                .netTotal(r.grossAmount())
                .vatTotal(r.vatAmount())
                .costTotal(r.withholdingAmount())
                .grandTotal(r.netPayable())
                .entryDate(r.entryDate())
                .createdBy(r.createdBy())
                .description(r.description())
                .extraFields(extra)
                .build();
    }

    /** bkz. {@link #ofProfessionalReceipt} - e-SMM/e-Müstahsil Makbuzu için isimli tutar taşıyıcısı. */
    public record ProfessionalReceiptPostingRequest(
            Long companyId,
            PostingEventType eventType,
            Long sourceDocumentId,
            BigDecimal grossAmount,
            BigDecimal vatAmount,
            BigDecimal withholdingAmount,
            BigDecimal netPayable,
            String cashAccountCode,
            LocalDate entryDate,
            Long createdBy,
            String description) {}
}
