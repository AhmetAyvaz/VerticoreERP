package com.serp.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** GİB sabit kimlikleri (nihai tüketici / yurt dışı) her doğrulama noktasında (cari kartı, fatura, irsaliye) geçerlidir. */
class TcknValidatorFixedIdsTest {
    @Test
    void gibFixedIdentitiesAreValid() {
        for (String id : new String[] {"11111111111", "1111111111", "2222222222"}) {
            assertTrue(TcknValidator.isValidTcknOrVkn(id), id);
        }
    }

    @Test
    void otherNumbersStillChecked() {
        assertTrue(TcknValidator.isValidTcknOrVkn("4820917366"));
        assertFalse(TcknValidator.isValidTcknOrVkn("4820917367"));
        assertFalse(TcknValidator.isValidTcknOrVkn("12345678901"));
        assertFalse(TcknValidator.isValidTcknOrVkn(null));
    }
}
