package com.serp.service;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.common.Direction;
import com.serp.domain.common.PartyType;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.inventory.Product;
import com.serp.domain.order.PurchaseOffer;
import com.serp.domain.order.PurchaseOrder;
import com.serp.domain.order.SalesOffer;
import com.serp.domain.order.SalesOrder;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.PurchaseInvoiceItem;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.wms.WmsDocumentRelation;
import com.serp.domain.wms.WmsInboundHeader;
import com.serp.domain.wms.WmsInboundItem;
import com.serp.domain.wms.WmsOutboundHeader;
import com.serp.domain.wms.WmsOutboundItem;
import com.serp.repository.*;
import com.serp.web.dto.DocumentChainDto;
import com.serp.web.dto.RelatedDocumentDto;
import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 118 - "Bağlı Belgeler" evrak zinciri çözümleyici. Herhangi bir belgeden
 * (Teklif / Sipariş / İrsaliye / Fatura / Yevmiye) başlayarak, madde 116'da kurulan join
 * tabloları (`sales_offer_orders`, `sales_order_delivery_notes`, `sales_order_invoices`,
 * `invoice_delivery_notes` + satın alma karşılıkları) ve `journal_entries.source_event`
 * üzerinden BFS ile TÜM bağlı belgeleri toplar.
 *
 * <p>Çoklu ilişkiyi (1 Fatura ← N İrsaliye, 1 İrsaliye ← N Sipariş, N Sipariş ← N Teklif)
 * doğal olarak destekler - join tablolarının hepsi zaten M:N bileşik anahtarlıdır.
 */
@Service
public class DocumentChainService {

    public static final String SALES_OFFER = "SALES_OFFER";
    public static final String PURCHASE_OFFER = "PURCHASE_OFFER";
    public static final String SALES_ORDER = "SALES_ORDER";
    public static final String PURCHASE_ORDER = "PURCHASE_ORDER";
    public static final String DELIVERY_NOTE = "DELIVERY_NOTE";
    public static final String SALES_INVOICE = "SALES_INVOICE";
    public static final String PURCHASE_INVOICE = "PURCHASE_INVOICE";
    public static final String JOURNAL_ENTRY = "JOURNAL_ENTRY";
    /** bkz. PROGRESS madde 141 - WMS Mal Kabul/Sevkiyat fişleri (additive - mevcut 8 türe KARDEŞ
     * olarak eklendi, hiçbiri değiştirilmedi). */
    public static final String WMS_INBOUND = "WMS_INBOUND";
    public static final String WMS_OUTBOUND = "WMS_OUTBOUND";

    private final SalesOfferRepository salesOfferRepository;
    private final SalesOrderRepository salesOrderRepository;
    private final PurchaseOfferRepository purchaseOfferRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final DeliveryNoteRepository deliveryNoteRepository;
    private final InvoiceRepository invoiceRepository;
    private final PurchaseInvoiceRepository purchaseInvoiceRepository;
    private final JournalEntryRepository journalEntryRepository;
    private final CustomerRepository customerRepository;
    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;

    private final SalesOfferOrderRepository salesOfferOrderRepository;
    private final SalesOrderDeliveryNoteRepository salesOrderDeliveryNoteRepository;
    private final SalesOrderInvoiceRepository salesOrderInvoiceRepository;
    private final PurchaseOfferOrderRepository purchaseOfferOrderRepository;
    private final PurchaseOrderDeliveryNoteRepository purchaseOrderDeliveryNoteRepository;
    private final PurchaseOrderInvoiceRepository purchaseOrderInvoiceRepository;
    private final InvoiceDeliveryNoteRepository invoiceDeliveryNoteRepository;
    private final PurchaseInvoiceDeliveryNoteRepository purchaseInvoiceDeliveryNoteRepository;

    // bkz. PROGRESS madde 141 - WMS Mal Kabul/Sevkiyat düğümleri + Bağlı Belgeler kenarları.
    private final WmsInboundHeaderRepository wmsInboundHeaderRepository;
    private final WmsOutboundHeaderRepository wmsOutboundHeaderRepository;
    private final WmsDocumentRelationRepository wmsDocumentRelationRepository;

