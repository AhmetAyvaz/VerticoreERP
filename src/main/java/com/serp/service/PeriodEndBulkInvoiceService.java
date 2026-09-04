package com.serp.service;

import com.serp.domain.common.Direction;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.deliverynote.DeliveryNoteStatus;
import com.serp.repository.CustomerRepository;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.repository.WarehouseRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * bkz. PROGRESS madde 135 BÖLÜM E ([TC-EKRAN-020]) + madde 136 MODÜL 1 - Dönem Sonu Toplu
 * Faturalama: tarih aralığındaki faturalanmamış (OPEN) satış irsaliyeleri müşteri + depo bazında
 * gruplanır, her grup için {@link DeliveryNoteToInvoiceService#convertToSalesInvoice} ile TEK
 * fatura üretilir. Ön izleme + gerçek üretim; seçili gruplar / cari-depo bilgisi çözümlenmiş
 * (ham ID gösterilmez).
 */
@Service
public class PeriodEndBulkInvoiceService {

    private final DeliveryNoteRepository deliveryNoteRepository;
    private final DeliveryNoteToInvoiceService deliveryNoteToInvoiceService;
    private final CustomerRepository customerRepository;
    private final WarehouseRepository warehouseRepository;

    public PeriodEndBulkInvoiceService(DeliveryNoteRepository deliveryNoteRepository,
            DeliveryNoteToInvoiceService deliveryNoteToInvoiceService,
            CustomerRepository customerRepository, WarehouseRepository warehouseRepository) {
        this.deliveryNoteRepository = deliveryNoteRepository;
        this.deliveryNoteToInvoiceService = deliveryNoteToInvoiceService;
        this.customerRepository = customerRepository;
        this.warehouseRepository = warehouseRepository;
    }

    public record NoteRef(Long id, String number, BigDecimal estimatedTotal) {}

    public record GroupPreview(Long partyId, String partyName, String partyCode,
            Long warehouseId, String warehouseName, String warehouseCode,
            int deliveryNoteCount, BigDecimal estimatedTotal, List<NoteRef> notes) {}

    public record ResultRow(Long partyId, String partyName, Long warehouseId, String warehouseName,
            Long invoiceId, String invoiceNumber, int deliveryNoteCount, String error) {}

    public record GroupSelector(Long partyId, Long warehouseId) {}

    /** Ön izleme: hangi cari/depo için kaç irsaliyeden 1 fatura üretilecek (çözümlenmiş isim/kod). */
    public List<GroupPreview> preview(Long companyId, LocalDate from, LocalDate to) {
        Map<Long, String[]> customers = customerRepository.findByCompanyIdAndIsDeletedFalse(companyId).stream()
                .collect(Collectors.toMap(c -> c.getId(), c -> new String[] {c.getCompanyName(), c.getCustomerCode()}, (a, b) -> a));
        Map<Long, String[]> warehouses = warehouseRepository.findByCompanyIdAndIsDeletedFalse(companyId).stream()
                .collect(Collectors.toMap(w -> w.getId(), w -> new String[] {w.getWarehouseName(), w.getWarehouseCode()}, (a, b) -> a));

        List<GroupPreview> out = new ArrayList<>();
        groupOpenDeliveryNotes(companyId, from, to).forEach((key, notes) -> {
            String[] c = customers.getOrDefault(key.partyId(), new String[] {"Cari #" + key.partyId(), null});
            String[] w = warehouses.getOrDefault(key.warehouseId(), new String[] {"Depo #" + key.warehouseId(), null});
            BigDecimal total = notes.stream().map(NoteRef::estimatedTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
            out.add(new GroupPreview(key.partyId(), c[0], c[1], key.warehouseId(), w[0], w[1],
                    notes.size(), total, notes));
        });
        return out;
    }

    /** Gerçek üretim. `selectors` null/boş → tüm gruplar; dolu → yalnız seçili (partyId,warehouseId) grupları. */
    public List<ResultRow> run(Long companyId, LocalDate from, LocalDate to, LocalDate invoiceDate,
            List<GroupSelector> selectors) {
        Set<GroupSelector> filter = selectors == null || selectors.isEmpty() ? null : Set.copyOf(selectors);
        Map<Long, String> customerNames = customerRepository.findByCompanyIdAndIsDeletedFalse(companyId).stream()
                .collect(Collectors.toMap(c -> c.getId(), c -> c.getCompanyName(), (a, b) -> a));
        Map<Long, String> warehouseNames = warehouseRepository.findByCompanyIdAndIsDeletedFalse(companyId).stream()
                .collect(Collectors.toMap(w -> w.getId(), w -> w.getWarehouseName(), (a, b) -> a));

        List<ResultRow> results = new ArrayList<>();
        for (Map.Entry<GroupKey, List<NoteRef>> e : groupOpenDeliveryNotes(companyId, from, to).entrySet()) {
            GroupKey key = e.getKey();
            if (filter != null && !filter.contains(new GroupSelector(key.partyId(), key.warehouseId()))) {
                continue;
            }
            List<Long> ids = e.getValue().stream().map(NoteRef::id).toList();
            String cName = customerNames.getOrDefault(key.partyId(), "Cari #" + key.partyId());
            String wName = warehouseNames.getOrDefault(key.warehouseId(), "Depo #" + key.warehouseId());
            try {
                var invoice = deliveryNoteToInvoiceService.convertToSalesInvoice(ids, invoiceDate);
                results.add(new ResultRow(key.partyId(), cName, key.warehouseId(), wName,
                        invoice.getId(), invoice.getInvoiceNumber(), ids.size(), null));
            } catch (RuntimeException ex) {
                results.add(new ResultRow(key.partyId(), cName, key.warehouseId(), wName,
                        null, null, ids.size(), ex.getMessage()));
            }
        }
        return results;
    }

    private record GroupKey(Long partyId, Long warehouseId) {}

    private Map<GroupKey, List<NoteRef>> groupOpenDeliveryNotes(Long companyId, LocalDate from, LocalDate to) {
        List<DeliveryNote> open = deliveryNoteRepository
                .findByCompanyIdAndDirectionAndStatusAndIsDeletedFalseAndDeliveryDateBetween(
                        companyId, Direction.SALES, DeliveryNoteStatus.OPEN, from, to);
        Map<GroupKey, List<NoteRef>> groups = new LinkedHashMap<>();
        for (DeliveryNote dn : open) {
            if (dn.getPartyId() == null || dn.getWarehouseId() == null) {
                continue;
            }
            BigDecimal est = BigDecimal.ZERO;
            for (DeliveryNoteItem it : dn.getItems() == null ? List.<DeliveryNoteItem>of() : dn.getItems()) {
                BigDecimal qty = it.getQuantity() == null ? BigDecimal.ZERO : it.getQuantity();
                BigDecimal price = it.getUnitPrice() == null ? BigDecimal.ZERO : it.getUnitPrice();
                est = est.add(qty.multiply(price));
            }
            groups.computeIfAbsent(new GroupKey(dn.getPartyId(), dn.getWarehouseId()), k -> new ArrayList<>())
                    .add(new NoteRef(dn.getId(), dn.getDeliveryNoteNumber(), est));
        }
        return groups;
    }
}
