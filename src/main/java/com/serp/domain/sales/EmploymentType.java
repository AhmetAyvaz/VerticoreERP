package com.serp.domain.sales;

/**
 * bkz. PROGRESS madde 117 - Plasiyer çalışma statüsü.
 * <ul>
 *   <li>{@link #INTERNAL} - Bordrolu personel (maaşlı, prim opsiyonel).</li>
 *   <li>{@link #EXTERNAL} - Acente / dış satış temsilcisi (primli çalışır - {@code commissionRate}).</li>
 * </ul>
 */
public enum EmploymentType {
    INTERNAL,
    EXTERNAL
}
