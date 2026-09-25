package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.accounting.AccountRole;
import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockVoucher;
import com.serp.domain.inventory.StockVoucherItem;
import com.serp.domain.inventory.StockVoucherType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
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
 * Muhasebe Hesap Tanımları - Aşama 2: kodda sabit yazılı hesaplar "rol"e dönüştü. Mevcut şirket (id=1) için
 * migration bugünkü hesapları açık kayıt olarak yazar; rol tanımsızsa belge onayı engellenir; rol değişince
 * sonraki fişler yeni hesaba gider.
 */
@SpringBootTest
@Transactional
class AccountRoleIntegrationTest {

    private static final Long COMPANY = 1L;
    private static final Long USER = 1L;

    @Autowired AccountRoleService roleService;
    @Autowired StockVoucherService voucherService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired JournalEntryRepository journalEntryRepository;
    @Autowired com.serp.repository.AccountRoleAssignmentRepository roleAssignmentRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void migration_seedsEveryRoleForExistingCompanyWithTodaysAccount() {
        // V224/V227 bugünkü hesabı yazar; V236 bunlardan şirket 1'in hesap planında HİÇ olmayan KDV
        // varsayılanlarını (191.20/391.20) şirketin kendi KDV hesabına (191.01/391.01) yönlendirir, eksik
        // bordro hesaplarını (770.01/770.10) hesap planına ekler. Sonuç: her rol kullanılabilir.
        java.util.Set<String> repointed = java.util.Set.of("SMM_INPUT_VAT", "MEAL_TICKET_COMMISSION_VAT", "STOCK_SCRAP_VAT_OFFSET");
        // Dönem sonu rolleri (V257): hesapları kapanış sırasında ensureAccount ile açılır, dev hesap planında henüz olmayabilir.
        java.util.Set<String> onDemand = java.util.Set.of("NET_PROFIT_590", "NET_LOSS_591", "TAX_PROVISION_PAYABLE_370", "PERIOD_RESULT_690");
        for (AccountRole role : AccountRole.values()) {
            if (onDemand.contains(role.name())) {
                continue;
            }
            String expected = repointed.contains(role.name())
                    ? role.getLegacyDefault().substring(0, 3) + ".01"
                    : role.getLegacyDefault();
            assertThat(roleService.require(COMPANY, role))
                    .as("rol %s", role.name())
                    .isEqualTo(expected);
        }
        assertThat(roleService.list(COMPANY)).filteredOn(r -> !onDemand.contains(r.getRoleKey()))
                .noneMatch(r -> Boolean.TRUE.equals(r.getAccountMissingInChart()));
        assertThat(roleService.list(COMPANY)).hasSize(AccountRole.values().length)
                .allMatch(r -> r.getAccountCode() != null);
    }

    @Test
    void openingVoucher_isBlockedWhenCounterpartRoleIsUndefined_thenWorksAfterAssign() {
        roleService.clear(COMPANY, "STOCK_OPENING_COUNTERPART");

        assertThatThrownBy(() -> approveOpening())
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Stok Açılış Karşı Hesabı")
                .hasMessageContaining("Muhasebe Hesap Tanımları");

        roleService.assign(COMPANY, "STOCK_OPENING_COUNTERPART", "500", USER);
        StockVoucher approved = approveOpening();

        JournalEntry e = journalEntryRepository.findById(approved.getJournalEntryId()).orElseThrow();
        assertThat(e.getLines()).anyMatch(l -> "500".equals(l.getAccountCode()) && l.getCredit().compareTo(new BigDecimal("50")) == 0);
        assertThat(e.getLines()).noneMatch(l -> "500.01".equals(l.getAccountCode()));
    }

