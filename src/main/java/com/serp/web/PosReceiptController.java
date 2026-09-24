package com.serp.web;

import com.serp.domain.finance.CashBankAccount;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.PosReceipt;
import com.serp.domain.sales.PosReceiptItem;
import com.serp.domain.user.User;
import com.serp.repository.CashBankAccountRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.UserRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.PosReceiptService;
import com.serp.web.dto.PosReceiptCreateRequestDto;
import com.serp.web.dto.PosReceiptDto;
import com.serp.web.dto.PosReceiptItemDto;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/** bkz. "POS TERMİNALİ, SICAK SATIŞ FİŞLERİ VE GÜN SONU (Z-RAPORU) MİMARİSİ" master prompt. */
@RestController
@RequestMapping("/api/sales/pos-receipts")
public class PosReceiptController {

    private final PosReceiptService posReceiptService;
    private final WarehouseRepository warehouseRepository;
    private final CustomerRepository customerRepository;
    private final UserRepository userRepository;
    private final CashBankAccountRepository cashBankAccountRepository;
    private final ProductRepository productRepository;
    private final InvoiceRepository invoiceRepository;
    private final com.serp.repository.PosTerminalRepository posTerminalRepository;

    public PosReceiptController(
            PosReceiptService posReceiptService,
            WarehouseRepository warehouseRepository,
            CustomerRepository customerRepository,
            UserRepository userRepository,
            CashBankAccountRepository cashBankAccountRepository,
            ProductRepository productRepository,
            InvoiceRepository invoiceRepository,
            com.serp.repository.PosTerminalRepository posTerminalRepository) {
        this.posTerminalRepository = posTerminalRepository;
        this.posReceiptService = posReceiptService;
        this.warehouseRepository = warehouseRepository;
        this.customerRepository = customerRepository;
        this.userRepository = userRepository;
        this.cashBankAccountRepository = cashBankAccountRepository;
        this.productRepository = productRepository;
        this.invoiceRepository = invoiceRepository;
    }

    @GetMapping
    public List<PosReceiptDto> list() {
        Long companyId = CurrentUser.get().companyId();
        return posReceiptService.list(companyId).stream().map(this::toDto).toList();
    }

    @GetMapping("/{id}")
    public PosReceiptDto getById(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        return toDto(posReceiptService.getById(companyId, id));
    }

    /** bkz. GÖREV bölüm 3.C "Gün Sonu" - onay penceresinin özeti + toplu faturalama için
     * istemcinin toplayacağı kalem listesi. */
    @GetMapping("/pending")
    public List<PosReceiptDto> pending(@RequestParam Long warehouseId, @RequestParam String date) {
        Long companyId = CurrentUser.get().companyId();
        return posReceiptService.pending(companyId, warehouseId, LocalDate.parse(date)).stream().map(this::toDto).toList();
    }

    @PostMapping
    public PosReceiptDto create(@RequestBody PosReceiptCreateRequestDto request) {
        Long companyId = CurrentUser.get().companyId();
        Long userId = CurrentUser.get().userId();
        return toDto(posReceiptService.create(companyId, userId, request));
    }

    @PostMapping("/{id}/attach-payments")
    public PosReceiptDto attachPayments(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Long companyId = CurrentUser.get().companyId();
        Long cashPaymentId = body.get("cashPaymentId") == null ? null : Long.valueOf(String.valueOf(body.get("cashPaymentId")));
        Long cardPaymentId = body.get("cardPaymentId") == null ? null : Long.valueOf(String.valueOf(body.get("cardPaymentId")));
        return toDto(posReceiptService.attachPayments(companyId, id, cashPaymentId, cardPaymentId));
    }

    @PostMapping("/{id}/cancel")
    public PosReceiptDto cancel(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        return toDto(posReceiptService.cancel(companyId, id));
    }

    @PostMapping("/{id}/link-invoice")
    public PosReceiptDto linkInvoice(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Long companyId = CurrentUser.get().companyId();
        Long invoiceId = body.get("invoiceId") == null ? null : Long.valueOf(String.valueOf(body.get("invoiceId")));
        if (invoiceId == null) throw new BusinessRuleViolationException("invoiceId zorunludur");
        return toDto(posReceiptService.linkInvoice(companyId, id, invoiceId));
    }

    @PostMapping("/batch-link-invoice")
    @SuppressWarnings("unchecked")
    public List<PosReceiptDto> batchLinkInvoice(@RequestBody Map<String, Object> body) {
        Long companyId = CurrentUser.get().companyId();
        Long invoiceId = body.get("invoiceId") == null ? null : Long.valueOf(String.valueOf(body.get("invoiceId")));
        if (invoiceId == null) throw new BusinessRuleViolationException("invoiceId zorunludur");
        List<Long> receiptIds = ((List<Object>) body.get("receiptIds")).stream().map(o -> Long.valueOf(String.valueOf(o))).toList();
        return posReceiptService.batchLinkInvoice(companyId, receiptIds, invoiceId).stream().map(this::toDto).toList();
    }