    public DocumentChainService(
            SalesOfferRepository salesOfferRepository,
            SalesOrderRepository salesOrderRepository,
            PurchaseOfferRepository purchaseOfferRepository,
            PurchaseOrderRepository purchaseOrderRepository,
            DeliveryNoteRepository deliveryNoteRepository,
            InvoiceRepository invoiceRepository,
            PurchaseInvoiceRepository purchaseInvoiceRepository,
            JournalEntryRepository journalEntryRepository,
            CustomerRepository customerRepository,
            SupplierRepository supplierRepository,
            ProductRepository productRepository,
            SalesOfferOrderRepository salesOfferOrderRepository,
            SalesOrderDeliveryNoteRepository salesOrderDeliveryNoteRepository,
            SalesOrderInvoiceRepository salesOrderInvoiceRepository,
            PurchaseOfferOrderRepository purchaseOfferOrderRepository,
            PurchaseOrderDeliveryNoteRepository purchaseOrderDeliveryNoteRepository,
            PurchaseOrderInvoiceRepository purchaseOrderInvoiceRepository,
            InvoiceDeliveryNoteRepository invoiceDeliveryNoteRepository,
            PurchaseInvoiceDeliveryNoteRepository purchaseInvoiceDeliveryNoteRepository,
            WmsInboundHeaderRepository wmsInboundHeaderRepository,
            WmsOutboundHeaderRepository wmsOutboundHeaderRepository,
            WmsDocumentRelationRepository wmsDocumentRelationRepository) {
        this.salesOfferRepository = salesOfferRepository;
        this.salesOrderRepository = salesOrderRepository;
        this.purchaseOfferRepository = purchaseOfferRepository;
        this.purchaseOrderRepository = purchaseOrderRepository;
        this.deliveryNoteRepository = deliveryNoteRepository;
        this.invoiceRepository = invoiceRepository;
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.journalEntryRepository = journalEntryRepository;
        this.customerRepository = customerRepository;
        this.supplierRepository = supplierRepository;
        this.productRepository = productRepository;
        this.salesOfferOrderRepository = salesOfferOrderRepository;
        this.salesOrderDeliveryNoteRepository = salesOrderDeliveryNoteRepository;
        this.salesOrderInvoiceRepository = salesOrderInvoiceRepository;
        this.purchaseOfferOrderRepository = purchaseOfferOrderRepository;
        this.purchaseOrderDeliveryNoteRepository = purchaseOrderDeliveryNoteRepository;
        this.purchaseOrderInvoiceRepository = purchaseOrderInvoiceRepository;
        this.invoiceDeliveryNoteRepository = invoiceDeliveryNoteRepository;
        this.purchaseInvoiceDeliveryNoteRepository = purchaseInvoiceDeliveryNoteRepository;
        this.wmsInboundHeaderRepository = wmsInboundHeaderRepository;
        this.wmsOutboundHeaderRepository = wmsOutboundHeaderRepository;
        this.wmsDocumentRelationRepository = wmsDocumentRelationRepository;
    }

    private record Key(String type, Long id) {}

    // ============================================================ liste hücresi (bir hop)

    /** bkz. bölüm 3/4 - liste hücresindeki "BAĞLI BELGELER" rozeti: DOĞRUDAN bağlı belgeler. */
    @Transactional(readOnly = true)
    public List<RelatedDocumentDto> relatedSummary(Long companyId, String type, Long id) {
        List<RelatedDocumentDto> out = new ArrayList<>();
        for (Key n : neighbors(companyId, new Key(type, id))) {
            summaryOf(companyId, n).ifPresent(out::add);
        }
        out.sort(Comparator.comparingInt((RelatedDocumentDto d) -> stage(d.getType())).thenComparing(
                d -> d.getNumber() == null ? "" : d.getNumber()));
        return out;
    }

    // ============================================================ tam zincir (BFS)

    @Transactional(readOnly = true)
    public DocumentChainDto chain(Long companyId, String type, Long id) {
        Key root = new Key(type, id);
        Set<Key> visited = new LinkedHashSet<>();
        Deque<Key> queue = new ArrayDeque<>();
        queue.add(root);
        visited.add(root);
        while (!queue.isEmpty()) {
            Key cur = queue.poll();
            for (Key nb : neighbors(companyId, cur)) {
                if (visited.add(nb)) {
                    queue.add(nb);
                }
            }
        }

        DocumentChainDto dto = new DocumentChainDto();
        dto.setCurrentType(type);
        dto.setCurrentId(id);
        for (Key k : visited) {
            nodeOf(companyId, k, root).ifPresent(dto.getNodes()::add);
        }
        dto.getNodes().sort(Comparator.comparingInt(DocumentChainDto.Node::getStage)
                .thenComparing(n -> n.getNumber() == null ? "" : n.getNumber()));
        return dto;
    }

    // ============================================================ komşuluk (graf kenarları)

