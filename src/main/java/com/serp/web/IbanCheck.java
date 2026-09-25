package com.serp.web;

import com.serp.service.BusinessRuleViolationException;
import java.math.BigInteger;

/** IBAN girildiyse ISO 13616 mod-97 sağlama basamağı doğrulanır (boş IBAN serbest). */
final class IbanCheck {
    private IbanCheck() {}

    static void require(String iban) {
        if (iban == null || iban.isBlank()) {
            return;
        }
        String s = iban.replaceAll("\\s+", "").toUpperCase();
        if (!s.matches("[A-Z]{2}\\d{2}[A-Z0-9]{11,30}")) {
            throw new BusinessRuleViolationException("IBAN biçimi geçersiz: " + iban);
        }
        StringBuilder digits = new StringBuilder();
        for (char c : (s.substring(4) + s.substring(0, 4)).toCharArray()) {
            digits.append(Character.isDigit(c) ? String.valueOf(c) : String.valueOf(c - 'A' + 10));
        }
        if (new BigInteger(digits.toString()).mod(BigInteger.valueOf(97)).intValue() != 1) {
            throw new BusinessRuleViolationException("IBAN geçersiz (sağlama basamağı hatalı): " + iban);
        }
    }
}
