package com.serp.repository;

import com.serp.domain.inventory.StockLot;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * bkz. PROGRESS madde 134 FAZ C ([TC-DEPO-002 / TC-MIZAN-009]) - Seri/Lot İzlenebilirlik Matrisi.
 * Belge kalemlerine (alış/satış faturası, irsaliye) yazılan {@code lot_no} üzerinden bir lotun
 * hangi tedarikçiden geldiğini ve hangi müşteriye/satış faturasına çıktığını çıkarır.
 */
public interface TraceabilityRepository extends JpaRepository<StockLot, Long> {

    /** Bir ürün (ops. lot) için ALIŞ tarafı: tedarikçi + alış faturası kırılımı. */
    @Query(nativeQuery = true, value = """
            SELECT COALESCE(pii.lot_no,'')              AS lot_no,
                   'PURCHASE_INVOICE'                   AS source_type,
                   pi.invoice_number                    AS source_number,
                   pi.invoice_date                      AS movement_date,
                   COALESCE(s.company_name, CONCAT('#', pi.supplier_id)) AS party_name,
                   SUM(COALESCE(pii.catch_weight, pii.quantity)) AS quantity
            FROM purchase_invoice_items pii
            JOIN purchase_invoices pi ON pi.id = pii.purchase_invoice_id
            LEFT JOIN suppliers s ON s.id = pi.supplier_id
            WHERE pi.company_id = :companyId AND pii.product_id = :productId
              AND (CAST(:lotNo AS text) IS NULL OR pii.lot_no = :lotNo)
              AND pii.lot_no IS NOT NULL
            GROUP BY pii.lot_no, pi.invoice_number, pi.invoice_date, s.company_name, pi.supplier_id
            ORDER BY pi.invoice_date
            """)
    List<Object[]> inboundByPurchaseInvoice(@Param("companyId") Long companyId,
            @Param("productId") Long productId, @Param("lotNo") String lotNo);

    /** ALIŞ irsaliyesi tarafı (direction = 'PURCHASE'). */
    @Query(nativeQuery = true, value = """
            SELECT COALESCE(dni.lot_no,'')  AS lot_no,
                   'PURCHASE_DELIVERY_NOTE' AS source_type,
                   dn.delivery_note_number  AS source_number,
                   dn.delivery_date         AS movement_date,
                   COALESCE(s.company_name, CONCAT('#', dn.party_id)) AS party_name,
                   SUM(COALESCE(dni.catch_weight, dni.quantity)) AS quantity
            FROM delivery_note_items dni
            JOIN delivery_notes dn ON dn.id = dni.delivery_note_id
            LEFT JOIN suppliers s ON s.id = dn.party_id AND dn.party_type = 'SUPPLIER'
            WHERE dn.company_id = :companyId AND dni.product_id = :productId
              AND dn.direction = 'PURCHASE' AND dni.lot_no IS NOT NULL
              AND (CAST(:lotNo AS text) IS NULL OR dni.lot_no = :lotNo)
            GROUP BY dni.lot_no, dn.delivery_note_number, dn.delivery_date, s.company_name, dn.party_id
            ORDER BY dn.delivery_date
            """)
    List<Object[]> inboundByDeliveryNote(@Param("companyId") Long companyId,
            @Param("productId") Long productId, @Param("lotNo") String lotNo);

    /** SATIŞ tarafı: müşteri + satış faturası kırılımı. */
    @Query(nativeQuery = true, value = """
            SELECT COALESCE(ii.lot_no,'')   AS lot_no,
                   'SALES_INVOICE'          AS source_type,
                   i.invoice_number         AS source_number,
                   i.invoice_date           AS movement_date,
                   COALESCE(c.company_name, CONCAT('#', i.customer_id)) AS party_name,
                   SUM(COALESCE(ii.catch_weight, ii.quantity)) AS quantity
            FROM invoice_items ii
            JOIN invoices i ON i.id = ii.invoice_id
            LEFT JOIN customers c ON c.id = i.customer_id
            WHERE i.company_id = :companyId AND ii.product_id = :productId
              AND ii.lot_no IS NOT NULL
              AND (CAST(:lotNo AS text) IS NULL OR ii.lot_no = :lotNo)
            GROUP BY ii.lot_no, i.invoice_number, i.invoice_date, c.company_name, i.customer_id
            ORDER BY i.invoice_date
            """)
    List<Object[]> outboundBySalesInvoice(@Param("companyId") Long companyId,
            @Param("productId") Long productId, @Param("lotNo") String lotNo);

    /** SATIŞ irsaliyesi tarafı (direction = 'SALES'). */
    @Query(nativeQuery = true, value = """
            SELECT COALESCE(dni.lot_no,'')  AS lot_no,
                   'SALES_DELIVERY_NOTE'    AS source_type,
                   dn.delivery_note_number  AS source_number,
                   dn.delivery_date         AS movement_date,
                   COALESCE(c.company_name, CONCAT('#', dn.party_id)) AS party_name,
                   SUM(COALESCE(dni.catch_weight, dni.quantity)) AS quantity
            FROM delivery_note_items dni
            JOIN delivery_notes dn ON dn.id = dni.delivery_note_id
            LEFT JOIN customers c ON c.id = dn.party_id AND dn.party_type = 'CUSTOMER'
            WHERE dn.company_id = :companyId AND dni.product_id = :productId
              AND dn.direction = 'SALES' AND dni.lot_no IS NOT NULL
              AND (CAST(:lotNo AS text) IS NULL OR dni.lot_no = :lotNo)
            GROUP BY dni.lot_no, dn.delivery_note_number, dn.delivery_date, c.company_name, dn.party_id
            ORDER BY dn.delivery_date
            """)
    List<Object[]> outboundByDeliveryNote(@Param("companyId") Long companyId,
            @Param("productId") Long productId, @Param("lotNo") String lotNo);
}
