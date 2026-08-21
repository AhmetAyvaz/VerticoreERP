package com.serp.web.dto;

import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. GÖREV bölüm 3.B.1 - Stok Açılış Fişi: coklu kalemli tek seferlik stok girisi. */
@Getter
@Setter
@NoArgsConstructor
public class StockOpeningRequestDto {
    private List<StockOpeningLineDto> lines;
}