    private List<Key> neighbors(Long companyId, Key k) {
        List<Key> out = new ArrayList<>();
        switch (k.type()) {
            case SALES_OFFER -> salesOfferOrderRepository.findByIdOfferId(k.id())
                    .forEach(l -> out.add(new Key(SALES_ORDER, l.getId().getOrderId())));
            case PURCHASE_OFFER -> purchaseOfferOrderRepository.findByIdOfferId(k.id())
                    .forEach(l -> out.add(new Key(PURCHASE_ORDER, l.getId().getOrderId())));
            case SALES_ORDER -> {
                salesOfferOrderRepository.findByIdOrderId(k.id())
                        .forEach(l -> out.add(new Key(SALES_OFFER, l.getId().getOfferId())));
                salesOrderDeliveryNoteRepository.findByIdOrderId(k.id())
                        .forEach(l -> out.add(new Key(DELIVERY_NOTE, l.getId().getDeliveryNoteId())));
                salesOrderInvoiceRepository.findByIdOrderId(k.id())
                        .forEach(l -> out.add(new Key(SALES_INVOICE, l.getId().getInvoiceId())));
                addWmsReverseEdges(out, SALES_ORDER, k.id());
            }
            case PURCHASE_ORDER -> {
                purchaseOfferOrderRepository.findByIdOrderId(k.id())
                        .forEach(l -> out.add(new Key(PURCHASE_OFFER, l.getId().getOfferId())));
                purchaseOrderDeliveryNoteRepository.findByIdOrderId(k.id())
                        .forEach(l -> out.add(new Key(DELIVERY_NOTE, l.getId().getDeliveryNoteId())));
                purchaseOrderInvoiceRepository.findByIdOrderId(k.id())
                        .forEach(l -> out.add(new Key(PURCHASE_INVOICE, l.getId().getPurchaseInvoiceId())));
                addWmsReverseEdges(out, PURCHASE_ORDER, k.id());
            }
            case DELIVERY_NOTE -> {
                salesOrderDeliveryNoteRepository.findByIdDeliveryNoteId(k.id())
                        .forEach(l -> out.add(new Key(SALES_ORDER, l.getId().getOrderId())));
                purchaseOrderDeliveryNoteRepository.findByIdDeliveryNoteId(k.id())
                        .forEach(l -> out.add(new Key(PURCHASE_ORDER, l.getId().getOrderId())));
                invoiceDeliveryNoteRepository.findByIdDeliveryNoteId(k.id())
                        .forEach(l -> out.add(new Key(SALES_INVOICE, l.getId().getInvoiceId())));
                purchaseInvoiceDeliveryNoteRepository.findByIdDeliveryNoteId(k.id())
                        .forEach(l -> out.add(new Key(PURCHASE_INVOICE, l.getId().getPurchaseInvoiceId())));
                // bkz. PROGRESS madde 141 - İrsaliye kesildiğinde staging açık depoda otomatik
                // doğan TASLAK WMS fişine (varsa) giden kenar.
                addWmsReverseEdges(out, DELIVERY_NOTE, k.id());
            }
            case SALES_INVOICE -> {
                salesOrderInvoiceRepository.findByIdInvoiceId(k.id())
                        .forEach(l -> out.add(new Key(SALES_ORDER, l.getId().getOrderId())));
                invoiceDeliveryNoteRepository.findByIdInvoiceId(k.id())
                        .forEach(l -> out.add(new Key(DELIVERY_NOTE, l.getId().getDeliveryNoteId())));
                journalEntryRepository
                        .findFirstByCompanyIdAndSourceEventAndSourceDocumentIdOrderByIdDesc(
                                companyId, PostingEventType.SALES_INVOICE_APPROVED, k.id())
                        .ifPresent(je -> out.add(new Key(JOURNAL_ENTRY, je.getId())));
                addWmsReverseEdges(out, SALES_INVOICE, k.id());
            }
            case PURCHASE_INVOICE -> {
                purchaseOrderInvoiceRepository.findByIdPurchaseInvoiceId(k.id())
                        .forEach(l -> out.add(new Key(PURCHASE_ORDER, l.getId().getOrderId())));
                purchaseInvoiceDeliveryNoteRepository.findByIdPurchaseInvoiceId(k.id())
                        .forEach(l -> out.add(new Key(DELIVERY_NOTE, l.getId().getDeliveryNoteId())));
                journalEntryRepository
                        .findFirstByCompanyIdAndSourceEventAndSourceDocumentIdOrderByIdDesc(
                                companyId, PostingEventType.PURCHASE_INVOICE_APPROVED, k.id())
                        .ifPresent(je -> out.add(new Key(JOURNAL_ENTRY, je.getId())));
                addWmsReverseEdges(out, PURCHASE_INVOICE, k.id());
            }
            case WMS_INBOUND -> wmsDocumentRelationRepository.findByInboundId(k.id())
                    .forEach(rel -> out.add(new Key(rel.getRelatedDocumentType(), rel.getRelatedDocumentId())));
            case WMS_OUTBOUND -> wmsDocumentRelationRepository.findByOutboundId(k.id())
                    .forEach(rel -> out.add(new Key(rel.getRelatedDocumentType(), rel.getRelatedDocumentId())));
            case JOURNAL_ENTRY -> {
                // bkz. PROGRESS madde 122 bölüm 4 - Yevmiye Fişi'nden GERİYE doğru kaynak faturaya
                // (oradan da BFS ile Sipariş → Teklif'e) kenar. Eskiden hiç kenarı yoktu; bu yüzden
                // Yevmiye Fişi'nin "Bağlı Belgeler" panelinde zincir Fatura öncesini göstermiyordu.
                journalEntryRepository.findById(k.id())
                        .filter(je -> companyId.equals(je.getCompanyId()) && je.getSourceDocumentId() != null)
                        .ifPresent(je -> {
                            if (je.getSourceEvent() == PostingEventType.SALES_INVOICE_APPROVED) {
                                out.add(new Key(SALES_INVOICE, je.getSourceDocumentId()));
                            } else if (je.getSourceEvent() == PostingEventType.PURCHASE_INVOICE_APPROVED) {
                                out.add(new Key(PURCHASE_INVOICE, je.getSourceDocumentId()));
                            }
                        });
            }
            default -> { }
        }
        return out;
    }

