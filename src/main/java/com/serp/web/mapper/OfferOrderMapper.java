package com.serp.web.mapper;

import com.serp.domain.inventory.Product;
import com.serp.domain.order.PurchaseOrder;
import com.serp.domain.order.PurchaseOrderItem;
import com.serp.domain.order.SalesOffer;
import com.serp.domain.order.SalesOfferItem;
import com.serp.domain.order.SalesOrder;
import com.serp.domain.order.SalesOrderItem;
import com.serp.domain.purchase.Supplier;
import com.serp.domain.sales.Customer;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseOrderDeliveryNoteRepository;
import com.serp.repository.PurchaseOrderInvoiceRepository;
import com.serp.repository.SalesOrderDeliveryNoteRepository;
import com.serp.repository.SalesOrderInvoiceRepository;
import com.serp.repository.SupplierRepository;
import com.serp.service.StockReservationService;
import com.serp.web.dto.OfferDto;
import com.serp.web.dto.OfferItemDto;
import com.serp.web.dto.OrderDto;
import com.serp.web.dto.OrderItemDto;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 116 bölüm 25 - Teklif/Sipariş entity ↔ DTO dönüşümü. Frontend entity
 * modeline bağlanmaz; salt-okunur alanlar (parti adı, ürün adı, kullanılabilir stok, kalan
 * miktar, bağlı belge sayıları) burada zenginleştirilir.
 */
@Component
public class OfferOrderMapper {

    private final CustomerRepository customerRepository;
    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;
    private final StockReservationService stockReservationService;
    private final SalesOrderDeliveryNoteRepository salesOrderDeliveryNoteRepository;
    private final SalesOrderInvoiceRepository salesOrderInvoiceRepository;
    private final PurchaseOrderDeliveryNoteRepository purchaseOrderDeliveryNoteRepository;
    private final PurchaseOrderInvoiceRepository purchaseOrderInvoiceRepository;
    private final com.serp.repository.SalesRepresentativeRepository salesRepresentativeRepository;
    private final com.serp.service.DocumentChainService documentChainService;
    private final com.serp.repository.PurchaseRequisitionRepository purchaseRequisitionRepository;
    private final com.serp.repository.PurchaseRequisitionItemRepository purchaseRequisitionItemRepository;
    private final com.serp.repository.UserRepository userRepository;

    public OfferOrderMapper(
            CustomerRepository customerRepository,
            SupplierRepository supplierRepository,
            ProductRepository productRepository,
            StockReservationService stockReservationService,
            SalesOrderDeliveryNoteRepository salesOrderDeliveryNoteRepository,
            SalesOrderInvoiceRepository salesOrderInvoiceRepository,
            PurchaseOrderDeliveryNoteRepository purchaseOrderDeliveryNoteRepository,
            PurchaseOrderInvoiceRepository purchaseOrderInvoiceRepository,
            com.serp.repository.SalesRepresentativeRepository salesRepresentativeRepository,
            com.serp.service.DocumentChainService documentChainService,
            com.serp.repository.PurchaseRequisitionRepository purchaseRequisitionRepository,
            com.serp.repository.PurchaseRequisitionItemRepository purchaseRequisitionItemRepository,
            com.serp.repository.UserRepository userRepository) {
        this.purchaseRequisitionRepository = purchaseRequisitionRepository;
        this.purchaseRequisitionItemRepository = purchaseRequisitionItemRepository;
        this.userRepository = userRepository;
        this.documentChainService = documentChainService;
        this.customerRepository = customerRepository;
        this.supplierRepository = supplierRepository;
        this.productRepository = productRepository;
        this.stockReservationService = stockReservationService;
        this.salesOrderDeliveryNoteRepository = salesOrderDeliveryNoteRepository;
        this.salesOrderInvoiceRepository = salesOrderInvoiceRepository;
        this.purchaseOrderDeliveryNoteRepository = purchaseOrderDeliveryNoteRepository;
        this.purchaseOrderInvoiceRepository = purchaseOrderInvoiceRepository;
        this.salesRepresentativeRepository = salesRepresentativeRepository;
    }

    private java.util.List<com.serp.web.dto.RelatedDocumentDto> related(Long companyId, String type, Long id) {
        try {
            return documentChainService.relatedSummary(companyId, type, id);
        } catch (RuntimeException e) {
            return new java.util.ArrayList<>();
        }
    }

