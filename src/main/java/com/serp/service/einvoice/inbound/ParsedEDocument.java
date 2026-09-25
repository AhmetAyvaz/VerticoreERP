package com.serp.service.einvoice.inbound;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * bkz. PROGRESS madde 156 - gelen UBL-TR belgesinden {@link UblInboundParser} ile çıkarılan
 * tarafsız veri. Servis katmanı bunu {@code PurchaseInvoiceDto} / {@code DeliveryNoteDto}'ya
 * çevirir. Tutarlar UBL'deki haliyle taşınır (yeniden hesaplanmaz - yalnızca doğrulanır).
 */
public final class ParsedEDocument {

    private ParsedEDocument() {}

    /** e-Fatura / e-Arşiv (UBL {@code Invoice}). */
    public record Invoice(
            String uuid,
            String documentNumber,
            LocalDate issueDate,
            String profileId,        // TICARIFATURA / TEMELFATURA / EARSIV / IHRACAT
            String invoiceTypeCode,  // SATIS / IADE / ISTISNA ...
            String currency,
            Party supplier,
            Party customer,
            String orderNumber,
            String despatchNumber,
            BigDecimal lineExtensionAmount,
            BigDecimal taxExclusiveAmount,
            BigDecimal taxInclusiveAmount,
            BigDecimal payableAmount,
            BigDecimal taxTotal,
            BigDecimal withholdingTotal,
            List<Line> lines,
            String note,
            String returnedInvoiceNumber) {} // İADE tipinde BillingReference'taki orijinal fatura no

    /** e-İrsaliye (UBL {@code DespatchAdvice}). */
    public record Despatch(
            String uuid,
            String documentNumber,
            LocalDate issueDate,
            String profileId,
            Party despatchSupplier,   // gönderen
            Party deliveryCustomer,   // alıcı
            String orderNumber,
            LocalDate actualDespatchDate,
            String carrierName,
            String carrierVkn,
            String plateNumber,
            List<Line> lines,
            String note) {}

    /** UBL {@code cac:Party} - taraf kimliği. VKN/TCKN {@code PartyIdentification/@schemeID in (VKN,TCKN)}. */
    public record Party(String vknTckn, String title, String taxOffice, String address, String country) {}

    /** UBL {@code cac:InvoiceLine} / {@code cac:DespatchLine}. */
    public record Line(
            String sellerItemCode,   // cac:Item/cac:SellersItemIdentification/cbc:ID
            String buyerItemCode,    // cac:Item/cac:BuyersItemIdentification/cbc:ID
            String gtin,             // cac:Item/cac:StandardItemIdentification/cbc:ID (schemeID=GTIN)
            String name,
            BigDecimal quantity,
            String unitCode,
            BigDecimal unitPrice,
            BigDecimal lineExtensionAmount,
            BigDecimal vatRate,
            BigDecimal vatAmount,
            BigDecimal discountRate,     // toplam AllowanceCharge oranı (%)
            BigDecimal discountAmount,   // toplam AllowanceCharge tutarı
            String note) {}
}