    /** bkz. PROGRESS madde 141 - bir Sipariş/İrsaliye/Fatura'dan GERİYE, ona
     * {@code wms_document_relations} ile bağlı WMS Kabul/Sevkiyat fişine (varsa) giden kenar. */
    private void addWmsReverseEdges(List<Key> out, String relatedType, Long relatedId) {
        for (WmsDocumentRelation rel : wmsDocumentRelationRepository.findByRelatedDocumentTypeAndRelatedDocumentId(relatedType, relatedId)) {
            if (rel.getInboundId() != null) {
                out.add(new Key(WMS_INBOUND, rel.getInboundId()));
            }
            if (rel.getOutboundId() != null) {
                out.add(new Key(WMS_OUTBOUND, rel.getOutboundId()));
            }
        }
    }

    // ============================================================ materialize

    private static int stage(String type) {
        return switch (type) {
            case SALES_OFFER, PURCHASE_OFFER -> 0;
            case SALES_ORDER, PURCHASE_ORDER -> 1;
            // bkz. PROGRESS madde 141 - WMS düğümleri İrsaliye ile AYNI kova'da (fiziki hareket
            // kavramsal olarak eşdeğer).
            case DELIVERY_NOTE, WMS_INBOUND, WMS_OUTBOUND -> 2;
            case SALES_INVOICE, PURCHASE_INVOICE -> 3;
            case JOURNAL_ENTRY -> 4;
            default -> 9;
        };
    }

    private static String typeLabel(String type) {
        return switch (type) {
            case SALES_OFFER, PURCHASE_OFFER -> "Teklif";
            case SALES_ORDER, PURCHASE_ORDER -> "Sipariş";
            case DELIVERY_NOTE -> "İrsaliye";
            case SALES_INVOICE, PURCHASE_INVOICE -> "Fatura";
            case JOURNAL_ENTRY -> "Yevmiye Fişi";
            case WMS_INBOUND -> "Mal Kabul Fişi";
            case WMS_OUTBOUND -> "Sevkiyat Fişi";
            default -> type;
        };
    }

    private static String listRoute(String type, Direction dir) {
        return switch (type) {
            case SALES_OFFER -> "/sales/offers";
            case PURCHASE_OFFER -> "/purchases/offers";
            case SALES_ORDER -> "/sales/orders";
            case PURCHASE_ORDER -> "/purchases/orders";
            case DELIVERY_NOTE -> dir == Direction.PURCHASE ? "/purchases/delivery-notes" : "/sales/delivery-notes";
            case SALES_INVOICE -> "/sales/invoices";
            case PURCHASE_INVOICE -> "/purchases/invoices";
            case JOURNAL_ENTRY -> "/accounting/journal-entries";
            case WMS_INBOUND -> "/wms/inbound";
            case WMS_OUTBOUND -> "/wms/outbound";
            default -> "";
        };
    }

