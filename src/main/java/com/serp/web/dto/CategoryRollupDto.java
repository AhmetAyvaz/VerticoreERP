package com.serp.web.dto;

import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Getter;

/** bkz. GÖREV bölüm 3.C.3 (Miras Alma / Recursive CTE raporlama). */
@Getter
@AllArgsConstructor
public class CategoryRollupDto {
    private Long categoryId;
    /** Bu kategori VE tum alt kategorilerdeki urunlerin toplam guncel stogu. */
    private BigDecimal totalStockWithDescendants;
    /** Ayni kapsamdaki toplam urun sayisi. */
    private long productCount;
}
