package com.serp.service;

/** *_POLICY / *_ACTION parametreleri BLOCK'a cozumlendiginde firlatilir (bkz. SS15 ek gorev 8). */
public class BusinessRuleViolationException extends RuntimeException {

    public BusinessRuleViolationException(String message) {
        super(message);
    }
}
