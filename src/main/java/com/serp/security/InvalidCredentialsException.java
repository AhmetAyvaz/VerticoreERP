package com.serp.security;

/** Login sirasinda kullanici adi/parola eslesmedigi zaman firlatilir (bkz. GlobalExceptionHandler -&gt; 401). */
public class InvalidCredentialsException extends RuntimeException {
    public InvalidCredentialsException(String message) {
        super(message);
    }
}
