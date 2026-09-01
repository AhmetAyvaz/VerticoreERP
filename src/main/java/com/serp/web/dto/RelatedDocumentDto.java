package com.serp.web.dto;

import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 118 - liste hücresindeki "BAĞLI BELGELER" rozeti için, bir belgenin
 * DOĞRUDAN (bir seviye) bağlı olduğu belgelerin flat özeti. Döngüsel bağımlılık / JSON
 * recursion riski YOK - yalnızca skaler alanlar.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class RelatedDocumentDto {

    /** SALES_OFFER | PURCHASE_OFFER | SALES_ORDER | PURCHASE_ORDER | DELIVERY_NOTE | SALES_INVOICE | PURCHASE_INVOICE | JOURNAL_ENTRY */
    private String type;
    private Long id;
    private String number;
    private String date;
    private BigDecimal totalAmount;
    private String statusLabel;
    /** İnsan-okur tür etiketi ("Teklif", "Sipariş", "İrsaliye", "Fatura", "Yevmiye Fişi"). */
    private String typeLabel;
    /** İlgili liste ekranı rotası ("/sales/offers" vb.) - "belgeye git" navigasyonu için. */
    private String listRoute;
}
