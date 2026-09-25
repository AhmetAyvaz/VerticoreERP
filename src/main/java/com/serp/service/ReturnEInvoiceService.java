package com.serp.service;

import com.serp.domain.common.Direction;
import com.serp.domain.common.DocumentStatus;
import com.serp.domain.common.EfaturaStatus;
import com.serp.domain.company.Company;
import com.serp.domain.inventory.Product;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.Supplier;
import com.serp.domain.returns.CreditNote;
import com.serp.domain.returns.CreditNoteItem;
import com.serp.repository.CompanyRepository;
import com.serp.repository.CreditNoteRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.repository.SupplierRepository;
import com.serp.security.TenantGuard;
import com.serp.service.einvoice.EInvoiceIntegratorClient;
import com.serp.service.einvoice.UblXmlBuilder;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Alıştan iade (malı tedarikçiye biz geri gönderiyoruz): iade faturasını malı geri gönderen (biz) düzenler. IADE tipli
 * UBL-TR fatura, tedarikçinin orijinal faturasına {@code BillingReference} ile bağlanır ve entegratörle gönderilir.
 * Stok çıkışı ve 320/153/191 kaydı iade onayında ({@link ReturnService#approve}) zaten yapılmıştır; burada yalnızca
 * e-belge gönderimi/sorgusu yönetilir. Reddedilirse stok/cari/muhasebe kaydı otomatik geri alınır (iade İPTAL olur); hata metni saklanır.
 */
@Service
public class ReturnEInvoiceService {

    private final CreditNoteRepository creditNoteRepository;
    private final PurchaseInvoiceRepository purchaseInvoiceRepository;
    private final SupplierRepository supplierRepository;
    private final CompanyRepository companyRepository;
    private final ProductRepository productRepository;
    private final UnitService unitService;
    private final UblXmlBuilder ublXmlBuilder;
    private final EInvoiceIntegratorClient integratorClient;
    private final ReturnService returnService;

    public ReturnEInvoiceService(CreditNoteRepository creditNoteRepository, PurchaseInvoiceRepository purchaseInvoiceRepository,
            SupplierRepository supplierRepository, CompanyRepository companyRepository, ProductRepository productRepository,
            UnitService unitService, UblXmlBuilder ublXmlBuilder, EInvoiceIntegratorClient integratorClient, ReturnService returnService) {
        this.returnService = returnService;
        this.creditNoteRepository = creditNoteRepository;
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.supplierRepository = supplierRepository;
        this.companyRepository = companyRepository;
        this.productRepository = productRepository;
        this.unitService = unitService;
        this.ublXmlBuilder = ublXmlBuilder;
        this.integratorClient = integratorClient;
    }

    private CreditNote load(Long id) {
        return creditNoteRepository.findById(id)
                .filter(cn -> TenantGuard.sameCompany(cn.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("İade belgesi bulunamadı: id=" + id));
    }

    /** IADE tipli e-faturayı üretip entegratöre gönderir. Başarısızsa hata metni kaydedilir (istisna fırlatılmaz). */
    @Transactional
    public CreditNote sendToGib(Long id) {
        CreditNote cn = load(id);
        if (cn.getDirection() != Direction.PURCHASE) {
            throw new BusinessRuleViolationException(
                    "Yalnızca alıştan iade GİB'e gönderilir. Satıştan iade, müşterinin düzenlediği iade faturasıyla gelir (Gelen e-Belgeler).");
        }
        if (cn.getStatus() != DocumentStatus.APPROVED) {
            throw new BusinessRuleViolationException("Önce iadeyi onaylayın; yalnız onaylı iade GİB'e gönderilir.");
        }
        if (cn.getEfaturaStatus() == EfaturaStatus.PENDING || cn.getEfaturaStatus() == EfaturaStatus.CONFIRMED) {
            throw new BusinessRuleViolationException("Bu iade faturası zaten GİB'e gönderilmiş.");
        }
        if (cn.getOriginalInvoiceId() == null) {
            throw new BusinessRuleViolationException("GİB iade faturası için iade edilen orijinal alış faturası seçilmiş olmalıdır.");
        }
        PurchaseInvoice original = purchaseInvoiceRepository.findById(cn.getOriginalInvoiceId())
                .filter(pi -> pi.getCompanyId().equals(cn.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("İade edilen orijinal alış faturası bulunamadı."));
        Supplier supplier = supplierRepository.findById(cn.getPartyId())
                .filter(s -> s.getCompanyId().equals(cn.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("Tedarikçi bulunamadı."));
        Company seller = companyRepository.findById(cn.getCompanyId())
                .orElseThrow(() -> new IllegalStateException("Şirket kaydı bulunamadı: id=" + cn.getCompanyId()));

        UblXmlBuilder.Party sellerParty = new UblXmlBuilder.Party(seller.getTaxNumber(), seller.getName(), seller.getTaxOffice(),
                seller.getAddress(), seller.getCountry(), seller.getCity(), seller.getDistrict(), seller.getPostalCode(),
                seller.getPhone(), seller.getFax(), seller.getEmail(), seller.getWebsite());
        UblXmlBuilder.Party receiverParty = new UblXmlBuilder.Party(supplier.getTaxNumber(), supplier.getCompanyName(),
                supplier.getTaxOffice(), null, "Türkiye", null, null, null, supplier.getPhone(), null, supplier.getEmail(), null);

        List<UblXmlBuilder.Line> lines = new ArrayList<>();
        for (CreditNoteItem item : cn.getItems()) {
            Product product = productRepository.findById(item.getProductId()).orElse(null);
            PricingCalculator.LineTotals totals = PricingCalculator.computeLine(
                    item.getQuantity(), item.getUnitPrice(), null, null, item.getVatRate());
            lines.add(new UblXmlBuilder.Line(
                    product == null ? null : product.getStockCode(),
                    product == null ? null : product.getProductName(),
                    product == null ? null : unitService.eInvoiceUnit(cn.getCompanyId(), product.getUnit()),
                    item.getQuantity(), item.getUnitPrice(), totals.net(), item.getVatRate(), totals.vat()));
        }
        String uuid = UblXmlBuilder.newUuid();
        String profile = "TEMELFATURA";
        String xml = ublXmlBuilder.buildInvoiceXml(new UblXmlBuilder.InvoiceUbl(
                cn.getCreditNoteNumber(), uuid, cn.getCreditNoteDate(), "IADE", profile, cn.getCurrency(), cn.getExchangeRate(),
                sellerParty, receiverParty, lines, cn.getNetTotal(), cn.getVatTotal(), cn.getGrandTotal(),
                BigDecimal.ZERO, BigDecimal.ZERO, null, null, seller.getIban(), null, null,
                null, null, null, null, cn.getReason(), null, null,
                UblXmlBuilder.gibInvoiceSerialId(original.getInvoiceNumber(), original.getInvoiceDate()), original.getInvoiceDate()));

        EInvoiceIntegratorClient.IntegratorSendResult result = integratorClient.send(
                cn.getCompanyId(), EInvoiceIntegratorClient.DocumentKind.SALES_INVOICE, profile, xml);
        cn.setEfaturaUuid(uuid);
        cn.setEfaturaSentAt(LocalDateTime.now());
        if (result.success()) {
            cn.setEfaturaStatus(EfaturaStatus.PENDING);
            cn.setEfaturaSendError(null);
            cn.setEfaturaProvider(integratorClient.activeProviderCode(cn.getCompanyId()));
            cn.setGibInvoiceNumber(UblXmlBuilder.gibInvoiceSerialId(cn.getCreditNoteNumber(), cn.getCreditNoteDate()));
        } else {
            cn.setEfaturaSendError(result.errorMessage());
        }
        return creditNoteRepository.save(cn);
    }

    /** Entegratörden iade faturasının son durumunu çeker: kabul → Onaylandı, red → Reddedildi (hata metniyle). */
    @Transactional
    public CreditNote sorgula(Long id) {
        CreditNote cn = load(id);
        if (cn.getEfaturaStatus() != EfaturaStatus.PENDING) {
            throw new BusinessRuleViolationException("Yalnızca cevap bekleyen (gönderilmiş) iade faturası sorgulanabilir.");
        }
        EInvoiceIntegratorClient.IntegratorQueryResult result = integratorClient.query(
                cn.getCompanyId(), EInvoiceIntegratorClient.DocumentKind.SALES_INVOICE, cn.getEfaturaUuid());
        if (!result.success()) {
            throw new BusinessRuleViolationException("İade faturası sorgulanamadı: " + result.errorMessage());
        }
        switch (result.status()) {
            case "ACCEPTED" -> cn.setEfaturaStatus(EfaturaStatus.CONFIRMED);
            case "REJECTED" -> {
                cn.setEfaturaStatus(EfaturaStatus.REJECTED);
                cn.setEfaturaSendError(result.errorMessage() == null || result.errorMessage().isBlank()
                        ? "Entegratör/GİB iade faturasını reddetti." : result.errorMessage());
                // Red: mal/hizmet hareketi gerçekleşmemiş sayılır - stok, cari ve muhasebe kaydı geri alınır.
                cn = returnService.cancelApproved(cn.getId(), com.serp.security.CurrentUser.get().userId(), "İade e-faturası reddedildi");
            }
            case "PENDING" -> { }
            default -> throw new BusinessRuleViolationException("Entegratörden bilinmeyen durum döndü: " + result.status());
        }
        return creditNoteRepository.save(cn);
    }
}
