package com.serp.service;

/** bkz. docs/ui-patterns.md SS2 (Parametrik Silme Kurali) - BLOCK politikasi. */
public class DeleteBlockedException extends RuntimeException {

    public DeleteBlockedException(String message) {
        super(message);
    }
}
