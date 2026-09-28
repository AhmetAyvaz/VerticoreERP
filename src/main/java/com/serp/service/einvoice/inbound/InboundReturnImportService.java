package com.serp.service.einvoice.inbound;

import com.serp.domain.common.Direction;
import com.serp.domain.common.DocumentStatus;
import com.serp.domain.common.PartyType;
import com.serp.domain.edocument.InboundEDocument;
import com.serp.domain.returns.CreditNote;
import com.serp.domain.returns.CreditNoteItem;
import com.serp.domain.sales.Customer;
import com.serp.repository.CreditNoteRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.DocumentNumberGenerator;
import com.serp.domain.parameter.NumeratorObjectType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gelen IADE tipli e-fatura: malı bize geri gönderen müşterimiz iade faturasını kendisi düzenler. Bu belge bir ALIŞ faturası
 * değildir; müşteri (VKN ile eşleşir) adına SATIŞTAN İADE taslağı ({@link CreditNote}, SALES) oluşur. Stok girişi ve
 * 610/KDV/120 kaydı taslak onaylanınca yapılır ({@code ReturnService#approve}).
 */
@Service
public class InboundReturnImportService {

    private final CreditNoteRepository creditNoteRepository;
    private final CustomerRepository customerRepository;
    private final InvoiceRepository invoiceRepository;
    private final DocumentNumberGenerator documentNumberGenerator;

    public InboundReturnImportService(CreditNoteRepository creditNoteRepository, CustomerRepository customerRepository,
            InvoiceRepository invoiceRepository, DocumentNumberGenerator documentNumberGenerator) {
        this.creditNoteRepository = creditNoteRepository;
        this.customerRepository = customerRepository;
        this.invoiceRepository = invoiceRepository;
        this.documentNumberGenerator = documentNumberGenerator;
    }

    @Transactional
    public CreditNote importAsSalesReturn(InboundEDocument doc, ParsedEDocument.Invoice inv, Long warehouseId,
            Function<ParsedEDocument.Line, Long> productResolver, Long userId) {
        Long companyId = doc.getCompanyId();
        if (warehouseId == null) {
            throw new BusinessRuleViolationException("İade edilen malın gireceği depoyu seçin.");
        }
        List<Customer> customers = customerRepository.findByCompanyIdAndTaxNumberAndIsDeletedFalse(companyId, doc.getSenderVkn());
        if (customers.size() != 1) {
            throw new BusinessRuleViolationException("İade faturasını düzenleyen müşteri kayıtlı değil (VKN: " + doc.getSenderVkn()
                    + "). Önce müşteri kartını oluşturun.");
        }
        CreditNote cn = new CreditNote();
        cn.setCompanyId(companyId);
        cn.setDirection(Direction.SALES);
        cn.setPartyType(PartyType.CUSTOMER);
        cn.setPartyId(customers.get(0).getId());
        cn.setWarehouseId(warehouseId);
        cn.setCreditNoteNumber(documentNumberGenerator.generate(companyId, NumeratorObjectType.SALES_RETURN, null, "IAD", "CREDIT_NOTE"));
        cn.setCreditNoteDate(inv.issueDate() != null ? inv.issueDate() : LocalDate.now());
        cn.setReason("Müşteri iade faturası (ETTN: " + doc.getIntegratorUuid() + ", No: " + inv.documentNumber() + ")");
        cn.setStatus(DocumentStatus.DRAFT);
        cn.setCurrency(inv.currency() == null ? "TRY" : inv.currency());
        cn.setCreatedBy(userId);
        cn.setCreatedAt(LocalDateTime.now());
        if (inv.returnedInvoiceNumber() != null) {
            invoiceRepository.findFirstByCompanyIdAndInvoiceNumberAndIsDeletedFalse(companyId, inv.returnedInvoiceNumber().trim())
                    .ifPresent(orig -> cn.setOriginalInvoiceId(orig.getId()));
        }
        BigDecimal net = BigDecimal.ZERO;
        BigDecimal vat = BigDecimal.ZERO;
        for (ParsedEDocument.Line l : inv.lines()) {
            Long productId = productResolver.apply(l);
            if (productId == null) {
                throw new BusinessRuleViolationException("İade faturasındaki '" + l.name()
                        + "' kalemi bir ürünle eşleşmedi; ürün kartında stok kodu/barkod tanımlayın.");
            }
            BigDecimal qty = l.quantity() == null ? BigDecimal.ONE : l.quantity();
            BigDecimal price = l.unitPrice() == null ? BigDecimal.ZERO : l.unitPrice();
            if (l.vatRate() == null) {
                throw new BusinessRuleViolationException("İade faturasındaki '" + l.name() + "' kaleminde KDV oranı yok; içe aktarılamadı.");
            }
            BigDecimal rate = l.vatRate();
            BigDecimal lineNet = l.lineExtensionAmount() != null ? l.lineExtensionAmount()
                    : qty.multiply(price).setScale(2, RoundingMode.HALF_UP);
            BigDecimal lineVat = l.vatAmount() != null ? l.vatAmount()
                    : lineNet.multiply(rate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            CreditNoteItem item = new CreditNoteItem();
            item.setCreditNote(cn);
            item.setProductId(productId);
            item.setQuantity(qty);
            item.setUnitPrice(price);
            item.setVatRate(rate);
            item.setLineTotal(lineNet.add(lineVat));
            cn.getItems().add(item);
            net = net.add(lineNet);
            vat = vat.add(lineVat);
        }
        cn.setNetTotal(net);
        cn.setVatTotal(vat);
        cn.setGrandTotal(net.add(vat));
        return creditNoteRepository.save(cn);
    }
}
