package com.serp.web.wms;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. UI/UX Yeniden Tasarım Paketi madde 10 - Lokasyon Yerleştirme liste→detay akışının ÜST
 * (liste) seviyesi: tamamlanmış, henüz tam yerleştirilmemiş Mal Kabul başlıkları. */
@Getter
@Setter
@NoArgsConstructor
public class WmsPutawayHeaderDto {
    private Long headerId;
    private String inboundNo;
    private Long warehouseId;
    private String warehouseName;
    private String partyName;
    private String status;
    private LocalDateTime completedAt;
    private int pendingItemCount;
    private BigDecimal pendingQtyTotal;
}
