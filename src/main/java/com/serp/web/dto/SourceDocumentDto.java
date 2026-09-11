package com.serp.web.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 155 (VERTICORE Satış/Sevkiyat/Faturalandırma Mimarisi) FAZ 2 —
 * "Belge Çağır" (Source Reference Tracking) modalının veri sözleşmesi. Hedef belge tipine göre
 * (SİPARİŞ / İRSALİYE / FATURA) aktarılabilir kaynak belgeleri kalan-miktarlı kalemleriyle döner.
 */
@Getter
@Setter
@NoArgsConstructor
public class SourceDocumentDto {

    /** Sekme: aktarılabilir kaynak belge grubu (FATURA hedefinde 2 sekme: İrsaliyeler + Siparişler). */
    @Getter
    @Setter
    @NoArgsConstructor
    public static class Group {
        private String sourceType; // OFFER | ORDER | DELIVERY_NOTE
        private String label;
        private List<SourceDocumentDto> documents = new ArrayList<>();
    }

    private Long id;
    private String number;
    private LocalDate date;
    private String currency;
    private String statusLabel;
    private BigDecimal grandTotal;
    private String addressLabel;
    /** Bu hedef tipi için ilerleme yüzdesi (0..100): 0 = hiç, 100 = tamamı aktarılmış. */
    private BigDecimal fulfilledPercent;
    private List<Line> lines = new ArrayList<>();

    @Getter
    @Setter
    @NoArgsConstructor
    public static class Line {
        private Long sourceLineId;
        private Long productId;
        private String productName;
        private String stockCode;
        private String unit;
        private BigDecimal unitPrice;
        private BigDecimal vatRate;
        private BigDecimal discountRate;
        private BigDecimal discount2;
        /** bkz. PROGRESS madde 155 FAZ 9 — istemci-taraflı içe aktarmada satır bütünlüğü (veri kaybı yok). */
        private BigDecimal discount3;
        private BigDecimal discountAmount;
        private String lotNo;
        private String serialNo;
        private LocalDate expiryDate;
        private String lineNote;
        private BigDecimal documentQuantity;
        private BigDecimal consumedQuantity;
        private BigDecimal remainingQuantity;
        /** bkz. PROGRESS madde 161 FAZ 3 (kur dönüşümü) — kaynak belge (ör. sipariş) hedeften
         * FARKLI para biriminde ise: {@code unitPrice} hedef para birimine ÇEVRİLMİŞ tutardır,
         * {@code originalCurrency}/{@code originalUnitPrice} kaynağın ORİJİNAL para birimi/tutarıdır
         * (denetim izi — sert engel yerine dönüştürerek aktarım). İkisi de null ise para birimleri
         * zaten AYNIdır (dönüşüm uygulanmadı). */
        private String originalCurrency;
        private BigDecimal originalUnitPrice;
    }
}
