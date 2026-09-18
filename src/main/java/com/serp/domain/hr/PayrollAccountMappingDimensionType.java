package com.serp.domain.hr;

/** bkz. PayrollAccountMapping sınıf yorumu - PERSONEL (tek çalışan, en spesifik) → DEPARTMAN
 * (master_data_items HR_DEPARTMENT) → hiçbiri yoksa sistemdeki sabit hesap. */
public enum PayrollAccountMappingDimensionType {
    PERSONEL,
    DEPARTMAN
}
