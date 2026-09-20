package com.serp.service;

import com.serp.domain.common.Direction;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.deliverynote.DeliveryNoteState;
import com.serp.domain.deliverynote.DeliveryNoteStatus;
import com.serp.domain.inventory.Product;
import com.serp.domain.order.OfferStatus;
import com.serp.domain.order.PurchaseOrder;
import com.serp.domain.order.PurchaseOrderItem;
import com.serp.domain.order.PurchaseOrderStatus;
import com.serp.domain.order.SalesOffer;
import com.serp.domain.order.SalesOfferItem;
import com.serp.domain.order.SalesOrder;
import com.serp.domain.order.SalesOrderItem;
import com.serp.domain.order.SalesOrderStatus;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseOrderRepository;
import com.serp.repository.SalesOfferRepository;
import com.serp.repository.SalesOrderRepository;
import com.serp.web.dto.SourceDocumentDto;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 155 (VERTICORE Satış/Sevkiyat/Faturalandırma Mimarisi) FAZ 2 —
 * "Belge Çağır" modalının kaynak listesi. Hedef belge tipine göre aktarılabilir (kalan
 * miktarı olan) kaynak belgeleri döner. SALT-OKUNUR; aktarım FAZ 3'te ayrı uçtan yapılır.
 *
 * <p>Hedef → kaynak eşlemesi (spec §3):
 * <ul>
 *   <li><b>ORDER</b> ← kabul edilmiş <b>OFFER</b> (tam siparişe dönüşmemiş)</li>
 *   <li><b>DELIVERY_NOTE</b> ← onaylı <b>ORDER</b> (kalan sevk miktarı &gt; 0)</li>
 *   <li><b>INVOICE</b> ← onaylı <b>DELIVERY_NOTE</b> (kalan fatura miktarı &gt; 0) VE
 *       <b>ORDER</b> (irsaliyesiz faturalama — kalan fatura miktarı &gt; 0)</li>
 * </ul>
 */
@Service
public class SourceDocumentService {

    /** Faturalanabilir irsaliye durumu (iş/GİB statüsü ne olursa olsun onaylandıysa faturalanabilir). */
    private static final Set<DeliveryNoteState> INVOICEABLE_DN_STATES = EnumSet.of(
            DeliveryNoteState.ONAYLANDI, DeliveryNoteState.HATA_ALINDI,
            DeliveryNoteState.GIB_ONAYLANDI, DeliveryNoteState.KISMI_ONAYLANDI);

    private final SalesOfferRepository salesOfferRepository;
    private final SalesOrderRepository salesOrderRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final DeliveryNoteRepository deliveryNoteRepository;
    private final ProductRepository productRepository;
    private final ExchangeRateService exchangeRateService;
    private final com.serp.repository.ProductTypeRepository productTypeRepository;

    public SourceDocumentService(SalesOfferRepository salesOfferRepository,
            SalesOrderRepository salesOrderRepository,
            PurchaseOrderRepository purchaseOrderRepository,
            DeliveryNoteRepository deliveryNoteRepository,
            ProductRepository productRepository,
            ExchangeRateService exchangeRateService,
            com.serp.repository.ProductTypeRepository productTypeRepository) {
        this.productTypeRepository = productTypeRepository;
        this.exchangeRateService = exchangeRateService;
        this.salesOfferRepository = salesOfferRepository;
        this.salesOrderRepository = salesOrderRepository;
        this.purchaseOrderRepository = purchaseOrderRepository;
        this.deliveryNoteRepository = deliveryNoteRepository;
        this.productRepository = productRepository;
    }

    public enum TargetType { ORDER, DELIVERY_NOTE, INVOICE }

    @Transactional(readOnly = true)
    public List<SourceDocumentDto.Group> available(Long companyId, TargetType target, Long customerId, String currency) {
        return available(companyId, target, customerId, currency, Direction.SALES);
    }

