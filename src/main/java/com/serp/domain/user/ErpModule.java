package com.serp.domain.user;

public enum ErpModule {
    SALES,
    PURCHASE,
    INVENTORY,
    FINANCE,
    ACCOUNTING,
    // bkz. PROGRESS madde 115 QA bulgusu (FINDING-15) - /api/hr/** uç noktaları (personel,
    // bordro/maaş, izin) RbacGuardInterceptor kapsamı DIŞINDAYDI; kimliği doğrulanmış herkes
    // maaş verisine erişebiliyordu. HR modülü guard'a dahil edildi.
    HR,
    // bkz. PROGRESS madde 126 - "Fiyat ve Anlaşma Yönetimi" (Pricing & Contract Engine). Fiyat
    // listeleri / cari sözleşmeler / fiyat kuralları / audit ekranları bu modülde toplanır;
    // /api/v1/pricing/** RbacGuardInterceptor'da bu modüle map edilir.
    PRICING,
    // bkz. PROGRESS madde 127 - e-Defter Management Engine. /api/v1/edefter/** bu modüle map edilir;
    // GET -> VIEW, yazma -> EDIT, /sign|/submit|/lock-and-number -> APPROVE (RbacGuardInterceptor).
    EDEFTER,
    // bkz. PROGRESS madde 141 - WMS (Depo & Lojistik Yönetimi). Mevcut INVENTORY modülüne KARDEŞ
    // olarak eklendi (INVENTORY'e dahil EDİLMEDİ - kullanıcının açık isteği); /api/wms/** bu
    // modüle map edilir (RbacGuardInterceptor).
    WMS,
    SYSTEM
}
