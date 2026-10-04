package com.serp.service;

/**
 * bkz. Faz S / S3d - vitrinin SMS gönderim kapısı. Varsayılan uygulama şirketin mevcut SMS ayarlarını ({@link SmsService}) kullanır;
 * İleti Merkezi'ne özel eşleme S7'de aynı arayüzün arkasına eklenir. Testlerde yakalayıcı bir uygulama ile değiştirilir.
 */
public interface SmsGateway {

    /** @return gönderim başarılıysa true; sağlayıcı yapılandırılmamış ya da hata verdiyse false. */
    boolean send(Long companyId, String phoneE164Digits, String message);
}