    @Test
    void require_blocksWhenAssignedAccountIsMissingFromChart_andListFlagsIt() {
        roleAssignmentRepository.findByCompanyIdAndRoleKey(COMPANY, "STOCK_OPENING_COUNTERPART").ifPresent(a -> {
            a.setAccountCode("999.98");
            roleAssignmentRepository.saveAndFlush(a);
        });

        assertThatThrownBy(() -> roleService.require(COMPANY, AccountRole.STOCK_OPENING_COUNTERPART))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("'999.98' hesabı hesap planında bulunamadı")
                .hasMessageContaining("Muhasebe Hesap Tanımları");
        assertThatThrownBy(() -> approveOpening())
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Stok Açılış Karşı Hesabı");
        assertThat(roleService.list(COMPANY)).filteredOn(r -> r.getRoleKey().equals("STOCK_OPENING_COUNTERPART"))
                .singleElement().satisfies(r -> assertThat(r.getAccountMissingInChart()).isTrue());
    }

    @Test
    void assign_rejectsAccountsThatAreNotInTheChart_andUnknownRoles() {
        assertThatThrownBy(() -> roleService.assign(COMPANY, "STOCK_OPENING_COUNTERPART", "999.99", USER))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("hesap planında bulunamadı");
        assertThatThrownBy(() -> roleService.assign(COMPANY, "YOK_BOYLE_ROL", "500.01", USER))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Bilinmeyen hesap rolü");
    }

    @Test
    void newCompany_startsWithNoRoles() {
        // Migration yalnızca MEVCUT şirketlere yazar; olmayan bir şirket için hiçbir rol tanımlı değildir.
        assertThat(roleService.list(987654L)).allMatch(r -> r.getAccountCode() == null);
        assertThatThrownBy(() -> roleService.require(987654L, AccountRole.FX_GAIN))
                .isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    void cancellation_mirrorsTheOriginalEntry_evenIfTheRoleChangedInBetween() {
        StockVoucher approved = approveOpening();
        JournalEntry original = journalEntryRepository.findById(approved.getJournalEntryId()).orElseThrow();
        assertThat(original.getLines()).anyMatch(l -> "500.01".equals(l.getAccountCode()));

        // Arada rol değişir: yeni fişler 500'e gider ama iptal orijinal fişin hesaplarını (500.01) ters çevirmelidir.
        roleService.assign(COMPANY, "STOCK_OPENING_COUNTERPART", "500", USER);
        StockVoucher cancelled = voucherService.cancel(COMPANY, approved.getId(), USER);

        JournalEntry reversal = journalEntryRepository.findById(cancelled.getReversalJournalEntryId()).orElseThrow();
        assertThat(reversal.getReversalOfEntryId()).isEqualTo(original.getId());
        assertThat(reversal.getLines()).anyMatch(l -> "500.01".equals(l.getAccountCode()) && l.getDebit().compareTo(new BigDecimal("50")) == 0);
        assertThat(reversal.getLines()).noneMatch(l -> "500".equals(l.getAccountCode()));
        // Borç/alacak toplamı orijinalle tam karşıt: hesap bazında net sıfır.
        BigDecimal netOn50001 = java.util.stream.Stream.of(original, reversal).flatMap(e -> e.getLines().stream())
                .filter(l -> "500.01".equals(l.getAccountCode()))
                .map(l -> l.getDebit().subtract(l.getCredit())).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(netOn50001).isEqualByComparingTo("0");
    }

    private StockVoucher approveOpening() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("ROLE-" + (seq++));
        p.setProductName("Rol Test Urunu");
        p.setUnit("ADET");
        p.setCurrentStock(BigDecimal.ZERO);
        p.setMovingAvgCost(new BigDecimal("10"));
        p.setPurchasePrice(new BigDecimal("10"));
        p.setPurchaseVatRate(new BigDecimal("20"));
        p = productRepository.save(p);
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("ROLE Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        w = warehouseRepository.save(w);

        StockVoucher draft = new StockVoucher();
        draft.setVoucherType(StockVoucherType.OPENING);
        draft.setDirection("IN");
        draft.setWarehouseId(w.getId());
        StockVoucherItem it = new StockVoucherItem();
        it.setProductId(p.getId());
        it.setQuantity(new BigDecimal("5"));
        it.setUnitCost(new BigDecimal("10"));
        return voucherService.approve(COMPANY, voucherService.create(COMPANY, USER, draft, List.of(it)).getId(), USER);
    }
}
