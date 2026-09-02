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
    SYSTEM
}
