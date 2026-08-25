package com.serp.domain.hr;

/** bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 3.A - "İşten Çıkarma
 * (Soft-Delete Guard)": veritabanında KESİNLİKLE DELETE çalıştırılamaz, yalnızca bu alan
 * TERMINATED'e çekilir. */
public enum EmployeeStatus {
    ACTIVE,
    TERMINATED
}
