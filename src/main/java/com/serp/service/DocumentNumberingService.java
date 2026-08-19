package com.serp.service;

import org.springframework.stereotype.Service;

/**
 * Basit, sirali belge numarasi uretici. Gercek SALES_INV_NUMBERING_FORMAT /
 * SALES_DN_NUMBERING_FORMAT vb. bicim parametreleri Faz 2'de tam bir format
 * ayristiriciya baglanabilir; bu Faz 1 iskeletinde tekil ve okunabilir bir
 * numara uretmek yeterlidir.
 */
@Service
public class DocumentNumberingService {

    public String next(String prefix, int year, long sequence) {
        return "%s-%d-%06d".formatted(prefix, year, sequence);
    }
}
