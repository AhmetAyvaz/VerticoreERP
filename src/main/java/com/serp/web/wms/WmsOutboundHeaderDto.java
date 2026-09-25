package com.serp.web.wms;

import com.serp.web.dto.RelatedDocumentDto;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 141 - WMS Sevkiyat fişi DTO'su (liste + detay + oluşturma isteği için
 * ortak kullanılır). */
@Getter
@Setter
@NoArgsConstructor
public class WmsOutboundHeaderDto {
    private Long id;
    private String outboundNo;
    private Long warehouseId;
    private String warehouseName;
    /** CUSTOMER | SUPPLIER */
    private String partyType;
    private Long partyId;
    private String partyName;
    private Long driverId;
    private String driverName;
    private String vehiclePlate;
    private String status;
    private Long waveId;
    private String notes;
    private LocalDateTime createdAt;
    private LocalDateTime dispatchedAt;
    private List<WmsOutboundItemDto> items = new ArrayList<>();
    private List<RelatedDocumentDto> relatedDocuments = new ArrayList<>();

    /** Yalnızca oluşturma isteğinde. */
    private String relatedDocumentType;
    private Long relatedDocumentId;
}