    /** Hafif özet - kalem/parti/ürün YÜKLEMEZ (liste hücresi için, N-satır performansı). */
    private Optional<RelatedDocumentDto> summaryOf(Long companyId, Key k) {
        RelatedDocumentDto d = new RelatedDocumentDto();
        d.setType(k.type());
        d.setId(k.id());
        d.setTypeLabel(typeLabel(k.type()));
        switch (k.type()) {
            case SALES_OFFER -> salesOfferRepository.findById(k.id()).filter(x -> companyId.equals(x.getCompanyId())).ifPresentOrElse(o -> {
                d.setNumber(o.getOfferNumber()); d.setDate(str(o.getOfferDate())); d.setTotalAmount(o.getGrandTotal());
                d.setStatusLabel(o.getStatus().name()); d.setListRoute("/sales/offers");
            }, () -> d.setId(null));
            case PURCHASE_OFFER -> purchaseOfferRepository.findById(k.id()).filter(x -> companyId.equals(x.getCompanyId())).ifPresentOrElse(o -> {
                d.setNumber(o.getOfferNumber()); d.setDate(str(o.getOfferDate())); d.setTotalAmount(o.getGrandTotal());
                d.setStatusLabel(o.getStatus().name()); d.setListRoute("/purchases/offers");
            }, () -> d.setId(null));
            case SALES_ORDER -> salesOrderRepository.findById(k.id()).filter(x -> companyId.equals(x.getCompanyId())).ifPresentOrElse(o -> {
                d.setNumber(o.getOrderNumber()); d.setDate(str(o.getOrderDate())); d.setTotalAmount(o.getGrandTotal());
                d.setStatusLabel(o.getStatus().name()); d.setListRoute("/sales/orders");
            }, () -> d.setId(null));
            case PURCHASE_ORDER -> purchaseOrderRepository.findById(k.id()).filter(x -> companyId.equals(x.getCompanyId())).ifPresentOrElse(o -> {
                d.setNumber(o.getOrderNumber()); d.setDate(str(o.getOrderDate())); d.setTotalAmount(o.getGrandTotal());
                d.setStatusLabel(o.getStatus().name()); d.setListRoute("/purchases/orders");
            }, () -> d.setId(null));
            case DELIVERY_NOTE -> deliveryNoteRepository.findById(k.id()).filter(x -> companyId.equals(x.getCompanyId())).ifPresentOrElse(dn -> {
                d.setNumber(dn.getDeliveryNoteNumber()); d.setDate(str(dn.getDeliveryDate()));
                d.setStatusLabel(dn.getState() == null ? null : dn.getState().name());
                d.setListRoute(listRoute(DELIVERY_NOTE, dn.getDirection()));
            }, () -> d.setId(null));
            case SALES_INVOICE -> invoiceRepository.findById(k.id()).filter(x -> companyId.equals(x.getCompanyId())).ifPresentOrElse(inv -> {
                d.setNumber(inv.getInvoiceNumber()); d.setDate(str(inv.getInvoiceDate())); d.setTotalAmount(inv.getGrandTotal());
                d.setStatusLabel(inv.getStatus() == null ? null : inv.getStatus().name()); d.setListRoute("/sales/invoices");
            }, () -> d.setId(null));
            case PURCHASE_INVOICE -> purchaseInvoiceRepository.findById(k.id()).filter(x -> companyId.equals(x.getCompanyId())).ifPresentOrElse(inv -> {
                d.setNumber(inv.getInvoiceNumber()); d.setDate(str(inv.getInvoiceDate())); d.setTotalAmount(inv.getGrandTotal());
                d.setStatusLabel(inv.getStatus() == null ? null : inv.getStatus().name()); d.setListRoute("/purchases/invoices");
            }, () -> d.setId(null));
            case JOURNAL_ENTRY -> journalEntryRepository.findById(k.id()).filter(x -> companyId.equals(x.getCompanyId())).ifPresentOrElse(je -> {
                d.setNumber(je.getEntryNumber()); d.setDate(str(je.getEntryDate())); d.setListRoute("/accounting/journal-entries");
            }, () -> d.setId(null));
            case WMS_INBOUND -> wmsInboundHeaderRepository.findByIdAndCompanyId(k.id(), companyId).ifPresentOrElse(h -> {
                d.setNumber(h.getInboundNo()); d.setDate(str(h.getCreatedAt() == null ? null : h.getCreatedAt().toLocalDate()));
                d.setStatusLabel(h.getStatus().name()); d.setListRoute("/wms/inbound");
            }, () -> d.setId(null));
            case WMS_OUTBOUND -> wmsOutboundHeaderRepository.findByIdAndCompanyId(k.id(), companyId).ifPresentOrElse(h -> {
                d.setNumber(h.getOutboundNo()); d.setDate(str(h.getCreatedAt() == null ? null : h.getCreatedAt().toLocalDate()));
                d.setStatusLabel(h.getStatus().name()); d.setListRoute("/wms/outbound");
            }, () -> d.setId(null));
            default -> d.setId(null);
        }
        return d.getId() == null ? Optional.empty() : Optional.of(d);
    }

