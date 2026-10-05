package com.serp.web.store;

import org.springframework.http.HttpStatus;

/** bkz. Faz S / S4a - Store API'nin durum kodlu hatası (kod, arayüzün makine okunur ayrımı için). */
public class StoreException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public StoreException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }
}
