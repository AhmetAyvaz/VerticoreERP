package com.serp.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.inventory.Product;
import com.serp.domain.user.UserRole;
import com.serp.repository.ProductRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.security.AuthenticatedPrincipal;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

/** bkz. PROGRESS Faz T / T10 - Stok Hareketleri'nde türetilmiş kanal sütunu (POS / sipariş kanalı); bağlanamayan hareket boş kalır. */
@SpringBootTest
@Transactional
class StockMovementChannelTest {

    private static final Long COMPANY = 1L;

    @Autowired StockMovementController controller;
    @Autowired ProductRepository products;
    @Autowired WarehouseRepository warehouses;
    @Autowired JdbcTemplate jdbc;

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void list_derivesChannel_forPosAndLeavesUnlinkedMovementsEmpty() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthenticatedPrincipal(1L, COMPANY, "kanal.test", UserRole.ADMIN, 0L), "x", List.of()));
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("KNL-" + System.nanoTime() % 100000);
        p.setProductName("Kanal Test");
        p.setUnit("ADET");
        p.setSalesPrice(BigDecimal.TEN);
        p.setPurchasePrice(BigDecimal.TEN);
        p.setSalesVatRate(new BigDecimal("20"));
        p.setCurrentStock(BigDecimal.ZERO);
        p.setQtyReserved(BigDecimal.ZERO);
        p.setIsActive(true);
        final Product saved = products.saveAndFlush(p);
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("Kanal Depo " + System.nanoTime() % 100000);
        w.setWarehouseType(WarehouseType.FIXED);
        w = warehouses.saveAndFlush(w);
        for (String type : List.of("POS_CIKIS", "MANUEL", "IRSALIYE_CIKIS")) {
            jdbc.update("INSERT INTO stock_movements (company_id, product_id, warehouse_id, movement_type, quantity_in, quantity_out, movement_date) VALUES (?, ?, ?, ?, 0, 1, now())",
                    COMPANY, saved.getId(), w.getId(), type);
        }
        var rows = controller.list().stream().filter(r -> saved.getId().equals(r.getProductId())).toList();
        assertThat(rows).hasSize(3);
        assertThat(rows).filteredOn(r -> "POS_CIKIS".equals(r.getMovementType())).extracting(r -> r.getSourceChannel()).containsExactly("POS");
        assertThat(rows).filteredOn(r -> "MANUEL".equals(r.getMovementType())).extracting(r -> r.getSourceChannel()).containsExactly((String) null);
        assertThat(rows).filteredOn(r -> "IRSALIYE_CIKIS".equals(r.getMovementType())).extracting(r -> r.getSourceChannel()).containsExactly((String) null); // kaynak belgesi yok
    }
}
