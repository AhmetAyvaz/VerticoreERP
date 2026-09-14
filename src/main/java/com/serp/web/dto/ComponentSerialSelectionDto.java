package com.serp.web.dto;

import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 184 - kit/BOM bileşen kalemi için çalışma-zamanı lot/seri seçimi.
 * {@code SourceDocumentTransferRequest.Selection/Line} kalıbını izler.
 */
@Getter
@Setter
@NoArgsConstructor
public class ComponentSerialSelectionDto {
    private Long componentProductId;
    /** LOT/LOT_EXPIRY bileşen için opsiyonel - boşsa FEFO uygulanır. */
    private String lotNo;
    /** SERIAL bileşen için ZORUNLU - uzunluğu bileşen ihtiyacına (miktar) eşit olmalıdır. */
    private List<String> serialNumbers;
}