    private String salesRepLabel(Long repId) {
        if (repId == null) {
            return null;
        }
        return salesRepresentativeRepository.findById(repId)
                .map(r -> "[" + r.getCode() + "] " + com.serp.web.mapper.SalesRepresentativeMapper.fullName(r))
                .orElse(null);
    }

    // ---------------- Sales Offer ----------------

    public OfferDto toDto(SalesOffer o) {
        OfferDto d = new OfferDto();
        d.setId(o.getId());
        d.setOfferNumber(o.getOfferNumber());
        d.setCustomerId(o.getCustomerId());
        d.setPartyName(customerName(o.getCustomerId()));
        d.setOfferDate(o.getOfferDate());
        d.setValidUntilDate(o.getValidUntilDate());
        d.setRevisionNo(o.getRevisionNo());
        d.setStatus(o.getStatus().name());
        d.setCurrency(o.getCurrency());
        d.setPaymentType(o.getPaymentType());
        d.setSalesRepresentativeId(o.getSalesRepresentativeId());
        d.setSalesRepresentativeLabel(salesRepLabel(o.getSalesRepresentativeId()));
        d.setNotes(o.getNotes());
        d.setTerms(o.getTerms());
        d.setConvertedOrderId(o.getConvertedOrderId());
        d.setNetTotal(o.getNetTotal());
        d.setDiscountTotal(o.getDiscountTotal());
        d.setVatTotal(o.getVatTotal());
        d.setGrandTotal(o.getGrandTotal());
        d.setRelatedDocuments(related(o.getCompanyId(), com.serp.service.DocumentChainService.SALES_OFFER, o.getId()));
        Map<Long, Product> products = productMap(o.getItems().stream().map(SalesOfferItem::getProductId).toList());
        java.math.BigDecimal totQ = java.math.BigDecimal.ZERO;
        java.math.BigDecimal totO = java.math.BigDecimal.ZERO;
        for (SalesOfferItem it : o.getItems()) {
            OfferItemDto id = new OfferItemDto();
            id.setId(it.getId());
            id.setProductId(it.getProductId());
            id.setProductName(name(products.get(it.getProductId())));
            id.setQuantity(it.getQuantity());
            id.setUnit(it.getUnit());
            id.setUnitPrice(it.getUnitPrice());
            id.setVatRate(it.getVatRate());
            id.setDiscountRate(it.getDiscountRate());
            id.setDiscount2(it.getDiscount2());
            id.setDiscountAmount(it.getDiscountAmount());
            id.setLineTotal(it.getLineTotal());
            id.setOrderedQuantity(it.getOrderedQuantity());
            id.setRemainingOrderQuantity(it.getRemainingOrderQuantity());
            id.setShortClosed(it.isShortClosed());
            id.setDiscount3(it.getDiscount3());
            id.setLotNo(it.getLotNo());
            id.setSerialNo(it.getSerialNo());
            id.setExpiryDate(it.getExpiryDate());
            id.setLineNote(it.getLineNote());
            id.setPriceSource(it.getPriceSource());
            totQ = totQ.add(nz(it.getQuantity()));
            totO = totO.add(it.isShortClosed() ? nz(it.getQuantity()) : nz(it.getOrderedQuantity()));
            d.getItems().add(id);
        }
        d.setTotalQuantity(totQ);
        d.setOrderedQuantityTotal(totO);
        return d;
    }

