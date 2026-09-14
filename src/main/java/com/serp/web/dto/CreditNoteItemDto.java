package com.serp.web.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class CreditNoteItemDto {
    private Long productId;
    private BigDecimal quantity;
    private BigDecimal unitPrice;
    private BigDecimal vatRate;
    private BigDecimal lineTotal;
    /** bkz. PROGRESS madde 185 - kit/BOM kalemi iadesinde bileşen başına lot/seri seçimi. */
    private java.util.List<ComponentSerialSelectionDto> componentSerialSelections;
}
