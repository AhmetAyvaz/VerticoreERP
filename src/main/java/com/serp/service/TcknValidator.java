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

    /**
     * bkz. PROGRESS madde 135 ([TC-SAT-081/082/087]) - VKN (Vergi Kimlik No) 10 haneli
     * kontrol algoritması (GİB). Yalnızca tam 10 haneli sayısal girdiler için anlamlıdır.
     */
    public static boolean isValidVkn(String rawVkn) {
        if (rawVkn == null) {
            return false;
        }
        String vkn = rawVkn.trim();
        if (!vkn.matches("\\d{10}")) {
            return false;
        }
        int sum = 0;
        for (int i = 0; i < 9; i++) {
            int digit = vkn.charAt(i) - '0';
            int tmp = (digit + (9 - i)) % 10;
            if (tmp != 0) {
                tmp = (tmp * (int) Math.pow(2, 9 - i)) % 9;
                if (tmp == 0) {
                    tmp = 9;
                }
            }
            sum += tmp;
        }
        int check = (10 - (sum % 10)) % 10;
        return check == (vkn.charAt(9) - '0');
    }

    /** GİB'in sabit kimlikleri: nihai tüketici (11111111111 / 1111111111) ve yurt dışı alıcı (2222222222) sağlama basamağını tutmaz ama geçerlidir. */
    private static final java.util.Set<String> GIB_FIXED_IDS = java.util.Set.of("11111111111", "1111111111", "2222222222");

    /** TCKN (11 hane) veya VKN (10 hane) - hangisi uygunsa doğrular; başka uzunlukta {@code false}. */
    public static boolean isValidTcknOrVkn(String raw) {
        if (raw == null) {
            return false;
        }
        String s = raw.trim();
        if (GIB_FIXED_IDS.contains(s)) {
            return true;
        }
        if (s.matches("\\d{11}")) {
            return isValidMod11(s);
        }
        if (s.matches("\\d{10}")) {
            return isValidVkn(s);
        }
        return false;
    }
}
