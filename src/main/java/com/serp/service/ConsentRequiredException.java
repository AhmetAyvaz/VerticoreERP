package com.serp.service;

/** bkz. Faz S / S3d - yeni hesap açılacak ama üyelik koşulları + KVKK onayı verilmedi; arayüz onay adımını gösterip tekrar dener. */
public class ConsentRequiredException extends BusinessRuleViolationException {

    public ConsentRequiredException() {
        super("Üyelik koşullarını ve KVKK aydınlatma metnini okuduğunuzu onaylamanız gerekir.");
    }
}