    /**
     * bkz. PROGRESS madde 161 FAZ 1 ("Belge Çağır" satın alma paritesi) — {@code direction}
     * PURCHASE ise {@code partyId} tedarikçi id'sidir ve kaynak listesi Satın Alma
     * Siparişi/İrsaliyesi zincirinden (SAS→GİRS→GFAT) türetilir. SALES ile birebir aynı
     * kalan-miktar/kalem-aktarım mantığı, yalnız sipariş/irsaliye/fatura tipleri satın alma
     * eşdeğerleriyle değişir. ORDER hedefi (Teklif→Sipariş) satın alma tarafında YOK — satın
     * alma siparişleri teklif zincirinden gelmez.
     */
    @Transactional(readOnly = true)
    public List<SourceDocumentDto.Group> available(Long companyId, TargetType target, Long partyId, String currency,
            Direction direction) {
        Direction dir = direction == null ? Direction.SALES : direction;
        if (dir == Direction.PURCHASE) {
            return switch (target) {
                case ORDER -> throw new BusinessRuleViolationException(
                        "Satın alma tarafında bu hedef belge tipi desteklenmiyor.");
                case DELIVERY_NOTE -> List.of(purchaseOrdersForDelivery(companyId, partyId, currency));
                case INVOICE -> List.of(
                        purchaseDeliveryNotesForInvoice(companyId, partyId),
                        purchaseOrdersForInvoice(companyId, partyId, currency));
            };
        }
        return switch (target) {
            case ORDER -> List.of(offersForOrder(companyId, partyId, currency));
            case DELIVERY_NOTE -> List.of(ordersForDelivery(companyId, partyId, currency));
            case INVOICE -> List.of(
                    deliveryNotesForInvoice(companyId, partyId),
                    ordersForInvoice(companyId, partyId, currency));
        };
    }

    // ─────────────────────────── ORDER ← OFFER ───────────────────────────

    private SourceDocumentDto.Group offersForOrder(Long companyId, Long customerId, String currency) {
        SourceDocumentDto.Group g = group("OFFER", "Açık Teklifler (Kabul Edilmiş)");
        for (SalesOffer o : salesOfferRepository.findByCompanyIdAndIsDeletedFalseOrderByIdDesc(companyId)) {
            if (o.getStatus() != OfferStatus.ACCEPTED) {
                continue;
            }
            if (!matches(customerId, o.getCustomerId()) || !matchesCurrency(currency, o.getCurrency())) {
                continue;
            }
            List<SalesOfferItem> open = o.getItems().stream()
                    .filter(i -> i.getRemainingOrderQuantity().signum() > 0).toList();
            if (open.isEmpty()) {
                continue;
            }
            SourceDocumentDto d = header(o.getId(), o.getOfferNumber(), o.getOfferDate(), o.getCurrency(),
                    "KABUL EDİLDİ", o.getGrandTotal(), null);
            Map<Long, Product> pm = products(open.stream().map(SalesOfferItem::getProductId).toList());
            BigDecimal tot = BigDecimal.ZERO;
            BigDecimal cons = BigDecimal.ZERO;
            for (SalesOfferItem i : open) {
                d.getLines().add(integ(line(i.getId(), i.getProductId(), pm.get(i.getProductId()), i.getUnit(),
                        i.getUnitPrice(), i.getVatRate(), i.getDiscountRate(), i.getDiscount2(), i.getDiscountAmount(),
                        i.getQuantity(), i.getOrderedQuantity(), i.getRemainingOrderQuantity()),
                        i.getDiscount3(), i.getLotNo(), i.getSerialNo(), i.getExpiryDate(), i.getLineNote()));
            }
            for (SalesOfferItem i : o.getItems()) {
                tot = tot.add(nz(i.getQuantity()));
                cons = cons.add(nz(i.getOrderedQuantity()));
            }
            d.setFulfilledPercent(pct(cons, tot));
            g.getDocuments().add(d);
        }
        return g;
    }

    // ─────────────────────────── DELIVERY_NOTE ← ORDER ───────────────────────────