    public SalesOffer toSalesOffer(OfferDto d) {
        SalesOffer o = new SalesOffer();
        o.setCustomerId(d.getCustomerId());
        o.setOfferDate(d.getOfferDate());
        o.setValidUntilDate(d.getValidUntilDate());
        o.setRevisionNo(d.getRevisionNo());
        o.setCurrency(d.getCurrency() == null ? "TRY" : d.getCurrency());
        o.setPaymentType(d.getPaymentType());
        o.setSalesRepresentativeId(d.getSalesRepresentativeId());
        o.setNotes(d.getNotes());
        o.setTerms(d.getTerms());
        for (OfferItemDto id : d.getItems()) {
            SalesOfferItem it = new SalesOfferItem();
            it.setProductId(id.getProductId());
            it.setQuantity(id.getQuantity());
            it.setUnit(id.getUnit());
            it.setUnitPrice(id.getUnitPrice());
            it.setVatRate(salesVat(id.getProductId(), id.getVatRate()));
            it.setDiscountRate(id.getDiscountRate() == null ? BigDecimal.ZERO : id.getDiscountRate());
            it.setDiscount2(id.getDiscount2() == null ? BigDecimal.ZERO : id.getDiscount2());
            it.setDiscount3(id.getDiscount3() == null ? BigDecimal.ZERO : id.getDiscount3());
            it.setDiscountAmount(id.getDiscountAmount() == null ? BigDecimal.ZERO : id.getDiscountAmount());
            it.setLotNo(id.getLotNo());
            it.setSerialNo(id.getSerialNo());
            it.setExpiryDate(id.getExpiryDate());
            it.setLineNote(id.getLineNote());
            it.setPriceSource(id.getPriceSource());
            it.setOffer(o);
            o.getItems().add(it);
        }
        return o;
    }

    // ---------------- Sales Order ----------------

    public OrderDto toDto(SalesOrder o) {
        OrderDto d = new OrderDto();
        d.setId(o.getId());
        d.setOrderNumber(o.getOrderNumber());
        d.setCustomerId(o.getCustomerId());
        d.setPartyName(customerName(o.getCustomerId()));
        d.setWarehouseId(o.getWarehouseId());
        d.setOrderDate(o.getOrderDate());
        d.setPromisedDeliveryDate(o.getPromisedDeliveryDate());
        d.setCustomerPoNumber(o.getCustomerPoNumber());
        d.setCurrency(o.getCurrency());
        d.setPaymentType(o.getPaymentType());
        d.setSalesRepresentativeId(o.getSalesRepresentativeId());
        d.setSalesRepresentativeLabel(salesRepLabel(o.getSalesRepresentativeId()));
        d.setStatus(o.getStatus().name());
        d.setNotes(o.getNotes());
        d.setApprovalRejectionReason(o.getApprovalRejectionReason());
        d.setSourceOfferId(o.getSourceOfferId());
        d.setShipToName(o.getShipToName());
        d.setShipToPhone(o.getShipToPhone());
        d.setShipToAddress(o.getShipToAddress());
        d.setShipToCity(o.getShipToCity());
        d.setShipToDistrict(o.getShipToDistrict());
        d.setShipToPostalCode(o.getShipToPostalCode());
        d.setDeliveryMethod(o.getDeliveryMethod());
        d.setShippingCarrier(o.getShippingCarrier());
        d.setSourceChannel(o.getSourceChannel());
        d.setChannelOrderNo(o.getChannelOrderNo());
        d.setShippingFee(o.getShippingFee());
        d.setPaymentStatus(o.getPaymentStatus());
        d.setPaymentMethod(o.getPaymentMethod());
        d.setPaymentReference(o.getPaymentReference());
        d.setPriceLockedAt(o.getPriceLockedAt());
        d.setNetTotal(o.getNetTotal());
        d.setDiscountTotal(o.getDiscountTotal());
        d.setVatTotal(o.getVatTotal());
        d.setGrandTotal(o.getGrandTotal());
        d.setVersion(o.getVersion());
        d.setRelatedDocuments(related(o.getCompanyId(), com.serp.service.DocumentChainService.SALES_ORDER, o.getId()));
        d.setLinkedDeliveryNoteCount(salesOrderDeliveryNoteRepository.findByIdOrderId(o.getId()).size());
        d.setLinkedInvoiceCount(salesOrderInvoiceRepository.findByIdOrderId(o.getId()).size());
        d.setShortClosed(o.isShortClosed());
        java.math.BigDecimal totQ = java.math.BigDecimal.ZERO;
        java.math.BigDecimal totD = java.math.BigDecimal.ZERO;
        java.math.BigDecimal totI = java.math.BigDecimal.ZERO;
        for (SalesOrderItem it : o.getItems()) {
            totQ = totQ.add(nz(it.getQuantity()));
            totD = totD.add(it.isShortClosed() ? nz(it.getQuantity()) : nz(it.getDispatchedQuantity()));
            totI = totI.add(it.isShortClosed() ? nz(it.getQuantity()) : nz(it.getInvoicedQuantity()));
        }
        d.setTotalQuantity(totQ);
        d.setDispatchedQuantityTotal(totD);
        d.setInvoicedQuantityTotal(totI);
        Map<Long, Product> products = productMap(o.getItems().stream().map(SalesOrderItem::getProductId).toList());
        for (SalesOrderItem it : o.getItems()) {
            OrderItemDto id = new OrderItemDto();
            id.setId(it.getId());
            id.setProductId(it.getProductId());
            Product p = products.get(it.getProductId());
            id.setProductName(name(p));
            id.setStockCode(p == null ? null : p.getStockCode());
            id.setQuantity(it.getQuantity());
            id.setUnit(it.getUnit());
            id.setUnitPrice(it.getUnitPrice());
            id.setVatRate(it.getVatRate());
            id.setDiscountRate(it.getDiscountRate());
            id.setDiscount2(it.getDiscount2());
            id.setDiscountAmount(it.getDiscountAmount());
            id.setLineTotal(it.getLineTotal());
            id.setDispatchedQuantity(it.getDispatchedQuantity());
            id.setInvoicedQuantity(it.getInvoicedQuantity());
            id.setRemainingQuantity(it.getRemainingDeliveryQuantity());
            id.setRemainingInvoiceQuantity(it.getRemainingInvoiceQuantity());
            id.setShortClosed(it.isShortClosed());
            id.setSourceOfferItemId(it.getSourceOfferItemId());
            id.setDiscount3(it.getDiscount3());
            id.setLotNo(it.getLotNo());
            id.setSerialNo(it.getSerialNo());
            id.setExpiryDate(it.getExpiryDate());
            id.setLineNote(it.getLineNote());
            id.setPriceSource(it.getPriceSource());
            if (p != null) {
                id.setCurrentStock(p.getCurrentStock());
                id.setQtyReserved(p.getQtyReserved());
                id.setAvailableStock(stockReservationService.availableStock(p));
                id.setQtyOnWay(p.getQtyOnWay());
            }
            d.getItems().add(id);
        }
        return d;
    }

