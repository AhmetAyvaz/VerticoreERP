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

    @Getter
    @Setter
    @NoArgsConstructor
    public static class Line {
        private Long orderItemId;
        private BigDecimal quantity;
    }
}
