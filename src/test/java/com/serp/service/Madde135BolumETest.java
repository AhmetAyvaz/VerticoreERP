package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.common.Direction;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteStatus;
import com.serp.domain.inventory.Product;
import com.serp.domain.common.PartyType;
import com.serp.domain.settings.DocumentTemplate;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.repository.DocumentTemplateRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.SystemParameterRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** bkz. PROGRESS madde 135 BÖLÜM E - nakit tevsik (VUK 459), kritik stok alarmı parametresi,
 * dönem sonu toplu faturalama gruplama, belge şablonu. */
@SpringBootTest
@Transactional
class Madde135BolumETest {

    private static final Long COMPANY = 1L;

    @Autowired InventoryAnalyticsService inventoryAnalyticsService;
    @Autowired PeriodEndBulkInvoiceService bulkInvoiceService;
    @Autowired ProductRepository productRepository;
    @Autowired com.serp.repository.WarehouseRepository warehouseRepository;
    @Autowired DeliveryNoteRepository deliveryNoteRepository;
    @Autowired DocumentTemplateRepository documentTemplateRepository;
    @Autowired SystemParameterRepository systemParameterRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void cashTevsikPolicy_vuk459() {
        BigDecimal limit = new BigDecimal("7000");
        assertThat(CashTevsikPolicy.evaluate("NAKIT", new BigDecimal("6999.99"), limit, "WARN_AND_ALLOW"))
                .isEqualTo(CashTevsikPolicy.Outcome.OK);
        assertThat(CashTevsikPolicy.evaluate("NAKIT", new BigDecimal("7000"), limit, "WARN_AND_ALLOW"))
                .isEqualTo(CashTevsikPolicy.Outcome.WARN);
        assertThat(CashTevsikPolicy.evaluate("NAKIT", new BigDecimal("9000"), limit, "BLOCK"))
                .isEqualTo(CashTevsikPolicy.Outcome.BLOCK);
        assertThat(CashTevsikPolicy.evaluate("HAVALE_EFT", new BigDecimal("50000"), limit, "BLOCK"))
                .isEqualTo(CashTevsikPolicy.Outcome.OK);
        assertThat(CashTevsikPolicy.evaluate("NAKIT", new BigDecimal("9000"), null, "BLOCK"))
                .isEqualTo(CashTevsikPolicy.Outcome.OK);
    }

    @Test
    void reorderAlerts_respectsCriticalStockAlertEnabledParam() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M135E-" + (seq++));
        p.setProductName("Kritik Stok Test");
        p.setUnit("ADET");
        p.setCurrentStock(new BigDecimal("1"));
        p.setCriticalStockLevel(new BigDecimal("10"));
        p.setQtyReserved(BigDecimal.ZERO);
        p.setQtyOnWay(BigDecimal.ZERO);
        productRepository.saveAndFlush(p);

        setParam("INV_CRITICAL_STOCK_ALERT_ENABLED", "true");
        assertThat(inventoryAnalyticsService.reorderAlerts(COMPANY))
                .anyMatch(r -> r.getProductName() != null && r.getProductName().equals("Kritik Stok Test"));

        setParam("INV_CRITICAL_STOCK_ALERT_ENABLED", "false");
        assertThat(inventoryAnalyticsService.reorderAlerts(COMPANY)).isEmpty();
    }

    @Test
    void periodEndBulkInvoice_groupsOpenDeliveryNotesByPartyAndWarehouse() {
        long tag = seq++;
        LocalDate day = LocalDate.of(2033, 5, 10);
        com.serp.domain.inventory.Warehouse wh = new com.serp.domain.inventory.Warehouse();
        wh.setCompanyId(COMPANY);
        wh.setWarehouseName("Toplu Fatura Deposu " + tag);
        wh.setWarehouseType(com.serp.domain.inventory.WarehouseType.FIXED);
        Long whId = warehouseRepository.saveAndFlush(wh).getId();
        persistDeliveryNote(1000L + tag, whId, day);
        persistDeliveryNote(1000L + tag, whId, day.plusDays(1)); // aynı cari+depo → tek grup, 2 irsaliye
        persistDeliveryNote(2000L + tag, whId, day);             // farklı cari → ayrı grup

        var preview = bulkInvoiceService.preview(COMPANY, LocalDate.of(2033, 5, 1), LocalDate.of(2033, 5, 31));
        var mine = preview.stream()
                .filter(g -> g.partyId().equals(1000L + tag) || g.partyId().equals(2000L + tag))
                .toList();
        assertThat(mine).hasSize(2);
        assertThat(mine.stream().filter(g -> g.partyId().equals(1000L + tag)).findFirst().orElseThrow().deliveryNoteCount())
                .isEqualTo(2);
    }

    @Test
    void documentTemplate_seededPerCompanyAndDocType() {
        assertThat(documentTemplateRepository.findByCompanyIdAndDocType(COMPANY, "SALES_INVOICE")).isPresent();
        DocumentTemplate t = documentTemplateRepository.findByCompanyIdAndDocType(COMPANY, "SALES_INVOICE").orElseThrow();
        t.setKvkkText("KVKK aydınlatma metni");
        t.setPrimaryColor("#123456");
        DocumentTemplate saved = documentTemplateRepository.saveAndFlush(t);
        assertThat(saved.getKvkkText()).isEqualTo("KVKK aydınlatma metni");
        assertThat(saved.getPrimaryColor()).isEqualTo("#123456");
    }

    private void persistDeliveryNote(Long partyId, Long warehouseId, LocalDate date) {
        DeliveryNote dn = new DeliveryNote();
        dn.setCompanyId(COMPANY);
        dn.setDirection(Direction.SALES);
        dn.setDeliveryNoteNumber("M135E-DN-" + (seq++));
        dn.setPartyType(PartyType.CUSTOMER);
        dn.setPartyId(partyId);
        dn.setWarehouseId(warehouseId);
        dn.setDeliveryDate(date);
        dn.setStatus(DeliveryNoteStatus.OPEN);
        deliveryNoteRepository.saveAndFlush(dn);
    }

    private void setParam(String key, String value) {
        systemParameterRepository.findByCompanyIdAndParamKey(COMPANY, key).ifPresentOrElse(
                sp -> { sp.setParamValue(value); systemParameterRepository.saveAndFlush(sp); },
                () -> {
                    com.serp.domain.parameter.SystemParameter sp = new com.serp.domain.parameter.SystemParameter();
                    sp.setCompanyId(COMPANY);
                    sp.setParamKey(key);
                    sp.setParamValue(value);
                    sp.setDataType(com.serp.domain.parameter.ParameterDataType.BOOLEAN);
                    sp.setModule("INVENTORY");
                    systemParameterRepository.saveAndFlush(sp);
                });
    }
}
