package com.serp.service;

import com.serp.domain.common.Direction;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteStatus;
import com.serp.repository.DeliveryNoteRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * bkz. PROGRESS madde 135 BÖLÜM E ([TC-EKRAN-020]) - Dönem Sonu Toplu Faturalama:
 * tarih aralığındaki faturalanmamış (OPEN) satış irsaliyeleri müşteri + depo bazında
 * gruplanır, her grup için {@link DeliveryNoteToInvoiceService#convertToSalesInvoice} ile
 * TEK fatura üretilir. Ön izleme (dryRun) + gerçek üretim.
 */
@Service
public class PeriodEndBulkInvoiceService {

    private final DeliveryNoteRepository deliveryNoteRepository;
    private final DeliveryNoteToInvoiceService deliveryNoteToInvoiceService;

    public PeriodEndBulkInvoiceService(DeliveryNoteRepository deliveryNoteRepository,
            DeliveryNoteToInvoiceService deliveryNoteToInvoiceService) {
        this.deliveryNoteRepository = deliveryNoteRepository;
        this.deliveryNoteToInvoiceService = deliveryNoteToInvoiceService;
    }

    public record GroupPreview(Long partyId, Long warehouseId, int deliveryNoteCount, List<Long> deliveryNoteIds) {}

    public record ResultRow(Long partyId, Long warehouseId, Long invoiceId, String invoiceNumber, int deliveryNoteCount, String error) {}

    /** Ön izleme: hangi cari/depo için kaç irsaliyeden 1 fatura üretilecek. */
    public List<GroupPreview> preview(Long companyId, LocalDate from, LocalDate to) {
        List<GroupPreview> out = new ArrayList<>();
        groupOpenDeliveryNotes(companyId, from, to).forEach((key, ids) ->
                out.add(new GroupPreview(key.partyId(), key.warehouseId(), ids.size(), ids)));
        return out;
    }

    /** Gerçek üretim: her grup {@link DeliveryNoteToInvoiceService#convertToSalesInvoice}'in
     * kendi (@Transactional) sınırında işlenir - bir grubun hatası diğerlerini engellemez. */
    public List<ResultRow> run(Long companyId, LocalDate from, LocalDate to, LocalDate invoiceDate) {
        List<ResultRow> results = new ArrayList<>();
        Map<GroupKey, List<Long>> groups = groupOpenDeliveryNotes(companyId, from, to);
        for (Map.Entry<GroupKey, List<Long>> e : groups.entrySet()) {
            try {
                var invoice = deliveryNoteToInvoiceService.convertToSalesInvoice(e.getValue(), invoiceDate);
                results.add(new ResultRow(e.getKey().partyId(), e.getKey().warehouseId(),
                        invoice.getId(), invoice.getInvoiceNumber(), e.getValue().size(), null));
            } catch (RuntimeException ex) {
                results.add(new ResultRow(e.getKey().partyId(), e.getKey().warehouseId(),
                        null, null, e.getValue().size(), ex.getMessage()));
            }
        }
        return results;
    }

    private record GroupKey(Long partyId, Long warehouseId) {}

    private Map<GroupKey, List<Long>> groupOpenDeliveryNotes(Long companyId, LocalDate from, LocalDate to) {
        List<DeliveryNote> open = deliveryNoteRepository
                .findByCompanyIdAndDirectionAndStatusAndIsDeletedFalseAndDeliveryDateBetween(
                        companyId, Direction.SALES, DeliveryNoteStatus.OPEN, from, to);
        Map<GroupKey, List<Long>> groups = new LinkedHashMap<>();
        for (DeliveryNote dn : open) {
            if (dn.getPartyId() == null || dn.getWarehouseId() == null) {
                continue;
            }
            groups.computeIfAbsent(new GroupKey(dn.getPartyId(), dn.getWarehouseId()), k -> new ArrayList<>())
                    .add(dn.getId());
        }
        return groups;
    }
}
