package com.serp.domain.hr;

/** bkz. PayrollAccountMapping sınıf yorumu - PERSONEL (tek çalışan, en spesifik) → DEPARTMAN
 * (master_data_items HR_DEPARTMENT) → ŞİRKET (şirket-geneli varsayılan, {@code
 * dimensionValueId=0} sentinel - kullanıcı kod değişikliği GEREKMEDEN bir rolün varsayılan
 * hesabını değiştirebilsin diye, bkz. PayrollAccountMappingResolverService sınıf yorumu) →
 * hiçbiri yoksa {@link PayrollAccountRole#defaultAccountCode()} (kod içi son çare). */
public enum PayrollAccountMappingDimensionType {
    PERSONEL,
    DEPARTMAN,
    SIRKET
}
