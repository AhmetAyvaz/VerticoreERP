package com.serp.repository;

import com.serp.domain.inventory.Unit;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. UI/UX Yeniden Tasarım Paketi madde 2 - "Birim Tanımlama" tanım modülü. */
public interface UnitRepository extends JpaRepository<Unit, Long> {

    List<Unit> findByCompanyIdOrderBySortOrderAscNameAsc(Long companyId);

    List<Unit> findByCompanyIdAndIsActiveTrueOrderBySortOrderAscNameAsc(Long companyId);

    Optional<Unit> findByIdAndCompanyId(Long id, Long companyId);

    Optional<Unit> findByCompanyIdAndCodeIgnoreCase(Long companyId, String code);

    boolean existsByCompanyIdAndGibCode(Long companyId, String gibCode);

    boolean existsByCompanyIdAndGibCodeAndIdNot(Long companyId, String gibCode, Long id);

    boolean existsByCompanyIdAndCodeIgnoreCase(Long companyId, String code);

    boolean existsByCompanyIdAndCodeIgnoreCaseAndIdNot(Long companyId, String code, Long id);

    /** Birim herhangi bir yerde kullanılıyor mu (silme guard'ı): ürün kartı (silinmiş ürünler DAHİL - FK),
     * alternatif birim ve fatura/alış faturası/irsaliye kalemleri (unit_code, şirket bazlı). */
    @org.springframework.data.jpa.repository.Query(nativeQuery = true, value = """
            SELECT (
              EXISTS (SELECT 1 FROM products WHERE unit_id = :id OR secondary_unit_id = :id)
              OR EXISTS (SELECT 1 FROM product_units WHERE unit_id = :id)
              OR EXISTS (SELECT 1 FROM invoice_items ii JOIN invoices h ON h.id = ii.invoice_id
                         WHERE h.company_id = :companyId AND upper(ii.unit_code) = upper(:code))
              OR EXISTS (SELECT 1 FROM purchase_invoice_items pi JOIN purchase_invoices h ON h.id = pi.purchase_invoice_id
                         WHERE h.company_id = :companyId AND upper(pi.unit_code) = upper(:code))
              OR EXISTS (SELECT 1 FROM delivery_note_items di JOIN delivery_notes h ON h.id = di.delivery_note_id
                         WHERE h.company_id = :companyId AND upper(di.unit_code) = upper(:code))
            )
            """)
    boolean isReferenced(@org.springframework.data.repository.query.Param("id") Long id,
            @org.springframework.data.repository.query.Param("companyId") Long companyId,
            @org.springframework.data.repository.query.Param("code") String code);
}
