package com.serp.web.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class PaymentDto {
    private Long id;
    /** bkz. PROGRESS madde 114 bölüm 1 - Numaratör Yönetimi'nden dinamik fiş no
     * (TAH-{YYYY}-000001). Eski kayıtlarda null - liste #<id> gösterir. Salt-okunur. */
    private String paymentNumber;
    /** bkz. PROGRESS madde 114 bölüm 3 - "Cari Bakiyeden Fatura Kapama (Mahsup)" kaydı. */
    private Boolean isBalanceOffset;
    /** bkz. PROGRESS madde 114 bölüm 4.3 - bu olay için tanımlı bir yevmiye kayıt şablonu
     * bulunamadığında frontend'in toast göstermesi için; yalnızca create yanıtında dolar. */
    private String warning;
    private String paymentType;
    private String paymentMethod;
    /** Ödeme Yöntemi id bağlantısı (master_data_items.id). */
    private Long paymentMethodId;
    private String partyType;
    private Long partyId;
    private Long cashBankAccountId;
    private BigDecimal amount;
    private LocalDate paymentDate;
    private Long matchedInvoiceId;
    private String status;
    private Long reversalOfPaymentId;
    private Long journalEntryId;
    private String journalEntryNumber;

    // bkz. GOREV bolum 2 - Kredi Karti/Sanal POS ve masrafli Havale/EFT kirilimi (Strict
    // Math Guard: Brut = Net + Komisyon + KomisyonKDV; backend NET'i TEKRAR hesaplayip
    // istemcinin gonderdigini yok sayar - bkz. PaymentController).
    private BigDecimal grossAmount;
    private BigDecimal commissionAmount;
    private BigDecimal commissionVatAmount;
    private BigDecimal bankFeeAmount;
    private BigDecimal bankFeeVatAmount;
    private BigDecimal bankFeeVatRate;
    private String referenceNo;
    private String counterpartyIban;

    /** bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm E - seçilen hesap TRY değilse
     * `amount`/`grossAmount`/.. bu para birimindedir (varsayılan TRY, geriye dönük uyumlu). */
    private String currency;
    /** bkz. Bölüm E - `currency` TRY değilse ödeme tarihindeki TCMB satış kuru snapshot'ı. */
    private BigDecimal exchangeRate;
    /** bkz. Bölüm E - carinin GERÇEKTEN etkilendiği TL tutar (currency TRY ise amount ile AYNI);
     * salt-okunur, şeffaflık için. */
    private BigDecimal partyAppliedAmount;
}
