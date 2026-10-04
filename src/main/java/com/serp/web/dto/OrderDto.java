package com.serp.web.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 116 bölüm 5/17 - Satış Siparişi VE Satın Alma Siparişi için ORTAK DTO.
 * Satışta {@code customerId} + {@code promisedDeliveryDate} + {@code customerPoNumber} +
 * {@code salesRepresentativeId}; satın almada {@code supplierId} + {@code expectedDeliveryDate}
 * + {@code supplierReferenceNumber}.
 */
@Getter
@Setter
@NoArgsConstructor
public class OrderDto {

    private Long id;
    private String orderNumber;
    private Long customerId;
    private Long supplierId;
    private String partyName;
    private Long warehouseId;
    private LocalDate orderDate;
    private LocalDate promisedDeliveryDate;
    private LocalDate expectedDeliveryDate;
    private String customerPoNumber;
    private String supplierReferenceNumber;
    private String currency;
    private String paymentType;
    private Long salesRepresentativeId;
    /** Salt-okunur - "[KOD] Ad Soyad". */
    private String salesRepresentativeLabel;
    private String status;
    private String notes;
    private String approvalRejectionReason;
    private Long sourceOfferId;
    /** bkz. PROGRESS madde 157 - Satın Alma: Satın Alma Sorumlusu + belge (dip) iskontosu + İç Talep bağı. */
    private Long purchaserUserId;
    private String purchaserLabel;
    private BigDecimal documentDiscount;
    private Long sourceRequisitionId;
    private String sourceRequisitionNo;
    /** bkz. Faz S / S1e - teslimat bilgisi (ERP kullanıcısı yazabilir). */
    private String shipToName;
    private String shipToPhone;
    private String shipToAddress;
    private String shipToCity;
    private String shipToDistrict;
    private String shipToPostalCode;
    private String deliveryMethod; // SHIPMENT | PICKUP
    private String shippingCarrier;
    /** bkz. Faz S / S1e - SALT-OKUNUR (sistem yönetir; istekte gönderilse de yok sayılır). */
    private String sourceChannel;
    private String channelOrderNo;
    private BigDecimal shippingFee;
    private String paymentStatus;
    private String paymentMethod;
    private String paymentReference;
    private java.time.LocalDateTime priceLockedAt;
    private BigDecimal netTotal;
    private BigDecimal discountTotal;
    private BigDecimal vatTotal;
    private BigDecimal grandTotal;
    private List<OrderItemDto> items = new ArrayList<>();
    /** bkz. PROGRESS madde 129 BUG-5 - optimistic locking sürüm sayacı (salt-okunur yanıt;
     * her başarılı güncellemede artar). */
    private Long version;
    /** Salt-okunur (yanıt) - bağlı belge sayıları (İrsaliye/Fatura) - LinkedDocumentsModal için. */
    private Integer linkedDeliveryNoteCount;
    private Integer linkedInvoiceCount;
    /** bkz. PROGRESS madde 118 - liste "BAĞLI BELGELER" rozeti (doğrudan bağlı belgeler). */
    private List<RelatedDocumentDto> relatedDocuments = new ArrayList<>();

    // bkz. PROGRESS madde 155 FAZ 1 - süreç izleme (SEVK / FATURA DURUMU) + Short-Close
    private Boolean shortClosed;
    private BigDecimal totalQuantity;
    private BigDecimal dispatchedQuantityTotal;
    private BigDecimal invoicedQuantityTotal;
}
