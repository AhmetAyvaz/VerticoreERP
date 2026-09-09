package com.serp.web.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 116 bölüm 4/20 - Satış Teklifi VE Satın Alma Teklifi için ORTAK DTO
 * (yapısal olarak birebir aynı; {@code customerId} satışta, {@code supplierId} satın almada
 * dolu). Frontend entity modeline bağımlı değildir (bkz. bölüm 25).
 */
@Getter
@Setter
@NoArgsConstructor
public class OfferDto {

    private Long id;
    private String offerNumber;
    private Long customerId;
    private Long supplierId;
    private String partyName;
    private LocalDate offerDate;
    private LocalDate validUntilDate;
    private Integer revisionNo;
    private String status;
    private String currency;
    private String paymentType;
    private Long salesRepresentativeId;
    /** Salt-okunur - "[KOD] Ad Soyad". */
    private String salesRepresentativeLabel;
    private String notes;
    private String terms;
    private Long convertedOrderId;
    // bkz. PROGRESS madde 136 MODÜL 3
    private Long requisitionId;
    private String requisitionNo;
    private Integer deliveryDays;
    private BigDecimal netTotal;
    private BigDecimal discountTotal;
    private BigDecimal vatTotal;
    private BigDecimal grandTotal;
    private List<OfferItemDto> items = new ArrayList<>();
    /** bkz. PROGRESS madde 118 - liste "BAĞLI BELGELER" rozeti (doğrudan bağlı belgeler). */
    private List<RelatedDocumentDto> relatedDocuments = new ArrayList<>();

    // bkz. PROGRESS madde 155 FAZ 1 - SİPARİŞ DURUMU süreç izleme kolonu
    private BigDecimal totalQuantity;
    private BigDecimal orderedQuantityTotal;
}
