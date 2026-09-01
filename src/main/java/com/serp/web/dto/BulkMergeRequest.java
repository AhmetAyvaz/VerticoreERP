package com.serp.web.dto;

import java.time.LocalDate;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 123 bölüm 1/2 - Sipariş/Teklif Listesi "Toplu İşlemler > Tek
 * İrsaliye/Fatura/Sipariş'te Birleştir". Seçilen belge ID'lerini ve hedef belge tarihini
 * taşır. {@code warehouseId} yalnızca Teklif → Sipariş birleştirmede (varsayılan depo yoksa)
 * kullanılır. Aynı-cari kısıtı ilgili serviste ({@code convertMany}) zorlanır.
 */
@Getter
@Setter
@NoArgsConstructor
public class BulkMergeRequest {
    private List<Long> ids;
    private LocalDate documentDate;
    private Long warehouseId;
}
