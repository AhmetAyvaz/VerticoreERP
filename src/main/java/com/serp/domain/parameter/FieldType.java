package com.serp.domain.parameter;

/**
 * bkz. serp-spec.md SS13 (field_definitions).
 *
 * READ_ONLY_STATUS: kullanicinin doldurdugu bir input degil, sistem/servis
 * tarafindan HESAPLANAN durum bilgisi (orn. e-Fatura Mukellefiyet Sorgusu).
 * FieldDefinitionValidationService bu tip icin hicbir format/kisit
 * dogrulamasi uygulamaz (switch'te case'i yok - no-op); Kurulum'dan
 * Ekle/Duzenle ile deger girilemez, DTO uzerinden de kullanici girdisi
 * kabul edilmez (bkz. CustomerController/SupplierController - deger
 * her zaman ilgili lookup servisinden sunucu tarafinda yeniden hesaplanir).
 */
public enum FieldType {
    TEXT,
    NUMBER,
    DATE,
    DROPDOWN,
    READ_ONLY_STATUS
}