    private PosReceiptDto toDto(PosReceipt receipt) {
        PosReceiptDto dto = new PosReceiptDto();
        dto.setId(receipt.getId());
        dto.setReceiptNumber(receipt.getReceiptNumber());
        dto.setSaleDatetime(receipt.getSaleDatetime());
        dto.setWarehouseId(receipt.getWarehouseId());
        dto.setWarehouseName(warehouseRepository.findById(receipt.getWarehouseId()).map(Warehouse::getWarehouseName).orElse(null));
        dto.setRegisterId(receipt.getRegisterId());
        dto.setRegisterName(receipt.getRegisterId() == null ? null
                : posTerminalRepository.findById(receipt.getRegisterId()).map(t -> t.getTerminalName()).orElse(null));
        dto.setShiftId(receipt.getShiftId());
        dto.setCorporateEinvoice(receipt.getIsCorporateEinvoice());
        dto.setDayEnded(receipt.getIsDayEnded());
        dto.setCustomerId(receipt.getCustomerId());
        dto.setCustomerName(customerRepository.findById(receipt.getCustomerId()).map(Customer::getCompanyName).orElse(null));
        dto.setCashierUserId(receipt.getCashierUserId());
        dto.setCashierName(
                receipt.getCashierUserId() == null
                        ? null
                        : userRepository.findById(receipt.getCashierUserId()).map(u -> u.getFullName() != null ? u.getFullName() : u.getUsername()).orElse(null));
        dto.setPaymentType(receipt.getPaymentType() == null ? null : receipt.getPaymentType().name());
        dto.setCashAmount(receipt.getCashAmount());
        dto.setCardAmount(receipt.getCardAmount());
        dto.setReceivedCashAmount(receipt.getReceivedCashAmount());
        dto.setChangeAmount(receipt.getChangeAmount());
        dto.setCashAccountId(receipt.getCashAccountId());
        dto.setCashAccountName(
                receipt.getCashAccountId() == null ? null : cashBankAccountRepository.findById(receipt.getCashAccountId()).filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId())).map(CashBankAccount::getAccountName).orElse(null));
        dto.setCardAccountId(receipt.getCardAccountId());
        dto.setCardAccountName(
                receipt.getCardAccountId() == null ? null : cashBankAccountRepository.findById(receipt.getCardAccountId()).filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId())).map(CashBankAccount::getAccountName).orElse(null));
        dto.setCashPaymentId(receipt.getCashPaymentId());
        dto.setCardPaymentId(receipt.getCardPaymentId());
        dto.setNetTotal(receipt.getNetTotal());
        dto.setVatTotal(receipt.getVatTotal());
        dto.setDiscountTotal(receipt.getDiscountTotal());
        dto.setGrandTotal(receipt.getGrandTotal());
        dto.setStatus(receipt.getStatus() == null ? null : receipt.getStatus().name());
        dto.setInvoiceStatus(receipt.getInvoiceStatus() == null ? null : receipt.getInvoiceStatus().name());
        dto.setInvoiceId(receipt.getInvoiceId());
        dto.setInvoiceNumber(receipt.getInvoiceId() == null ? null : invoiceRepository.findById(receipt.getInvoiceId()).filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId())).map(Invoice::getInvoiceNumber).orElse(null));
        dto.setItems(posReceiptService.itemsOf(receipt.getId()).stream().map(this::toItemDto).toList());
        dto.setPaidAmount(receipt.getPaidAmount());
        dto.setOpenAmount(receipt.getOpenAmount());
        dto.setPayments(posReceiptService.paymentsOf(receipt.getId()).stream().map(p -> {
            PosReceiptDto.PosPaymentLeg leg = new PosReceiptDto.PosPaymentLeg();
            leg.setMethod(p.getMethod());
            leg.setAmount(p.getAmount());
            leg.setAccountId(p.getAccountId());
            leg.setReference(p.getReference());
            return leg;
        }).toList());
        return dto;
    }

    private PosReceiptItemDto toItemDto(PosReceiptItem item) {
        PosReceiptItemDto dto = new PosReceiptItemDto();
        dto.setId(item.getId());
        dto.setProductId(item.getProductId());
        Product product = productRepository.findById(item.getProductId()).orElse(null);
        if (product != null) {
            dto.setStockCode(product.getStockCode());
            dto.setProductName(product.getProductName());
            dto.setUnit(product.getUnit());
        }
        dto.setQuantity(item.getQuantity());
        dto.setUnitPrice(item.getUnitPrice());
        dto.setVatRate(item.getVatRate());
        dto.setDiscountType(item.getDiscountType());
        dto.setDiscountValue(item.getDiscountValue());
        dto.setNetAmount(item.getNetAmount());
        dto.setVatAmount(item.getVatAmount());
        dto.setLineTotal(item.getLineTotal());
        return dto;
    }
}
