package com.serp.service;

/**
 * bkz. "SERP UI Refactoring, IBAN Bypass, Multi-Despatch Invoicing & Driver Management
 * Architecture" master prompt bölüm 6.B - Şoför TCKN'si için MOD11 doğrulaması. Yalnızca TAM
 * 11 haneli, ilk hanesi 0 olmayan sayısal girdiler için anlamlıdır (yabancı uyruklu şoförlerin
 * alfanümerik pasaport numaraları bu kontrolün DIŞINDADIR, bkz. DriverService).
 */
public final class TcknValidator {

    private TcknValidator() {}

    public static boolean isValidMod11(String rawTckn) {
        if (rawTckn == null) {
            return false;
        }
        String tckn = rawTckn.trim();
        if (!tckn.matches("\\d{11}") || tckn.charAt(0) == '0') {
            return false;
        }
        int[] d = new int[11];
        for (int i = 0; i < 11; i++) {
            d[i] = tckn.charAt(i) - '0';
        }
        int oddSum = d[0] + d[2] + d[4] + d[6] + d[8];
        int evenSum = d[1] + d[3] + d[5] + d[7];
        int digit10 = ((oddSum * 7) - evenSum) % 10;
        if (digit10 < 0) {
            digit10 += 10;
        }
        if (digit10 != d[9]) {
            return false;
        }
        int sumFirst10 = 0;
        for (int i = 0; i < 10; i++) {
            sumFirst10 += d[i];
        }
        int digit11 = sumFirst10 % 10;
        return digit11 == d[10];
    }
}
