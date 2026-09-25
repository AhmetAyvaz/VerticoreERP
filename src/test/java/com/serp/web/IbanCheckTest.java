package com.serp.web;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.serp.service.BusinessRuleViolationException;
import org.junit.jupiter.api.Test;

class IbanCheckTest {

    @Test
    void validIbanAndBlankPass() {
        assertDoesNotThrow(() -> IbanCheck.require("TR33 0006 1005 1978 6457 8413 26"));
        assertDoesNotThrow(() -> IbanCheck.require(null));
        assertDoesNotThrow(() -> IbanCheck.require(" "));
    }

    @Test
    void wrongChecksumOrFormatRejected() {
        assertThrows(BusinessRuleViolationException.class, () -> IbanCheck.require("TR120006200000000012345678"));
        assertThrows(BusinessRuleViolationException.class, () -> IbanCheck.require("TR12345"));
    }
}
