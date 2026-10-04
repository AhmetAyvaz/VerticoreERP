package com.serp.service;

import org.springframework.stereotype.Component;

/** bkz. Faz S / S3d - {@link SmsGateway}'in varsayılan uygulaması: şirketin Kontrol Paneli'ndeki SMS ayarlarıyla gönderir. */
@Component
public class SmsServiceGateway implements SmsGateway {

    private final SmsService smsService;

    public SmsServiceGateway(SmsService smsService) {
        this.smsService = smsService;
    }

    @Override
    public boolean send(Long companyId, String phoneE164Digits, String message) {
        return smsService.send(companyId, phoneE164Digits, message).success();
    }
}
