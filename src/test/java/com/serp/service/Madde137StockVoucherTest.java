package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockVoucher;
import com.serp.domain.inventory.StockVoucherItem;
import com.serp.domain.inventory.StockVoucherStatus;
import com.serp.domain.inventory.StockVoucherType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.repository.ConsignmentBalanceRepository;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.WarehouseRepository;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 137 - Merkezi Stok Fişleri Konsolu (Voucher Engine). TASLAK etkisizliği,
 * onayda atomik stok + parametrik yevmiye, iptalde ters kayıt, Sayım Paneli entegrasyonu.
 */
@SpringBootTest
@Transactional
class Madde137StockVoucherTest {

    private static final Long COMPANY = 1L;
    private static final Long USER = 1L;

    @Autowired StockVoucherService voucherService;
    @Autowired AccountRoleService accountRoleService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired JournalEntryRepository journalEntryRepository;
    @Autowired ConsignmentBalanceRepository consignmentBalanceRepository;
    @Autowired DeliveryNoteRepository deliveryNoteRepository;

    private long seq = System.nanoTime() % 100000;

    private Product product(BigDecimal stock) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M137-" + (seq++));
        p.setProductName("M137 Ürün");
        p.setUnit("ADET");
        p.setCurrentStock(stock);
        p.setMovingAvgCost(new BigDecimal("10"));
        p.setPurchasePrice(new BigDecimal("10"));
        p.setPurchaseVatRate(new BigDecimal("20"));
        return productRepository.save(p);
    }

    private Warehouse warehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("M137 Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(w);
    }

    private StockVoucherItem item(Long productId, String qty) {
        StockVoucherItem it = new StockVoucherItem();
        it.setProductId(productId);
        it.setQuantity(new BigDecimal(qty));
        return it;
    }

    private BigDecimal stockOf(Long productId) {
        return productRepository.findById(productId).orElseThrow().getCurrentStock();
    }

    @Test
    void draft_has_no_stock_or_journal_effect() {
        Product p = product(new BigDecimal("100"));
        Warehouse w = warehouse();
        StockVoucher draft = new StockVoucher();
        draft.setVoucherType(StockVoucherType.SCRAP);
        draft.setDirection("OUT");
        draft.setWarehouseId(w.getId());
        draft.setReasonCode("FIRE");

        StockVoucher saved = voucherService.create(COMPANY, USER, draft, List.of(item(p.getId(), "10")));

        assertThat(saved.getStatus()).isEqualTo(StockVoucherStatus.DRAFT);
        assertThat(saved.getVoucherNo()).startsWith("FIRE-");
        assertThat(saved.getJournalEntryId()).isNull();
        assertThat(stockOf(p.getId())).isEqualByComparingTo("100");

        voucherService.delete(COMPANY, saved.getId());
        assertThat(stockOf(p.getId())).isEqualByComparingTo("100");
    }

    /** Taslak düzenleme (PUT) regresyonu: eskiden kalemler önce toplu JPQL DELETE ile, sonra orphanRemoval ile
     * İKİ KEZ silinmeye çalışılıyor, "Row was updated or deleted by another transaction" (409 OPTIMISTIC_LOCK)
     * dönüyordu - hiçbir taslak stok fişi düzenlenemiyor, "Onayla & İşle" düzenleme ekranında hep başarısızdı. */
    @Test
    void draft_update_replacesItems_thenApproveUsesNewItems() {
        Product p1 = product(new BigDecimal("100"));
        Product p2 = product(new BigDecimal("50"));
        Warehouse w = warehouse();
        StockVoucher draft = new StockVoucher();
        draft.setVoucherType(StockVoucherType.SCRAP);
        draft.setDirection("OUT");
        draft.setWarehouseId(w.getId());
        draft.setReasonCode("FIRE");
        StockVoucher v = voucherService.create(COMPANY, USER, draft, List.of(item(p1.getId(), "10")));

        StockVoucher patch = new StockVoucher();
        patch.setVoucherType(StockVoucherType.SCRAP);
        patch.setDirection("OUT");
        patch.setWarehouseId(w.getId());
        patch.setReasonCode("BOZULMA");
        StockVoucher updated = voucherService.update(COMPANY, v.getId(), patch,
                List.of(item(p1.getId(), "3"), item(p2.getId(), "4")));

        assertThat(updated.getReasonCode()).isEqualTo("BOZULMA");
        assertThat(updated.getItems()).extracting(StockVoucherItem::getQuantity)
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactlyInAnyOrder(new BigDecimal("3"), new BigDecimal("4"));

        voucherService.approve(COMPANY, v.getId(), USER);
        assertThat(stockOf(p1.getId())).isEqualByComparingTo("97");
        assertThat(stockOf(p2.getId())).isEqualByComparingTo("46");
    }

    @Test
    void scrap_approve_reducesStock_andPostsBalancedJournal_withVatAdjustment() {
        Product p = product(new BigDecimal("100"));
        Warehouse w = warehouse();
        StockVoucher draft = new StockVoucher();
        draft.setVoucherType(StockVoucherType.SCRAP);
        draft.setDirection("OUT");
        draft.setWarehouseId(w.getId());
        draft.setReasonCode("BOZULMA");
        draft.setVatAdjustment(true);

        StockVoucher v = voucherService.create(COMPANY, USER, draft, List.of(item(p.getId(), "10")));
        StockVoucher approved = voucherService.approve(COMPANY, v.getId(), USER);

        assertThat(approved.getStatus()).isEqualTo(StockVoucherStatus.APPROVED);
        assertThat(stockOf(p.getId())).isEqualByComparingTo("90");
        assertThat(approved.getTotalCost()).isEqualByComparingTo("100.00");
        assertThat(approved.getTotalVatAdjustment()).isEqualByComparingTo("20.00");

        JournalEntry e = journalEntryRepository.findById(approved.getJournalEntryId()).orElseThrow();
        List<JournalEntryLine> lines = e.getLines();
        BigDecimal debit = lines.stream().map(JournalEntryLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = lines.stream().map(JournalEntryLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debit).isEqualByComparingTo(credit).isEqualByComparingTo("120.00");
        assertThat(lines).anyMatch(l -> "689.05".equals(l.getAccountCode()) && l.getDebit().compareTo(new BigDecimal("100")) == 0);
        assertThat(lines).anyMatch(l -> "153.01".equals(l.getAccountCode()) && l.getCredit().compareTo(new BigDecimal("100")) == 0);
        assertThat(lines).anyMatch(l -> accountRoleService.require(1L, com.serp.domain.accounting.AccountRole.STOCK_SCRAP_VAT_OFFSET).equals(l.getAccountCode()) && l.getCredit().compareTo(new BigDecimal("20")) == 0);
    }

    @Test
    void scrap_cancel_reversesStock_andPostsReversalJournal() {
        Product p = product(new BigDecimal("50"));
        Warehouse w = warehouse();
        StockVoucher draft = new StockVoucher();
        draft.setVoucherType(StockVoucherType.SCRAP);
        draft.setDirection("OUT");
        draft.setWarehouseId(w.getId());
        draft.setReasonCode("FIRE");

        StockVoucher v = voucherService.approve(COMPANY, voucherService.create(COMPANY, USER, draft,
                List.of(item(p.getId(), "5"))).getId(), USER);
        assertThat(stockOf(p.getId())).isEqualByComparingTo("45");

        StockVoucher cancelled = voucherService.cancel(COMPANY, v.getId(), USER);
        assertThat(cancelled.getStatus()).isEqualTo(StockVoucherStatus.CANCELLED);
        assertThat(stockOf(p.getId())).isEqualByComparingTo("50");
        assertThat(cancelled.getReversalJournalEntryId()).isNotNull();

        JournalEntry rev = journalEntryRepository.findById(cancelled.getReversalJournalEntryId()).orElseThrow();
        BigDecimal debit = rev.getLines().stream().map(JournalEntryLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = rev.getLines().stream().map(JournalEntryLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debit).isEqualByComparingTo(credit);
        assertThat(rev.getLines()).anyMatch(l -> "153.01".equals(l.getAccountCode()) && l.getDebit().signum() > 0);
    }

    @Test
    void transfer_approve_movesStockBetweenWarehouses_withoutJournal() {
        Product p = product(new BigDecimal("30"));
        Warehouse src = warehouse();
        Warehouse dst = warehouse();
        StockVoucher draft = new StockVoucher();
        draft.setVoucherType(StockVoucherType.TRANSFER);
        draft.setSourceWarehouseId(src.getId());
        draft.setTargetWarehouseId(dst.getId());

        StockVoucher approved = voucherService.approve(COMPANY, voucherService.create(COMPANY, USER, draft,
                List.of(item(p.getId(), "12"))).getId(), USER);

        assertThat(approved.getStatus()).isEqualTo(StockVoucherStatus.APPROVED);
        // net stok değişmez (bir depodan çıkıp diğerine girer)
        assertThat(stockOf(p.getId())).isEqualByComparingTo("30");
        assertThat(approved.getJournalEntryId()).isNull();
    }

    @Test
    void opening_in_approve_increasesStock_andPostsJournal() {
        Product p = product(BigDecimal.ZERO);
        Warehouse w = warehouse();
        StockVoucher draft = new StockVoucher();
        draft.setVoucherType(StockVoucherType.OPENING);
        draft.setDirection("IN");
        draft.setWarehouseId(w.getId());
        StockVoucherItem it = item(p.getId(), "40");
        it.setUnitCost(new BigDecimal("10"));

        StockVoucher approved = voucherService.approve(COMPANY, voucherService.create(COMPANY, USER, draft,
                List.of(it)).getId(), USER);

        assertThat(stockOf(p.getId())).isEqualByComparingTo("40");
        JournalEntry e = journalEntryRepository.findById(approved.getJournalEntryId()).orElseThrow();
        assertThat(e.getLines()).anyMatch(l -> "153.01".equals(l.getAccountCode()) && l.getDebit().compareTo(new BigDecimal("400")) == 0);
        assertThat(e.getLines()).anyMatch(l -> "500.01".equals(l.getAccountCode()) && l.getCredit().compareTo(new BigDecimal("400")) == 0);
    }

    @Test
    void countDiffs_fromSayimPanel_createDraftVouchers_thenApproveAppliesStockAndJournal() {
        Product deficit = product(new BigDecimal("100"));
        Product surplus = product(new BigDecimal("100"));
        Warehouse w = warehouse();

        List<StockVoucher> created = voucherService.createFromCountDiffs(COMPANY, USER, 999_001L + seq, w.getId(),
                "SAY-TEST-" + (seq++),
                List.of(new StockVoucherService.CountDiffLine(deficit.getId(), new BigDecimal("7"), new BigDecimal("10"))),
                List.of(new StockVoucherService.CountDiffLine(surplus.getId(), new BigDecimal("3"), new BigDecimal("10"))));

        assertThat(created).hasSize(2);
        assertThat(created).allMatch(v -> v.getStatus() == StockVoucherStatus.DRAFT);
        assertThat(created).allMatch(v -> v.getVoucherType() == StockVoucherType.COUNT_DIFF);
        // TASLAK: stok değişmemiş
        assertThat(stockOf(deficit.getId())).isEqualByComparingTo("100");
        assertThat(stockOf(surplus.getId())).isEqualByComparingTo("100");

        StockVoucher deficitVoucher = created.stream().filter(v -> "OUT".equals(v.getDirection())).findFirst().orElseThrow();
        StockVoucher surplusVoucher = created.stream().filter(v -> "IN".equals(v.getDirection())).findFirst().orElseThrow();

        StockVoucher approvedDeficit = voucherService.approve(COMPANY, deficitVoucher.getId(), USER);
        StockVoucher approvedSurplus = voucherService.approve(COMPANY, surplusVoucher.getId(), USER);

        assertThat(stockOf(deficit.getId())).isEqualByComparingTo("93");
        assertThat(stockOf(surplus.getId())).isEqualByComparingTo("103");
        assertThat(approvedDeficit.getJournalEntryId()).isNotNull();
        assertThat(approvedSurplus.getJournalEntryId()).isNotNull();

        JournalEntry surplusJournal = journalEntryRepository.findById(approvedSurplus.getJournalEntryId()).orElseThrow();
        assertThat(surplusJournal.getLines()).anyMatch(l -> "397.01".equals(l.getAccountCode()) && l.getCredit().signum() > 0);
        JournalEntry deficitJournal = journalEntryRepository.findById(approvedDeficit.getJournalEntryId()).orElseThrow();
        assertThat(deficitJournal.getLines()).anyMatch(l -> "197.01".equals(l.getAccountCode()) && l.getDebit().signum() > 0);
        assertThat(deficitJournal.getLines()).noneMatch(l -> "689.05".equals(l.getAccountCode()));
    }

    @Test
    void consignment_out_approve_updatesBalance_andCreatesDeliveryNote() {
        Product p = product(new BigDecimal("60"));
        Warehouse w = warehouse();
        StockVoucher draft = new StockVoucher();
        draft.setVoucherType(StockVoucherType.CONSIGNMENT);
        draft.setDirection("OUT");
        draft.setWarehouseId(w.getId());
        draft.setPartyType("CUSTOMER");
        draft.setPartyId(1L);

        StockVoucher approved = voucherService.approve(COMPANY, voucherService.create(COMPANY, USER, draft,
                List.of(item(p.getId(), "8"))).getId(), USER);

        assertThat(stockOf(p.getId())).isEqualByComparingTo("52");
        // test.md STK-05 - konsinye maliyeti artık nazım hesaplara yazılır (eskiden yevmiye yoktu).
        assertThat(approved.getJournalEntryId()).isNotNull();
        assertThat(journalEntryRepository.findById(approved.getJournalEntryId()).orElseThrow().getSourceEvent())
                .isEqualTo(com.serp.domain.accounting.PostingEventType.STOCK_VOUCHER_CONSIGNMENT_APPROVED);
        assertThat(approved.getDeliveryNoteId()).isNotNull();
        assertThat(deliveryNoteRepository.findById(approved.getDeliveryNoteId())).isPresent();
        assertThat(consignmentBalanceRepository
                .findByCompanyIdAndDirectionAndPartyTypeAndPartyIdAndProductId(COMPANY, "OUT", "CUSTOMER", 1L, p.getId())
                .orElseThrow().getQtyOnHand()).isEqualByComparingTo("8");
    }

    @Test
    void approvedVoucher_cannotBeEditedOrDeleted() {
        Product p = product(new BigDecimal("20"));
        Warehouse w = warehouse();
        StockVoucher draft = new StockVoucher();
        draft.setVoucherType(StockVoucherType.SCRAP);
        draft.setDirection("OUT");
        draft.setWarehouseId(w.getId());
        draft.setReasonCode("FIRE");
        StockVoucher approved = voucherService.approve(COMPANY, voucherService.create(COMPANY, USER, draft,
                List.of(item(p.getId(), "2"))).getId(), USER);

        org.junit.jupiter.api.Assertions.assertThrows(RuntimeException.class,
                () -> voucherService.delete(COMPANY, approved.getId()));
    }
}