    public SalesOrder toSalesOrder(OrderDto d) {
        SalesOrder o = new SalesOrder();
        o.setCustomerId(d.getCustomerId());
        o.setWarehouseId(d.getWarehouseId());
        o.setOrderDate(d.getOrderDate());
        o.setPromisedDeliveryDate(d.getPromisedDeliveryDate());
        o.setCustomerPoNumber(d.getCustomerPoNumber());
        o.setCurrency(d.getCurrency() == null ? "TRY" : d.getCurrency());
        o.setPaymentType(d.getPaymentType());
        o.setSalesRepresentativeId(d.getSalesRepresentativeId());
        o.setNotes(d.getNotes());
        // bkz. Faz S / S1e - yalnız teslimat bilgisi yazılabilir; kaynak/ödeme/fiyat kilidi alanlarını sistem yönetir.
        o.setShipToName(d.getShipToName());
        o.setShipToPhone(d.getShipToPhone());
        o.setShipToAddress(d.getShipToAddress());
        o.setShipToCity(d.getShipToCity());
        o.setShipToDistrict(d.getShipToDistrict());
        o.setShipToPostalCode(d.getShipToPostalCode());
        o.setDeliveryMethod(d.getDeliveryMethod());
        o.setShippingCarrier(d.getShippingCarrier());
        for (OrderItemDto id : d.getItems()) {
            SalesOrderItem it = new SalesOrderItem();
            it.setProductId(id.getProductId());
            it.setQuantity(id.getQuantity());
            it.setUnit(id.getUnit());
            it.setUnitPrice(id.getUnitPrice());
            it.setVatRate(salesVat(id.getProductId(), id.getVatRate()));
            it.setDiscountRate(id.getDiscountRate() == null ? BigDecimal.ZERO : id.getDiscountRate());
            it.setDiscount2(id.getDiscount2() == null ? BigDecimal.ZERO : id.getDiscount2());
            it.setDiscount3(id.getDiscount3() == null ? BigDecimal.ZERO : id.getDiscount3());
            it.setDiscountAmount(id.getDiscountAmount() == null ? BigDecimal.ZERO : id.getDiscountAmount());
            it.setLotNo(id.getLotNo());
            it.setSerialNo(id.getSerialNo());
            it.setExpiryDate(id.getExpiryDate());
            it.setLineNote(id.getLineNote());
            it.setPriceSource(id.getPriceSource());
            // bkz. PROGRESS madde 155 FAZ 9 — "Belge Çağır" istemci-taraflı içe aktarma: kaynak
            // Teklif kalemi referansı payload'dan gelir; kaydetme anında Teklif stat/adet takibi
            // SalesOrderService içinde işlenir (mera seçimde DEĞİL).
            it.setSourceOfferItemId(id.getSourceOfferItemId());
            it.setOrder(o);
            o.getItems().add(it);
        }
        return o;
    }

