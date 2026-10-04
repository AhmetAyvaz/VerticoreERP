package com.serp.service;

/** bkz. Faz S / S3b2 - parola doğru ama hesapta iki adımlı doğrulama açık ve kod gönderilmedi (arayüz kod ister; hatalı deneme sayılmaz). */
public class TotpRequiredException extends BusinessRuleViolationException {

    public static final String MESSAGE = "İki adımlı doğrulama kodu gerekli.";

    public TotpRequiredException() {
        super(MESSAGE);
    }
}