    private SourceDocumentDto.Group ordersForDelivery(Long companyId, Long customerId, String currency) {
        SourceDocumentDto.Group g = group("ORDER", "Açık Siparişler (Sevk Edilmemiş)");
        for (SalesOrder o : openOrders(companyId, customerId, currency)) {
            List<SalesOrderItem> open = o.getItems().stream()
                    .filter(i -> i.getRemainingDeliveryQuantity().signum() > 0).toList();
            if (open.isEmpty()) {
                continue;
            }
            SourceDocumentDto d = header(o.getId(), o.getOrderNumber(), o.getOrderDate(), o.getCurrency(),
                    o.getStatus().name(), o.getGrandTotal(), null);
            Map<Long, Product> pm = products(open.stream().map(SalesOrderItem::getProductId).toList());
            BigDecimal tot = BigDecimal.ZERO;
            BigDecimal cons = BigDecimal.ZERO;
            for (SalesOrderItem i : open) {
                d.getLines().add(integ(line(i.getId(), i.getProductId(), pm.get(i.getProductId()), i.getUnit(),
                        i.getUnitPrice(), i.getVatRate(), i.getDiscountRate(), i.getDiscount2(), i.getDiscountAmount(),
                        i.getQuantity(), i.getDispatchedQuantity(), i.getRemainingDeliveryQuantity()),
                        i.getDiscount3(), i.getLotNo(), i.getSerialNo(), i.getExpiryDate(), i.getLineNote()));
            }
            for (SalesOrderItem i : o.getItems()) {
                tot = tot.add(nz(i.getQuantity()));
                cons = cons.add(i.isShortClosed() ? nz(i.getQuantity()) : nz(i.getDispatchedQuantity()));
            }
            d.setFulfilledPercent(pct(cons, tot));
            g.getDocuments().add(d);
        }
        return g;
    }

    // ─────────────────────────── INVOICE ← ORDER (irsaliyesiz) ───────────────────────────

    private SourceDocumentDto.Group ordersForInvoice(Long companyId, Long customerId, String currency) {
        SourceDocumentDto.Group g = group("ORDER", "Açık Siparişler (İrsaliyesiz Faturalama)");
        for (SalesOrder o : openOrders(companyId, customerId, currency)) {
            List<SalesOrderItem> open = o.getItems().stream()
                    .filter(i -> i.getRemainingInvoiceQuantity().signum() > 0).toList();
            if (open.isEmpty()) {
                continue;
            }
            SourceDocumentDto d = header(o.getId(), o.getOrderNumber(), o.getOrderDate(), o.getCurrency(),
                    o.getStatus().name(), o.getGrandTotal(), null);
            Map<Long, Product> pm = products(open.stream().map(SalesOrderItem::getProductId).toList());
            BigDecimal tot = BigDecimal.ZERO;
            BigDecimal cons = BigDecimal.ZERO;
            for (SalesOrderItem i : open) {
                d.getLines().add(integ(line(i.getId(), i.getProductId(), pm.get(i.getProductId()), i.getUnit(),
                        i.getUnitPrice(), i.getVatRate(), i.getDiscountRate(), i.getDiscount2(), i.getDiscountAmount(),
                        i.getQuantity(), i.getInvoicedQuantity(), i.getRemainingInvoiceQuantity()),
                        i.getDiscount3(), i.getLotNo(), i.getSerialNo(), i.getExpiryDate(), i.getLineNote()));
            }
            for (SalesOrderItem i : o.getItems()) {
                tot = tot.add(nz(i.getQuantity()));
                cons = cons.add(i.isShortClosed() ? nz(i.getQuantity()) : nz(i.getInvoicedQuantity()));
            }
            d.setFulfilledPercent(pct(cons, tot));
            g.getDocuments().add(d);
        }
        return g;
    }

    // ─────────────────────────── INVOICE ← DELIVERY_NOTE ───────────────────────────