    // ---------------- Purchase Order ----------------

    public OrderDto toDto(PurchaseOrder o) {
        OrderDto d = new OrderDto();
        d.setId(o.getId());
        d.setOrderNumber(o.getOrderNumber());
        d.setSupplierId(o.getSupplierId());
        d.setPartyName(supplierName(o.getSupplierId()));
        d.setWarehouseId(o.getWarehouseId());
        d.setOrderDate(o.getOrderDate());
        d.setExpectedDeliveryDate(o.getExpectedDeliveryDate());
        d.setSupplierReferenceNumber(o.getSupplierReferenceNumber());
        d.setCurrency(o.getCurrency());
        d.setPaymentType(o.getPaymentType());
        d.setStatus(o.getStatus().name());
        d.setNotes(o.getNotes());
        d.setApprovalRejectionReason(o.getApprovalRejectionReason());
        d.setPurchaserUserId(o.getPurchaserUserId());
        d.setPurchaserLabel(o.getPurchaserUserId() == null ? null
                : userRepository.findById(o.getPurchaserUserId())
                        .map(u -> u.getFullName() != null && !u.getFullName().isBlank() ? u.getFullName() : u.getUsername())
                        .orElse(null));
        d.setDocumentDiscount(o.getDocumentDiscount());
        d.setNetTotal(o.getNetTotal());
        d.setDiscountTotal(o.getDiscountTotal());
        d.setVatTotal(o.getVatTotal());
        d.setGrandTotal(o.getGrandTotal());
        d.setVersion(o.getVersion());
        d.setRelatedDocuments(related(o.getCompanyId(), com.serp.service.DocumentChainService.PURCHASE_ORDER, o.getId()));
        d.setLinkedDeliveryNoteCount(purchaseOrderDeliveryNoteRepository.findByIdOrderId(o.getId()).size());
        d.setLinkedInvoiceCount(purchaseOrderInvoiceRepository.findByIdOrderId(o.getId()).size());
        // İç Talep bağı - ilk kalemden çözülür (tüm kalemler aynı talepten gelir - Belge Çağır tek talep aktarır).
        Long reqItemId = o.getItems().stream().map(PurchaseOrderItem::getSourceRequisitionItemId)
                .filter(java.util.Objects::nonNull).findFirst().orElse(null);
        if (reqItemId != null) {
            purchaseRequisitionItemRepository.findById(reqItemId).ifPresent(ri -> {
                d.setSourceRequisitionId(ri.getRequisitionId());
                d.setSourceRequisitionNo(purchaseRequisitionRepository.findById(ri.getRequisitionId())
                        .map(r -> r.getRequisitionNo()).orElse(null));
            });
        }
        Map<Long, Product> products = productMap(o.getItems().stream().map(PurchaseOrderItem::getProductId).toList());
        for (PurchaseOrderItem it : o.getItems()) {
            OrderItemDto id = new OrderItemDto();
            id.setId(it.getId());
            id.setProductId(it.getProductId());
            Product p = products.get(it.getProductId());
            id.setProductName(name(p));
            id.setStockCode(p == null ? null : p.getStockCode());
            id.setQuantity(it.getQuantity());
            id.setUnit(it.getUnit());
            id.setUnitPrice(it.getUnitPrice());
            id.setVatRate(it.getVatRate());
            id.setDiscountRate(it.getDiscountRate());
            id.setDiscount2(it.getDiscount2());
            id.setDiscount3(it.getDiscount3());
            id.setDiscountAmount(it.getDiscountAmount());
            id.setLineTotal(it.getLineTotal());
            id.setSourceRequisitionItemId(it.getSourceRequisitionItemId());
            id.setSourceDocLabel(d.getSourceRequisitionNo());
            id.setReceivedQuantity(it.getReceivedQuantity());
            id.setInvoicedQuantity(it.getInvoicedQuantity());
            id.setRemainingQuantity(nz(it.getQuantity()).subtract(nz(it.getReceivedQuantity())));
            if (p != null) {
                id.setCurrentStock(p.getCurrentStock());
                id.setQtyReserved(p.getQtyReserved());
                id.setAvailableStock(stockReservationService.availableStock(p));
                id.setQtyOnWay(p.getQtyOnWay());
            }
            d.getItems().add(id);
        }
        return d;
    }