    private Optional<DocumentChainDto.Node> nodeOf(Long companyId, Key k, Key root) {
        DocumentChainDto.Node n = new DocumentChainDto.Node();
        n.setType(k.type());
        n.setTypeLabel(typeLabel(k.type()));
        n.setId(k.id());
        n.setStage(stage(k.type()));
        n.setCurrent(root != null && root.equals(k));

        switch (k.type()) {
            case SALES_OFFER -> {
                SalesOffer o = salesOfferRepository.findById(k.id()).filter(x -> companyId.equals(x.getCompanyId())).orElse(null);
                if (o == null) return Optional.empty();
                n.setNumber(o.getOfferNumber());
                n.setPartyName(customerName(o.getCustomerId()));
                n.setDate(str(o.getOfferDate()));
                n.setStatusLabel(o.getStatus().name());
                n.setNetTotal(o.getNetTotal());
                n.setVatTotal(o.getVatTotal());
                n.setGrandTotal(o.getGrandTotal());
                n.setItemCount(o.getItems().size());
                Map<Long, Product> pm = products(o.getItems().stream().map(i -> i.getProductId()).toList());
                o.getItems().forEach(it -> n.getItems().add(item(pm.get(it.getProductId()), it.getUnit(),
                        it.getQuantity(), it.getUnitPrice(), it.getVatRate(), it.getLineTotal())));
                n.setListRoute("/sales/offers");
            }
            case PURCHASE_OFFER -> {
                PurchaseOffer o = purchaseOfferRepository.findById(k.id()).filter(x -> companyId.equals(x.getCompanyId())).orElse(null);
                if (o == null) return Optional.empty();
                n.setNumber(o.getOfferNumber());
                n.setPartyName(supplierName(o.getSupplierId()));
                n.setDate(str(o.getOfferDate()));
                n.setStatusLabel(o.getStatus().name());
                n.setNetTotal(o.getNetTotal());
                n.setVatTotal(o.getVatTotal());
                n.setGrandTotal(o.getGrandTotal());
                n.setItemCount(o.getItems().size());
                Map<Long, Product> pm = products(o.getItems().stream().map(i -> i.getProductId()).toList());
                o.getItems().forEach(it -> n.getItems().add(item(pm.get(it.getProductId()), it.getUnit(),
                        it.getQuantity(), it.getUnitPrice(), it.getVatRate(), it.getLineTotal())));
                n.setListRoute("/purchases/offers");
            }
            case SALES_ORDER -> {
                SalesOrder o = salesOrderRepository.findById(k.id()).filter(x -> companyId.equals(x.getCompanyId())).orElse(null);
                if (o == null) return Optional.empty();
                n.setNumber(o.getOrderNumber());
                n.setPartyName(customerName(o.getCustomerId()));
                n.setDate(str(o.getOrderDate()));
                n.setStatusLabel(o.getStatus().name());
                n.setNetTotal(o.getNetTotal());
                n.setVatTotal(o.getVatTotal());
                n.setGrandTotal(o.getGrandTotal());
                n.setItemCount(o.getItems().size());
                Map<Long, Product> pm = products(o.getItems().stream().map(i -> i.getProductId()).toList());
                o.getItems().forEach(it -> n.getItems().add(item(pm.get(it.getProductId()), it.getUnit(),
                        it.getQuantity(), it.getUnitPrice(), it.getVatRate(), it.getLineTotal())));
                n.setListRoute("/sales/orders");
            }
            case PURCHASE_ORDER -> {
                PurchaseOrder o = purchaseOrderRepository.findById(k.id()).filter(x -> companyId.equals(x.getCompanyId())).orElse(null);
                if (o == null) return Optional.empty();
                n.setNumber(o.getOrderNumber());
                n.setPartyName(supplierName(o.getSupplierId()));
                n.setDate(str(o.getOrderDate()));
                n.setStatusLabel(o.getStatus().name());
                n.setNetTotal(o.getNetTotal());
                n.setVatTotal(o.getVatTotal());
                n.setGrandTotal(o.getGrandTotal());
                n.setItemCount(o.getItems().size());
                Map<Long, Product> pm = products(o.getItems().stream().map(i -> i.getProductId()).toList());
                o.getItems().forEach(it -> n.getItems().add(item(pm.get(it.getProductId()), it.getUnit(),
                        it.getQuantity(), it.getUnitPrice(), it.getVatRate(), it.getLineTotal())));
                n.setListRoute("/purchases/orders");
            }
            case DELIVERY_NOTE -> {
                DeliveryNote d = deliveryNoteRepository.findById(k.id()).filter(x -> companyId.equals(x.getCompanyId())).orElse(null);
                if (d == null) return Optional.empty();
                n.setNumber(d.getDeliveryNoteNumber());
                n.setPartyName(d.getPartyType() == PartyType.SUPPLIER ? supplierName(d.getPartyId()) : customerName(d.getPartyId()));
                n.setDate(str(d.getDeliveryDate()));
                n.setStatusLabel(d.getState() == null ? (d.getStatus() == null ? "" : d.getStatus().name()) : d.getState().name());
                n.setItemCount(d.getItems().size());
                BigDecimal gross = BigDecimal.ZERO;
                Map<Long, Product> pm = products(d.getItems().stream().map(DeliveryNoteItem::getProductId).toList());
                for (DeliveryNoteItem it : d.getItems()) {
                    BigDecimal line = nz(it.getQuantity()).multiply(nz(it.getUnitPrice()));
                    gross = gross.add(line);
                    n.getItems().add(item(pm.get(it.getProductId()), null, it.getQuantity(), it.getUnitPrice(), null, line));
                }
                n.setNetTotal(gross);
                n.setGrandTotal(gross);
                n.setListRoute(listRoute(DELIVERY_NOTE, d.getDirection()));
            }
            case SALES_INVOICE -> {
                Invoice inv = invoiceRepository.findById(k.id()).filter(x -> companyId.equals(x.getCompanyId())).orElse(null);
                if (inv == null) return Optional.empty();
                n.setNumber(inv.getInvoiceNumber());
                n.setPartyName(customerName(inv.getCustomerId()));
                n.setDate(str(inv.getInvoiceDate()));
                n.setStatusLabel(inv.getStatus() == null ? "" : inv.getStatus().name());
                n.setNetTotal(inv.getNetTotal());
                n.setVatTotal(inv.getVatTotal());
                n.setGrandTotal(inv.getGrandTotal());
                n.setItemCount(inv.getItems().size());
                Map<Long, Product> pm = products(inv.getItems().stream().map(InvoiceItem::getProductId).toList());
                inv.getItems().forEach(it -> n.getItems().add(item(pm.get(it.getProductId()), null,
                        it.getQuantity(), it.getUnitPrice(), it.getVatRate(), it.getLineTotal())));
                n.setListRoute("/sales/invoices");
            }
            case PURCHASE_INVOICE -> {
                PurchaseInvoice inv = purchaseInvoiceRepository.findById(k.id()).filter(x -> companyId.equals(x.getCompanyId())).orElse(null);
                if (inv == null) return Optional.empty();
                n.setNumber(inv.getInvoiceNumber());
                n.setPartyName(supplierName(inv.getSupplierId()));
                n.setDate(str(inv.getInvoiceDate()));
                n.setStatusLabel(inv.getStatus() == null ? "" : inv.getStatus().name());
                n.setNetTotal(inv.getNetTotal());
                n.setVatTotal(inv.getVatTotal());
                n.setGrandTotal(inv.getGrandTotal());
                n.setItemCount(inv.getItems().size());
                Map<Long, Product> pm = products(inv.getItems().stream().map(PurchaseInvoiceItem::getProductId).toList());
                inv.getItems().forEach(it -> n.getItems().add(item(pm.get(it.getProductId()), null,
                        it.getQuantity(), it.getUnitPrice(), it.getVatRate(), it.getLineTotal())));
                n.setListRoute("/purchases/invoices");
            }
            case JOURNAL_ENTRY -> {
                JournalEntry je = journalEntryRepository.findById(k.id()).filter(x -> companyId.equals(x.getCompanyId())).orElse(null);
                if (je == null) return Optional.empty();
                n.setNumber(je.getEntryNumber());
                n.setPartyName(je.getDescription());
                n.setDate(str(je.getEntryDate()));
                n.setStatusLabel(je.getStatus() == null ? "" : je.getStatus().name());
                BigDecimal debit = BigDecimal.ZERO;
                for (JournalEntryLine l : je.getLines()) {
                    debit = debit.add(nz(l.getDebit()));
                    DocumentChainDto.Item it = new DocumentChainDto.Item();
                    it.setProductName(l.getAccountCode() + (nz(l.getDebit()).signum() > 0 ? " (Borç)" : " (Alacak)"));
                    it.setLineTotal(nz(l.getDebit()).signum() > 0 ? l.getDebit() : l.getCredit());
                    n.getItems().add(it);
                }
                n.setNetTotal(debit);
                n.setGrandTotal(debit);
                n.setItemCount(je.getLines().size());
                n.setListRoute("/accounting/journal-entries");
            }
            case WMS_INBOUND -> {
                WmsInboundHeader h = wmsInboundHeaderRepository.findByIdAndCompanyId(k.id(), companyId).orElse(null);
                if (h == null) return Optional.empty();
                n.setNumber(h.getInboundNo());
                n.setPartyName(h.getPartyType() == PartyType.SUPPLIER ? supplierName(h.getPartyId()) : customerName(h.getPartyId()));
                n.setDate(str(h.getCreatedAt() == null ? null : h.getCreatedAt().toLocalDate()));
                n.setStatusLabel(h.getStatus().name());
                n.setItemCount(h.getItems().size());
                Map<Long, Product> pm = products(h.getItems().stream().map(WmsInboundItem::getProductId).toList());
                h.getItems().forEach(it -> n.getItems().add(item(pm.get(it.getProductId()), it.getUnit(),
                        it.getAcceptedQty(), null, null, null)));
                n.setListRoute("/wms/inbound");
            }
            case WMS_OUTBOUND -> {
                WmsOutboundHeader h = wmsOutboundHeaderRepository.findByIdAndCompanyId(k.id(), companyId).orElse(null);
                if (h == null) return Optional.empty();
                n.setNumber(h.getOutboundNo());
                n.setPartyName(h.getPartyType() == PartyType.SUPPLIER ? supplierName(h.getPartyId()) : customerName(h.getPartyId()));
                n.setDate(str(h.getCreatedAt() == null ? null : h.getCreatedAt().toLocalDate()));
                n.setStatusLabel(h.getStatus().name());
                n.setItemCount(h.getItems().size());
                Map<Long, Product> pm = products(h.getItems().stream().map(WmsOutboundItem::getProductId).toList());
                h.getItems().forEach(it -> n.getItems().add(item(pm.get(it.getProductId()), it.getUnit(),
                        it.getShippedQty(), null, null, null)));
                n.setListRoute("/wms/outbound");
            }
            default -> {
                return Optional.empty();
            }
        }
        return Optional.of(n);
    }

