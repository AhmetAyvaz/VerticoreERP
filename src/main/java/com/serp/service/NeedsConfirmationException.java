package com.serp.service;

/** bkz. docs/ui-patterns.md SS2 (Parametrik Silme Kurali) - `DeleteNeedsConfirmationException`
 * ile AYNI 409+{@code needsConfirmation} mekanizması, ama silme dışındaki WARN_AND_ALLOW-tarzı
 * eylemler için (bkz. PROGRESS madde 162 FAZ 8 - PURCH_INV_DUPLICATE_DOC_NO_ACTION=WARN,
 * fatura OLUŞTURMA anında). Frontend `?force=true` ile tekrar gönderir. */
public class NeedsConfirmationException extends RuntimeException {

    public NeedsConfirmationException(String message) {
        super(message);
    }
}