    private SourceDocumentDto.Group deliveryNotesForInvoice(Long companyId, Long customerId) {
        SourceDocumentDto.Group g = group("DELIVERY_NOTE", "Açık İrsaliyeler (Faturalanmamış)");
        for (DeliveryNote dn : deliveryNoteRepository.findByCompanyIdAndIsDeletedFalseOrderByIdDesc(companyId)) {
            if (dn.getDirection() != Direction.SALES || dn.getStatus() == DeliveryNoteStatus.CANCELLED) {
                continue;
            }
            if (dn.getState() == null || !INVOICEABLE_DN_STATES.contains(dn.getState())) {
                continue;
            }
            if (!matches(customerId, dn.getPartyId())) {
                continue;
            }
            List<DeliveryNoteItem> open = dn.getItems().stream()
                    .filter(i -> i.getRemainingInvoiceQuantity().signum() > 0).toList();
            if (open.isEmpty()) {
                continue;
            }
            SourceDocumentDto d = header(dn.getId(), dn.getDeliveryNoteNumber(), dn.getDeliveryDate(), "TRY",
                    dn.getState().name(), null, null);
            Map<Long, Product> pm = products(open.stream().map(DeliveryNoteItem::getProductId).toList());
            BigDecimal tot = BigDecimal.ZERO;
            BigDecimal cons = BigDecimal.ZERO;
            for (DeliveryNoteItem i : open) {
                d.getLines().add(integ(line(i.getId(), i.getProductId(), pm.get(i.getProductId()), null,
                        i.getUnitPrice(), i.getVatRate(), i.getDiscount1(), i.getDiscount2(), null,
                        i.getInvoiceableQuantity(), i.getInvoicedQuantity(), i.getRemainingInvoiceQuantity()),
                        i.getDiscount3(), i.getLotNo(), i.getSerialNo(), i.getExpiryDate(), i.getNotes()));
            }
            for (DeliveryNoteItem i : dn.getItems()) {
                tot = tot.add(nz(i.getInvoiceableQuantity()));
                cons = cons.add(i.isInvoiceShortClosed() ? nz(i.getInvoiceableQuantity()) : nz(i.getInvoicedQuantity()));
            }
            d.setFulfilledPercent(pct(cons, tot));
            g.getDocuments().add(d);
        }
        return g;
    }

    // ─────────────────────────── DELIVERY_NOTE(PURCHASE) ← ORDER(PURCHASE) ───────────────────────────

    private SourceDocumentDto.Group purchaseOrdersForDelivery(Long companyId, Long supplierId, String currency) {
        SourceDocumentDto.Group g = group("ORDER", "Açık Siparişler (Mal Kabul Edilmemiş)");
        // bkz. PROGRESS madde 161 FAZ 3 - DeliveryNote'ın kendi para birimi YOK (miktar/lojistik
        // belgesi, fiyat bilgi amaçlı taşınır) - burada currency filtresi/dönüşümü ANLAMSIZ,
        // her para biriminden sipariş listelenir.
        for (PurchaseOrder o : openPurchaseOrders(companyId, supplierId)) {
            // bkz. PROGRESS madde 161 FAZ 6 - HİZMET kalemlerin fiziksel mal kabulü/irsaliyesi
            // OLMAZ (hizmetin deposu yok); bu kalemler burada FİLTRELENİR, yalnız irsaliyesiz
            // doğrudan Sipariş→Fatura zincirinde (purchaseOrdersForInvoice) görünürler.
            Map<Long, Product> allPm = products(o.getItems().stream().map(PurchaseOrderItem::getProductId).toList());
            List<PurchaseOrderItem> open = o.getItems().stream()
                    .filter(i -> i.getRemainingReceiveQuantity().signum() > 0)
                    .filter(i -> !isService(allPm.get(i.getProductId())))
                    .toList();
            if (open.isEmpty()) {
                continue;
            }
            SourceDocumentDto d = header(o.getId(), o.getOrderNumber(), o.getOrderDate(), o.getCurrency(),
                    o.getStatus().name(), o.getGrandTotal(), null);
            BigDecimal tot = BigDecimal.ZERO;
            BigDecimal cons = BigDecimal.ZERO;
            for (PurchaseOrderItem i : open) {
                d.getLines().add(line(i.getId(), i.getProductId(), allPm.get(i.getProductId()), i.getUnit(),
                        i.getUnitPrice(), i.getVatRate(), i.getDiscountRate(), i.getDiscount2(), i.getDiscountAmount(),
                        i.getQuantity(), i.getReceivedQuantity(), i.getRemainingReceiveQuantity()));
            }
            for (PurchaseOrderItem i : o.getItems()) {
                tot = tot.add(nz(i.getQuantity()));
                cons = cons.add(nz(i.getReceivedQuantity()));
            }
            d.setFulfilledPercent(pct(cons, tot));
            g.getDocuments().add(d);
        }
        return g;
    }