    // ============================================================ yardımcılar

    private Map<Long, Product> products(List<Long> ids) {
        List<Long> clean = ids.stream().filter(java.util.Objects::nonNull).distinct().toList();
        return productRepository.findAllById(clean).stream().collect(Collectors.toMap(Product::getId, Function.identity()));
    }

    private DocumentChainDto.Item item(Product p, String unit, BigDecimal qty, BigDecimal price, BigDecimal vat, BigDecimal total) {
        DocumentChainDto.Item it = new DocumentChainDto.Item();
        it.setProductName(p != null ? p.getProductName() : null);
        it.setUnit(unit != null ? unit : (p != null ? p.getUnit() : null));
        it.setQuantity(qty);
        it.setUnitPrice(price);
        it.setVatRate(vat);
        it.setLineTotal(total);
        return it;
    }

    private String customerName(Long id) {
        return id == null ? null : customerRepository.findById(id).map(c -> c.getCompanyName()).orElse(null);
    }

    private String supplierName(Long id) {
        return id == null ? null : supplierRepository.findById(id).map(s -> s.getCompanyName()).orElse(null);
    }

    private static String str(java.time.LocalDate d) {
        return d == null ? null : d.toString();
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    /** İzin verilen kök belge türleri (controller doğrulaması için). */
    public static final Set<String> VALID_TYPES = new HashSet<>(List.of(
            SALES_OFFER, PURCHASE_OFFER, SALES_ORDER, PURCHASE_ORDER, DELIVERY_NOTE,
            SALES_INVOICE, PURCHASE_INVOICE, JOURNAL_ENTRY, WMS_INBOUND, WMS_OUTBOUND));
}
