package com.serp.web.dto;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/** bkz. "ERP Muhasebe, Fatura ve İade Yönetimi" master prompt (bölüm 4.B) -
 * `GET /api/returns/prefill` yanıtı: İade Oluşturma ekranının Header bilgi kartı + Otomatik
 * Veri Yükleme tablosu için gereken TEK istekte çözülmüş TÜM veri. */
@Getter
@Setter
public class ReturnPrefillDto {
    private Long originalInvoiceId;
    private String invoiceNumber;
    private LocalDate invoiceDate;
    private Long partyId;
    private String partyName;
    private String partyTaxNumber;
    private Long warehouseId;
    private List<ReturnPrefillItemDto> items = new ArrayList<>();
}
