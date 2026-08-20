package com.serp.service;

/** bkz. docs/ui-patterns.md SS2 (Parametrik Silme Kurali) - WARN_AND_ALLOW politikasi, force=false. */
public class DeleteNeedsConfirmationException extends RuntimeException {

    public DeleteNeedsConfirmationException(String message) {
        super(message);
    }
}
