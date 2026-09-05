package com.serp.web.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 116 bölüm 10/21 - Sipariş → İrsaliye/Fatura dönüşüm isteği. {@code lines}
 * boşsa TÜM kalan miktar (order_quantity - dispatched/received/invoiced) dönüştürülür; doluysa
 * yalnızca belirtilen sipariş kalemleri ve miktarlar (kalan miktarı AŞAMAZ - backend guard).
 */
@Getter
@Setter
@NoArgsConstructor
public class OrderConversionRequest {

    private LocalDate documentDate;
    private List<Line> lines = new ArrayList<>();

    /** bkz. test.md WARNING-9 - şirket ayarı (field_definitions) e-İrsaliye için "Araç Plakası",
     * "Taşıyıcı VKN", "Fiili Sevk Tarihi/Saati" alanlarını zorunlu kılıyorsa, sipariş→irsaliye
     * dönüşümünde bu alanlar bu istekle taşınabilir (frontend dönüşüm modalında sorar) - aksi
     * halde onayda 400 alınır. Opsiyoneldir; verilmeyenler DN formundan doldurulur. */
    private String vehiclePlate;
    private String carrierTaxNumber;
    private String carrierTitle;
    private String driverName;
    private java.time.LocalDateTime actualShipDate;

    @Getter
    @Setter
    @NoArgsConstructor
    public static class Line {
        private Long orderItemId;
        private BigDecimal quantity;
    }
}