    // ─────────────────────────── INVOICE(PURCHASE) ← ORDER(PURCHASE) (irsaliyesiz) ───────────────────────────

    private SourceDocumentDto.Group purchaseOrdersForInvoice(Long companyId, Long supplierId, String currency) {
        SourceDocumentDto.Group g = group("ORDER", "Açık Siparişler (İrsaliyesiz Faturalama)");
        for (PurchaseOrder o : openPurchaseOrders(companyId, supplierId)) {
            List<PurchaseOrderItem> open = o.getItems().stream()
                    .filter(i -> i.getRemainingInvoiceQuantity().signum() > 0).toList();
            if (open.isEmpty()) {
                continue;
            }
            SourceDocumentDto d = header(o.getId(), o.getOrderNumber(), o.getOrderDate(), o.getCurrency(),
                    o.getStatus().name(), o.getGrandTotal(), null);
            Map<Long, Product> pm = products(open.stream().map(PurchaseOrderItem::getProductId).toList());
            BigDecimal tot = BigDecimal.ZERO;
            BigDecimal cons = BigDecimal.ZERO;
            // bkz. PROGRESS madde 161 FAZ 3 - kaynak sipariş hedef faturadan FARKLI para
            // biriminde olabilir; sert engel yerine ExchangeRateService ile (bugünün TCMB kuru -
            // gerçek fatura tarihi henüz belirlenmediği için önizleme yaklaşıklaması, kullanıcı
            // faturayı kaydetmeden önce birim fiyatı elle düzeltebilir) dönüştürülür, orijinal
            // para birimi/tutar denetim izi için satırda saklanır.
            for (PurchaseOrderItem i : open) {
                SourceDocumentDto.Line l = line(i.getId(), i.getProductId(), pm.get(i.getProductId()), i.getUnit(),
                        i.getUnitPrice(), i.getVatRate(), i.getDiscountRate(), i.getDiscount2(), i.getDiscountAmount(),
                        i.getQuantity(), i.getInvoicedQuantity(), i.getRemainingInvoiceQuantity());
                applyCurrencyConversion(companyId, l, o.getCurrency(), currency);
                d.getLines().add(l);
            }
            for (PurchaseOrderItem i : o.getItems()) {
                tot = tot.add(nz(i.getQuantity()));
                cons = cons.add(nz(i.getInvoicedQuantity()));
            }
            d.setFulfilledPercent(pct(cons, tot));
            g.getDocuments().add(d);
        }
        return g;
    }

    /** bkz. PROGRESS madde 161 FAZ 3 - {@code sourceCurrency} (kaynak belge) ile {@code targetCurrency}
     * (hedef belge, Belge Çağır'a geçirilen {@code currency} parametresi) FARKLIYSA satırın
     * {@code unitPrice}'ını hedef para birimine çevirir, orijinalini saklar. TCMB kuru o tarihte/
     * öncesinde HİÇ yoksa (ExchangeRateService "Strict Historical Currency Guard") dönüşüm
     * uygulanmaz, satır KAYNAK para biriminde ham kalır (kullanıcı elle düzeltir) - modal
     * bu yüzden ASLA 500 hatası almaz. */
    private void applyCurrencyConversion(Long companyId, SourceDocumentDto.Line l, String sourceCurrency, String targetCurrency) {
        String src = sourceCurrency == null || sourceCurrency.isBlank() ? "TRY" : sourceCurrency.toUpperCase();
        String tgt = targetCurrency == null || targetCurrency.isBlank() ? null : targetCurrency.toUpperCase();
        if (tgt == null || tgt.equals(src) || l.getUnitPrice() == null) {
            return;
        }
        try {
            BigDecimal converted = exchangeRateService.convert(companyId, l.getUnitPrice(), src, tgt, java.time.LocalDate.now());
            l.setOriginalCurrency(src);
            l.setOriginalUnitPrice(l.getUnitPrice());
            l.setUnitPrice(converted.setScale(4, RoundingMode.HALF_UP));
        } catch (RuntimeException ignored) {
            // TCMB kuru bulunamadı - dönüşüm atlanır, satır kaynak para biriminde kalır.
        }
    }

