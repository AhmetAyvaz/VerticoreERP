package com.serp.web.wms;

import com.serp.web.dto.RelatedDocumentDto;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 141 - WMS Mal Kabul fişi DTO'su (liste + detay + oluşturma isteği için
 * ortak kullanılır - oluşturmada {@code id/status/entryType/inboundNo} yok sayılır). */
@Getter
@Setter
@NoArgsConstructor
public class WmsInboundHeaderDto {
    private Long id;
    private String inboundNo;
    private Long warehouseId;
    private String warehouseName;
    /** CUSTOMER | SUPPLIER */
    private String partyType;
    private Long partyId;
    private String partyName;
    private String status;
    /** MANUAL | BARCODE */
    private String entryType;
    private String notes;
    private LocalDateTime createdAt;
    private LocalDateTime completedAt;
    private List<WmsInboundItemDto> items = new ArrayList<>();
    private List<RelatedDocumentDto> relatedDocuments = new ArrayList<>();

    /** Yalnızca oluşturma isteğinde: bu fişi (varsa) bağlı olduğu Sipariş/İrsaliye/Fatura'ya
     * bağlar (bkz. com.serp.service.DocumentChainService sabitleri - AYNI string'ler). */
    private String relatedDocumentType;
    private Long relatedDocumentId;
}