    public PurchaseOrder toPurchaseOrder(OrderDto d) {
        PurchaseOrder o = new PurchaseOrder();
        o.setSupplierId(d.getSupplierId());
        o.setWarehouseId(d.getWarehouseId());
        o.setOrderDate(d.getOrderDate());
        o.setExpectedDeliveryDate(d.getExpectedDeliveryDate());
        o.setSupplierReferenceNumber(d.getSupplierReferenceNumber());
        o.setCurrency(d.getCurrency() == null ? "TRY" : d.getCurrency());
        o.setPaymentType(d.getPaymentType());
        o.setNotes(d.getNotes());
        o.setPurchaserUserId(d.getPurchaserUserId());
        o.setDocumentDiscount(d.getDocumentDiscount() == null ? BigDecimal.ZERO : d.getDocumentDiscount());
        for (OrderItemDto id : d.getItems()) {
            PurchaseOrderItem it = new PurchaseOrderItem();
            it.setProductId(id.getProductId());
            it.setQuantity(id.getQuantity());
            it.setUnit(id.getUnit());
            it.setUnitPrice(id.getUnitPrice());
            it.setVatRate(purchaseVat(id.getProductId(), id.getVatRate()));
            it.setDiscountRate(id.getDiscountRate() == null ? BigDecimal.ZERO : id.getDiscountRate());
            it.setDiscount2(id.getDiscount2() == null ? BigDecimal.ZERO : id.getDiscount2());
            it.setDiscount3(id.getDiscount3() == null ? BigDecimal.ZERO : id.getDiscount3());
            it.setDiscountAmount(id.getDiscountAmount() == null ? BigDecimal.ZERO : id.getDiscountAmount());
            it.setSourceRequisitionItemId(id.getSourceRequisitionItemId());
            it.setOrder(o);
            o.getItems().add(it);
        }
        return o;
    }

    // ---------------- helpers ----------------

    private Map<Long, Product> productMap(java.util.List<Long> ids) {
        Map<Long, Product> map = new HashMap<>();
        for (Product p : productRepository.findAllById(ids.stream().filter(java.util.Objects::nonNull).distinct().toList())) {
            map.put(p.getId(), p);
        }
        return map;
    }

    private String customerName(Long id) {
        return id == null ? null : customerRepository.findById(id).map(Customer::getCompanyName).orElse(null);
    }

    private String supplierName(Long id) {
        return id == null ? null : supplierRepository.findById(id).map(Supplier::getCompanyName).orElse(null);
    }

    private static String name(Product p) {
        return p == null ? null : p.getProductName();
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    /** DTO KDV oranı boşsa ürün kartındaki oran kullanılır (bkz. test.md LOGIC-05); ikisi de yoksa sessiz varsayılan uygulanmaz, kayıt reddedilir. */
    private BigDecimal salesVat(Long productId, BigDecimal dtoRate) {
        return dtoRate != null ? dtoRate : requireProductVat(productId, Product::getSalesVatRate);
    }

    private BigDecimal purchaseVat(Long productId, BigDecimal dtoRate) {
        return dtoRate != null ? dtoRate : requireProductVat(productId, Product::getPurchaseVatRate);
    }

    private BigDecimal requireProductVat(Long productId, java.util.function.Function<Product, BigDecimal> rateOf) {
        return (productId == null ? java.util.Optional.<BigDecimal>empty() : productRepository.findById(productId).map(rateOf))
                .orElseThrow(() -> new com.serp.service.BusinessRuleViolationException(
                        "Kalem için KDV oranı belirlenemedi: KDV oranını seçin veya ürün kartına KDV oranı girin."));
    }
}
