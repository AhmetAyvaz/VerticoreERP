package com.serp.web;

import com.serp.service.BusinessRuleViolationException;
import com.serp.service.TcknValidator;

/** Cari kartındaki VKN/TCKN yalnızca 10/11 haneli ise sağlama basamağı doğrulanır (boş veya yabancı numara serbest). */
final class TaxNumberCheck {
    private TaxNumberCheck() {}

    static void require(String taxNumber) {
        if (taxNumber == null) {
            return;
        }
        String tn = taxNumber.trim();
        boolean digits = tn.chars().allMatch(Character::isDigit);
        if (digits && (tn.length() == 10 || tn.length() == 11) && !TcknValidator.isValidTcknOrVkn(tn)) {
            throw new BusinessRuleViolationException("VKN/TCKN geçersiz (sağlama basamağı hatalı): " + tn);
        }
    }
}
