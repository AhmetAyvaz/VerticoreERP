package com.serp.service;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockLot;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockLotRepository;
import com.serp.repository.TraceabilityRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * bkz. PROGRESS madde 134 FAZ C ([TC-DEPO-002 / TC-MIZAN-009]) - Seri/Lot İzlenebilirlik Matrisi.
 * Bir lotun tam yaşam döngüsü: hangi tedarikçiden / hangi alış belgesiyle girdi → depoda kalan →
 * hangi müşteriye / hangi satış belgesiyle çıktı. (Geri çağırma / şikâyet kök-neden analizi.)
 *
 * <p>Kaynak: belge kalemlerine yazılan {@code lot_no} (alış faturası kabul + FEFO çıkışında satış
 * faturası kalemine geri yazılır). Sınırlı: bir satış birden çok lotu FEFO ile tükettiğinde
 * kaleme yalnız İLK lot yazılır (mevcut {@link StockLotService#issue} davranışı) - bu durumda
 * matris o kalemi ilk lota atfeder.
 */
@Service
public class TraceabilityService {

    private final TraceabilityRepository traceabilityRepository;
    private final StockLotRepository stockLotRepository;
    private final ProductRepository productRepository;

    public TraceabilityService(TraceabilityRepository traceabilityRepository,
            StockLotRepository stockLotRepository, ProductRepository productRepository) {
        this.traceabilityRepository = traceabilityRepository;
        this.stockLotRepository = stockLotRepository;
        this.productRepository = productRepository;
    }

    public Matrix trace(Long companyId, Long productId, String lotNo) {
        String lot = (lotNo == null || lotNo.isBlank()) ? null : lotNo.trim();
        Product p = productRepository.findById(productId).orElse(null);

        List<Node> inbound = new ArrayList<>();
        inbound.addAll(map(traceabilityRepository.inboundByPurchaseInvoice(companyId, productId, lot), "IN"));
        inbound.addAll(map(traceabilityRepository.inboundByDeliveryNote(companyId, productId, lot), "IN"));

        List<Node> outbound = new ArrayList<>();
        outbound.addAll(map(traceabilityRepository.outboundBySalesInvoice(companyId, productId, lot), "OUT"));
        outbound.addAll(map(traceabilityRepository.outboundByDeliveryNote(companyId, productId, lot), "OUT"));

        List<OnHand> onHand = new ArrayList<>();
        for (StockLot sl : stockLotRepository.findByCompanyIdAndProductIdOrderByExpiryDateAscIdAsc(companyId, productId)) {
            if (lot != null && !lot.equals(sl.getLotNo())) {
                continue;
            }
            if (nz(sl.getQtyOnHand()).signum() == 0) {
                continue;
            }
            onHand.add(new OnHand(sl.getLotNo(), sl.getSerialNo(), sl.getWarehouseId(), sl.getExpiryDate(),
                    sl.getQtyOnHand(), sl.getStatus(), sl.getSupplierBatchRef()));
        }

        BigDecimal totalIn = inbound.stream().map(Node::quantity).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalOut = outbound.stream().map(Node::quantity).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalOnHand = onHand.stream().map(OnHand::quantity).reduce(BigDecimal.ZERO, BigDecimal::add);

        return new Matrix(productId, p == null ? null : p.getStockCode(), p == null ? null : p.getProductName(),
                lot, inbound, outbound, onHand, totalIn, totalOut, totalOnHand);
    }

    private static List<Node> map(List<Object[]> rows, String direction) {
        List<Node> out = new ArrayList<>();
        for (Object[] r : rows) {
            out.add(new Node(
                    str(r[0]), str(r[1]), str(r[2]), toLocalDate(r[3]),
                    str(r[4]), toBig(r[5]), direction));
        }
        return out;
    }

    private static String str(Object o) {
        return o == null ? null : o.toString();
    }

    private static LocalDate toLocalDate(Object o) {
        if (o == null) {
            return null;
        }
        if (o instanceof java.sql.Date d) {
            return d.toLocalDate();
        }
        if (o instanceof java.sql.Timestamp ts) {
            return ts.toLocalDateTime().toLocalDate();
        }
        if (o instanceof LocalDate ld) {
            return ld;
        }
        return LocalDate.parse(o.toString().substring(0, 10));
    }

    private static BigDecimal toBig(Object o) {
        if (o == null) {
            return BigDecimal.ZERO;
        }
        return o instanceof BigDecimal b ? b : new BigDecimal(o.toString());
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    public record Node(String lotNo, String sourceType, String sourceNumber, LocalDate movementDate,
            String partyName, BigDecimal quantity, String direction) {}

    public record OnHand(String lotNo, String serialNo, Long warehouseId, LocalDate expiryDate,
            BigDecimal quantity, String status, String supplierBatchRef) {}

    public record Matrix(Long productId, String stockCode, String productName, String lotNo,
            List<Node> inbound, List<Node> outbound, List<OnHand> onHand,
            BigDecimal totalIn, BigDecimal totalOut, BigDecimal totalOnHand) {}
}
