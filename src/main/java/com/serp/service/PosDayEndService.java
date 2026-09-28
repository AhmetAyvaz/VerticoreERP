package com.serp.service;

import com.serp.domain.sales.PosReceipt;
import com.serp.domain.sales.PosReceiptItem;
import com.serp.repository.CustomerRepository;
import com.serp.repository.PosReceiptItemRepository;
import com.serp.repository.PosReceiptRepository;
import com.serp.web.SalesInvoiceController;
import com.serp.web.dto.InvoiceDto;
import com.serp.web.dto.InvoiceItemDto;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 136 MODÜL 1 - Gün Sonu (Z-Raporu) İcmali. Faturalanmamış perakende fişleri
 * Nihai Tüketici (müşteri kartında işaretli varsayılan perakende cari) adına TEK bir e-Arşiv satış faturasına konsolide eder.
 * Fatura oluşturma mevcut, tam doğrulanmış {@link SalesInvoiceController#create} yolunu (pricing/
 * KDV/numaralandırma/muhasebe kaydı) kullanır — ikinci bir kopya iş mantığı yazılmaz (bkz.
 * {@link PosReceiptService} sınıf yorumu, AYNI ilke).
 */
@Service
public class PosDayEndService {

    private final PosReceiptRepository posReceiptRepository;
    private final PosReceiptItemRepository posReceiptItemRepository;
    private final PosReceiptService posReceiptService;
    private final SalesInvoiceController salesInvoiceController;
    private final SalesInvoiceService salesInvoiceService;
    private final CustomerRepository customerRepository;

    public PosDayEndService(PosReceiptRepository posReceiptRepository,
            PosReceiptItemRepository posReceiptItemRepository, PosReceiptService posReceiptService,
            SalesInvoiceController salesInvoiceController, SalesInvoiceService salesInvoiceService,
            CustomerRepository customerRepository) {
        this.posReceiptRepository = posReceiptRepository;
        this.posReceiptItemRepository = posReceiptItemRepository;
        this.posReceiptService = posReceiptService;
        this.salesInvoiceController = salesInvoiceController;
        this.salesInvoiceService = salesInvoiceService;
        this.customerRepository = customerRepository;
    }

    public record DayEndResult(Long invoiceId, String invoiceNumber, int receiptCount,
            BigDecimal total, BigDecimal cash, BigDecimal card, BigDecimal vat) {}

    /** Ön izleme (fatura üretmeden): kaç fiş / toplam. */
    public DayEndPreview preview(Long companyId, Long warehouseId, Long registerId, LocalDate date) {
        List<PosReceipt> pending = pending(companyId, warehouseId, registerId, date);
        BigDecimal total = pending.stream().map(PosReceipt::getGrandTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal cash = pending.stream().map(PosReceipt::getCashAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal card = pending.stream().map(PosReceipt::getCardAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal vat = pending.stream().map(PosReceipt::getVatTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new DayEndPreview(pending.size(), total, cash, card, vat);
    }

    public record DayEndPreview(int receiptCount, BigDecimal total, BigDecimal cash, BigDecimal card, BigDecimal vat) {}

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    @Transactional
    public DayEndResult run(Long companyId, Long warehouseId, Long registerId, LocalDate date, Long userId) {
        // Aynı kapsam için eşzamanlı iki gün sonu (iki sunucu/iki kullanıcı) sıraya girer; ikinci koşu, birincinin faturalayıp
        // işaretlediği fişleri görmez ve "faturalanmamış fiş yok" ile durur → çift fatura oluşmaz.
        entityManager.createNativeQuery("select 1 from (select pg_advisory_xact_lock(?1)) t")
                .setParameter(1, java.util.Objects.hash("POS_DAY_END", companyId, warehouseId, registerId, date))
                .getSingleResult();
        List<PosReceipt> pending = pending(companyId, warehouseId, registerId, date);
        if (pending.isEmpty()) {
            throw new BusinessRuleViolationException("Bu tarih/kapsam için faturalanmamış fiş bulunamadı.");
        }
        Long retailCustomerId = customerRepository.findFirstByCompanyIdAndRetailDefaultTrueAndIsDeletedFalse(companyId)
                .map(com.serp.domain.sales.Customer::getId)
                .orElseThrow(() -> new BusinessRuleViolationException(
                        "Nihai Tüketici carisi işaretli değil. Müşteri kartında 'Nihai Tüketici (perakende) carisi' seçeneğini işaretleyin."));

        // kalemleri (productId, birim fiyat, KDV oranı) bazında konsolide et
        record Key(Long productId, String unitPrice, String vatRate) {}
        Map<Key, InvoiceItemDto> lines = new LinkedHashMap<>();
        for (PosReceipt r : pending) {
            for (PosReceiptItem it : posReceiptItemRepository.findByReceiptId(r.getId())) {
                BigDecimal qty = it.getQuantity();
                BigDecimal effUnit = it.getNetAmount().divide(qty, 4, RoundingMode.HALF_UP);
                BigDecimal vatRate = it.getVatRate();
                Key key = new Key(it.getProductId(), effUnit.toPlainString(), vatRate.toPlainString());
                InvoiceItemDto line = lines.get(key);
                if (line == null) {
                    line = new InvoiceItemDto();
                    line.setProductId(it.getProductId());
                    line.setUnitPrice(effUnit);
                    line.setVatRate(vatRate);
                    line.setQuantity(BigDecimal.ZERO);
                    lines.put(key, line);
                }
                line.setQuantity(line.getQuantity().add(qty));
            }
        }

        InvoiceDto dto = new InvoiceDto();
        dto.setCustomerId(retailCustomerId);
        // bkz. test.md STK-01 - warehouse_id V210 ile zorunlu oldu; bu servis zaten kendi
        // parametresi olarak bir depo alıyordu ama üretilen faturaya hiç yazmıyordu (ayrı,
        // gerçek bir kaynak - Gün Sonu Z-Raporu faturaları da depo'suz kalıyordu).
        dto.setWarehouseId(warehouseId);
        dto.setInvoiceDate(date);
        // Tahsilat (nakit/kart) fiş kesilirken zaten kasaya işlendi; peşin fatura ikinci tahsilat üretmesin.
        dto.setPaymentType("CREDIT");
        dto.setSource("POS");
        dto.setInvoiceProfile("EARSIV");
        dto.setInvoiceType("SATIS");
        dto.setNotes("Gün Sonu (Z-Raporu) - " + date + " - " + pending.size() + " fiş");
        dto.setItems(new ArrayList<>(lines.values()));

        InvoiceDto created = salesInvoiceController.create(dto);
        salesInvoiceService.approve(created.getId(), userId);

        for (PosReceipt r : pending) {
            posReceiptService.linkInvoice(companyId, r.getId(), created.getId());
            r.setIsDayEnded(true);
            posReceiptRepository.save(r);
        }

        BigDecimal total = pending.stream().map(PosReceipt::getGrandTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal cash = pending.stream().map(PosReceipt::getCashAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal card = pending.stream().map(PosReceipt::getCardAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal vat = pending.stream().map(PosReceipt::getVatTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new DayEndResult(created.getId(), created.getInvoiceNumber(), pending.size(), total, cash, card, vat);
    }

    private List<PosReceipt> pending(Long companyId, Long warehouseId, Long registerId, LocalDate date) {
        return posReceiptRepository.findPendingForDayEnd(
                companyId, date.atStartOfDay(), date.plusDays(1).atStartOfDay(), warehouseId, registerId);
    }
}
