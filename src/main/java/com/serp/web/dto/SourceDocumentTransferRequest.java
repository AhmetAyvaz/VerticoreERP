package com.serp.web.dto;

import com.serp.service.SourceDocumentService.TargetType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 155 FAZ 3 — "Belge Çağır" modalı "Seçilen Kalemleri Aktar" isteği.
 * Seçili kaynak belgelerin seçili kalemleri, seçili miktarlarla TEK bir hedef belge taslağı
 * oluşturur. Tüm seçimler AYNI {@code sourceType} olmalıdır (FATURA hedefinde İrsaliye VEYA
 * Sipariş — karışık değil).
 */
@Getter
@Setter
@NoArgsConstructor
public class SourceDocumentTransferRequest {

    private TargetType targetType;
    private Long warehouseId;
    private LocalDate documentDate;
    private List<Selection> selections = new ArrayList<>();

    @Getter
    @Setter
    @NoArgsConstructor
    public static class Selection {
        private String sourceType; // OFFER | ORDER | DELIVERY_NOTE
        private Long documentId;
        private List<Line> lines = new ArrayList<>();
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class Line {
        private Long sourceLineId;
        private BigDecimal quantity;
    }
}
