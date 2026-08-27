package com.serp.security;

/** bkz. kullanıcının E-Dönüşüm master promptu bölüm 4 - webhook X-Signature/Bearer doğrulaması
 * başarısız olduğunda fırlatılır (bkz. GlobalExceptionHandler -&gt; 401, InvalidCredentialsException
 * ile AYNI desen). */
public class WebhookAuthException extends RuntimeException {
    public WebhookAuthException(String message) {
        super(message);
    }
}
