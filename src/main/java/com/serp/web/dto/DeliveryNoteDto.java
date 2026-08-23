package com.serp.web.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class DeliveryNoteDto {
    private Long id;
    private Long companyId;
    private String direction;
    private String deliveryNoteNumber;
    private String partyType;
    private Long partyId;
    private Long warehouseId;
    private LocalDate deliveryDate;
    private Long shippingAddressId;
    private LocalDateTime actualShipDate;
    private String vehiclePlate;
    private String carrierTaxNumber;
    /** bkz. GÖREV bölüm 3 (madde 48) - Şoför Adı/Soyadı. */
    private String driverName;
    private String status;
    /** bkz. GÖREV bölüm 12 (madde 63) - dahili onay akışı (Taslak/Onay Bekliyor/Onaylandı). */
    private String approvalStatus;
    private String approvalRejectionReason;
    /** bkz. aynı bölüm - GİB+alıcı yanıtı simülasyonu (NONE/SUBMITTING/PENDING/ACCEPTED/
     * PARTIALLY_ACCEPTED/REJECTED/ERROR). */
    private String edespatchStatus;
    /** bkz. "SERP Yevmiye Fişi UI Revizyonu..." master prompt bölüm 3 - yalnızca
     * edespatchStatus==ERROR iken dolu, [Hata Detayı] butonuyla gösterilir. */
    private String gibErrorMessage;
    private String source;
    private List<DeliveryNoteItemDto> items = new ArrayList<>();

    /** bkz. GÖREV bölüm 3 - salt-okunur, sunucu tarafında çözülen görüntüleme alanları. */
    private String warehouseName;
    private String shippingAddressText;
    /** bkz. GÖREV bölüm 3 ("Bağlı Fatura Bağlantısı") - FATURALASTIRILDI durumundaysa dolar. */
    private Long linkedInvoiceId;
    private String linkedInvoiceNumber;
}