    // ─────────────────────────── INVOICE(PURCHASE) ← DELIVERY_NOTE(PURCHASE) ───────────────────────────

    private SourceDocumentDto.Group purchaseDeliveryNotesForInvoice(Long companyId, Long supplierId) {
        SourceDocumentDto.Group g = group("DELIVERY_NOTE", "Açık İrsaliyeler (Faturalanmamış)");
        for (DeliveryNote dn : deliveryNoteRepository.findByCompanyIdAndIsDeletedFalseOrderByIdDesc(companyId)) {
            if (dn.getDirection() != Direction.PURCHASE || dn.getStatus() == DeliveryNoteStatus.CANCELLED) {
                continue;
            }
            if (dn.getState() == null || !INVOICEABLE_DN_STATES.contains(dn.getState())) {
                continue;
            }
            if (!matches(supplierId, dn.getPartyId())) {
                continue;
            }
            List<DeliveryNoteItem> open = dn.getItems().stream()
                    .filter(i -> i.getRemainingInvoiceQuantity().signum() > 0).toList();
            if (open.isEmpty()) {
                continue;
            }
            SourceDocumentDto d = header(dn.getId(), dn.getDeliveryNoteNumber(), dn.getDeliveryDate(), "TRY",
                    dn.getState().name(), null, null);
            Map<Long, Product> pm = products(open.stream().map(DeliveryNoteItem::getProductId).toList());
            BigDecimal tot = BigDecimal.ZERO;
            BigDecimal cons = BigDecimal.ZERO;
            for (DeliveryNoteItem i : open) {
                d.getLines().add(line(i.getId(), i.getProductId(), pm.get(i.getProductId()), null,
                        i.getUnitPrice(), i.getVatRate(), i.getDiscount1(), i.getDiscount2(), null,
                        i.getInvoiceableQuantity(), i.getInvoicedQuantity(), i.getRemainingInvoiceQuantity()));
            }
            for (DeliveryNoteItem i : dn.getItems()) {
                tot = tot.add(nz(i.getInvoiceableQuantity()));
                cons = cons.add(nz(i.getInvoicedQuantity()));
            }
            d.setFulfilledPercent(pct(cons, tot));
            g.getDocuments().add(d);
        }
        return g;
    }

    /** bkz. PROGRESS madde 161 FAZ 3 - eskiden {@code currency} parametresiyle FARKLI para
     * birimindeki siparişleri tamamen filtreliyordu (sert engel); artık filtrelemiyor -
     * dönüşüm/orijinal para birimi denetimi satır seviyesinde {@link #applyCurrencyConversion}
     * ile yapılıyor (yalnızca INVOICE hedefinde anlamlı, DELIVERY_NOTE'ın para birimi yok). */
    private List<PurchaseOrder> openPurchaseOrders(Long companyId, Long supplierId) {
        List<PurchaseOrder> out = new ArrayList<>();
        for (PurchaseOrder o : purchaseOrderRepository.findByCompanyIdAndIsDeletedFalseOrderByIdDesc(companyId)) {
            if (o.getStatus() != PurchaseOrderStatus.APPROVED && o.getStatus() != PurchaseOrderStatus.PARTIALLY_RECEIVED) {
                continue;
            }
            if (matches(supplierId, o.getSupplierId())) {
                out.add(o);
            }
        }
        return out;
    }

    // ─────────────────────────── yardımcılar ───────────────────────────

    private List<SalesOrder> openOrders(Long companyId, Long customerId, String currency) {
        List<SalesOrder> out = new ArrayList<>();
        for (SalesOrder o : salesOrderRepository.findByCompanyIdAndIsDeletedFalseOrderByIdDesc(companyId)) {
            if (o.getStatus() != SalesOrderStatus.APPROVED && o.getStatus() != SalesOrderStatus.PARTIALLY_FULFILLED) {
                continue;
            }
            if (matches(customerId, o.getCustomerId()) && matchesCurrency(currency, o.getCurrency())) {
                out.add(o);
            }
        }
        return out;
    }

