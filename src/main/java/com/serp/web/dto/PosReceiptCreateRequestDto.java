package com.serp.web.dto;

import java.math.BigDecimal;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. GÖREV bölüm 2 "POS Terminali Ekranı" - "Satış Tamamlama" isteği. */
@Getter
@Setter
@NoArgsConstructor
public class PosReceiptCreateRequestDto {
    private Long warehouseId;
    /** bkz. PROGRESS madde 136 - çoklu kasa: verilirse o kasada açık vardiya zorunlu. */
    private Long registerId;
    /** bkz. PROGRESS madde 136 - kasadan doğrudan kesilen münferit kurumsal e-Fatura fişi işareti. */
    private Boolean corporateEinvoice;
    private Long customerId;
    /** NAKIT | KREDI_KARTI | PARCALI. */
    private String paymentType;
    private BigDecimal cashAmount;
    private BigDecimal cardAmount;
    private BigDecimal receivedCashAmount;
    private Long cashAccountId;
    private Long cardAccountId;
    private List<PosReceiptItemRequestDto> items;

    /** bkz. PROGRESS madde 133 FAZ B ([TC-POS-003]) - parçalı ödeme bileşenleri. Verilirse
     * cashAmount/cardAmount yerine bunlar esas alınır; toplamı grandTotal'e eşit olmalıdır. */
    private List<PosPaymentLegDto> payments;

    @Getter
    @Setter
    @NoArgsConstructor
    public static class PosPaymentLegDto {
        /** NAKIT | KREDI_KARTI | ACIK_HESAP | YEMEK_CEKI | HEDIYE_CEKI | HAVALE */
        private String method;
        private BigDecimal amount;
        private Long accountId;
        private String reference;
    }
}
