package com.serp.service.pricing;

/** bkz. PROGRESS madde 126 FAZ 2 - birim dönüşümü çözülemedi (bilinmeyen/eşleşmeyen birim). */
public class UnitConversionException extends RuntimeException {
    public UnitConversionException(String message) {
        super(message);
    }
}