    private static SourceDocumentDto.Group group(String type, String label) {
        SourceDocumentDto.Group g = new SourceDocumentDto.Group();
        g.setSourceType(type);
        g.setLabel(label);
        return g;
    }

    private static SourceDocumentDto header(Long id, String number, java.time.LocalDate date, String currency,
            String statusLabel, BigDecimal grandTotal, String addressLabel) {
        SourceDocumentDto d = new SourceDocumentDto();
        d.setId(id);
        d.setNumber(number);
        d.setDate(date);
        d.setCurrency(currency == null ? "TRY" : currency);
        d.setStatusLabel(statusLabel);
        d.setGrandTotal(grandTotal);
        d.setAddressLabel(addressLabel);
        return d;
    }

    private static SourceDocumentDto.Line line(Long lineId, Long productId, Product p, String unit,
            BigDecimal unitPrice, BigDecimal vatRate, BigDecimal discountRate, BigDecimal discount2,
            BigDecimal discountAmount, BigDecimal docQty, BigDecimal consumed, BigDecimal remaining) {
        SourceDocumentDto.Line l = new SourceDocumentDto.Line();
        l.setSourceLineId(lineId);
        l.setProductId(productId);
        l.setProductName(p == null ? null : p.getProductName());
        l.setStockCode(p == null ? null : p.getStockCode());
        l.setUnit(unit != null ? unit : (p == null ? null : p.getUnit()));
        l.setUnitPrice(unitPrice);
        l.setVatRate(vatRate);
        l.setDiscountRate(discountRate);
        l.setDiscount2(discount2);
        l.setDiscountAmount(discountAmount);
        l.setDocumentQuantity(docQty);
        l.setConsumedQuantity(consumed);
        l.setRemainingQuantity(remaining);
        return l;
    }

    /** bkz. PROGRESS madde 155 FAZ 9 — satır bütünlüğü alanları (istemci-taraflı içe aktarmada
     * kaynak belgeden faturaya kadar veri kaybı olmadan taşınır). */
    private static SourceDocumentDto.Line integ(SourceDocumentDto.Line l, BigDecimal d3,
            String lot, String serial, java.time.LocalDate exp, String note) {
        l.setDiscount3(d3);
        l.setLotNo(lot);
        l.setSerialNo(serial);
        l.setExpiryDate(exp);
        l.setLineNote(note);
        return l;
    }

    private Map<Long, Product> products(List<Long> ids) {
        List<Long> clean = ids.stream().filter(java.util.Objects::nonNull).distinct().toList();
        if (clean.isEmpty()) {
            return Map.of();
        }
        return productRepository.findAllById(clean).stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));
    }

    private static boolean matches(Long wanted, Long actual) {
        return wanted == null || wanted.equals(actual);
    }

    private static boolean matchesCurrency(String wanted, String actual) {
        return wanted == null || wanted.isBlank() || wanted.equalsIgnoreCase(actual == null ? "TRY" : actual);
    }

    /** bkz. PROGRESS madde 161 FAZ 6 - ürünün tipi "Hizmet Ürünü (Stok Takibi Yapılmaz)" işaretli mi
     * (Ürün Tip Listesi'ndeki {@code is_service}). Ürün henüz çözülememişse (silinmiş/bulunamayan id)
     * güvenli taraf: HİZMET SAYILMAZ (filtrelenmez). */
    private boolean isService(Product p) {
        return p != null
                && p.getProductType() != null
                && productTypeRepository.existsByCompanyIdAndCodeIgnoreCaseAndIsServiceTrueAndIsDeletedFalse(
                        p.getCompanyId(), p.getProductType());
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static BigDecimal pct(BigDecimal part, BigDecimal whole) {
        if (whole == null || whole.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        return nz(part).multiply(BigDecimal.valueOf(100)).divide(whole, 0, RoundingMode.HALF_UP);
    }
}
