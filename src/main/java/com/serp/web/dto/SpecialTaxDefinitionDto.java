package com.serp.web.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. UI/UX Yeniden Tasarım Paketi madde 12 - "Özel Vergi Listesi" CRUD DTO'su. */
@Getter
@Setter
@NoArgsConstructor
public class SpecialTaxDefinitionDto {
    private Long id;
    private String code;
    private String name;
    private String gibListNo;
    private BigDecimal ratePercent;
    private BigDecimal fixedAmount;
    /** bkz. "Hesap Eşleştirme Kuralları" - ÖTV/ÖİV Hesap Yönlendirmesi - OPSİYONEL. */
    private String accountCode;
    private Boolean isActive;
}
