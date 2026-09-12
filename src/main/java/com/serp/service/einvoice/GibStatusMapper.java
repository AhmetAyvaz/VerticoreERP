package com.serp.service.einvoice;

import java.util.Set;

/**
 * bkz. "Tüm e-Dönüşüm Modülleri" talimatı bölüm 2.B - GİB zarf durum kodları → SERP iş durumu.
 * Kaynak: GİB e-Fatura/e-Arşiv paket durum kodları (Uyumsoft yanıtlarında da aynı sözlük).
 *
 * <ul>
 *   <li><b>1300</b> - Zarf başarıyla işlendi → {@code ACCEPTED}</li>
 *   <li><b>1100 / 1200 / 1210 / 1215 / 1220 / 1230</b> - kuyrukta / işleniyor / yanıt bekleniyor → {@code PENDING}</li>
 *   <li><b>1160-1199</b> - zip/şema/şematron/imza/VKN hatası (1163 vb.) → {@code REJECTED}</li>
 *   <li>diğer / bilinmeyen → {@code PENDING} (güvenli: kullanıcı tekrar sorgulayabilir)</li>
 * </ul>
 *
 * <p>Ayrıca uygulama-yanıtı (alıcının KABUL/RED'i) zarf kodundan bağımsız olarak {@code REJECTED}'e
 * çevirebilir - {@link #fromInvoiceStatusText}.
 */
public final class GibStatusMapper {

    private GibStatusMapper() {}

    public static final int SUCCESS_CODE = 1300;

    private static final Set<Integer> PENDING_CODES = Set.of(1100, 1200, 1210, 1215, 1220, 1230, 1231, 1250);

    /** "ACCEPTED" | "REJECTED" | "PENDING" */
    public static String fromEnvelopeCode(Integer code) {
        if (code == null) {
            return "PENDING";
        }
        if (code == SUCCESS_CODE) {
            return "ACCEPTED";
        }
        if (PENDING_CODES.contains(code)) {
            return "PENDING";
        }
        if (code >= 1160 && code <= 1199) {
            return "REJECTED";
        }
        return "PENDING";
    }

    /** Alıcının uygulama yanıtı / fatura durumu metni. Boşsa {@code null} (zarf koduna bakılır). */
    public static String fromInvoiceStatusText(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String s = raw.trim().toUpperCase(java.util.Locale.ROOT);
        if (s.contains("KISM") || s.contains("PARTIAL")) {
            return "PARTIAL";
        }
        if (s.contains("RED") || s.contains("REJECT") || s.contains("IADE") || s.contains("RETURN")) {
            return "REJECTED";
        }
        if (s.contains("KABUL") || s.contains("ACCEPT") || s.contains("APPROV") || s.contains("SUCCESS")
                || s.contains("BASARIYLA") || s.contains("TAMAMLAND")) {
            return "ACCEPTED";
        }
        if (s.contains("BEKLE") || s.contains("PENDING") || s.contains("PROCESS") || s.contains("ISLENIYOR")
                || s.contains("KUYRUK") || s.contains("GONDERILDI")) {
            return "PENDING";
        }
        return null;
    }

    /** Zarf kodu + fatura durumu metnini birleştirir (fatura durumu önceliklidir). */
    public static String combined(Integer envelopeCode, String invoiceStatusText) {
        String byText = fromInvoiceStatusText(invoiceStatusText);
        if (byText != null) {
            return byText;
        }
        return fromEnvelopeCode(envelopeCode);
    }

    /** bkz. canlı bulgu (FAT-2026-000108) - kullanıcı "GİB Reddetti" ile "hâlâ kuyrukta/işleniyor"u
     * karıştırmasın diye, PENDING durumundaki bir belgenin Uyumsoft'tan gelen HAM durum metnini
     * ("Queued", "SentToGib" vb.) ekranda gösterilecek Türkçe karşılığına çevirir. Bu salt
     * bilgilendirme amaçlıdır - iş kararı hâlâ {@link #fromEnvelopeCode}/{@link
     * #fromInvoiceStatusText}'in ürettiği ACCEPTED/REJECTED/PENDING'e dayanır, burada DEĞİŞMEZ.
     * Bilinmeyen/tanınmayan bir metin geldiğinde ham hâliyle döner (asla null/boş göstermez -
     * yeni bir Uyumsoft durumu eklenirse burada sessizce kaybolmaz). */
    public static String toDisplayLabel(String rawStatusText) {
        if (rawStatusText == null || rawStatusText.isBlank()) {
            return null;
        }
        String s = rawStatusText.trim();
        return switch (s.toUpperCase(java.util.Locale.ROOT)) {
            case "NOTPREPARED" -> "Hazırlanmadı";
            case "NOTSEND" -> "Gönderilmedi";
            case "DRAFT" -> "Taslak";
            case "QUEUED" -> "Kuyrukta";
            case "PROCESSING" -> "İşleniyor";
            case "SENTTOGIB" -> "GİB'e İletildi";
            case "WAITINGFORAPROVEMENT" -> "Onay Bekliyor";
            case "APPROVED", "SIGNED", "DELIVERED", "SUCCEED" -> "Onaylandı";
            case "DECLINED", "RETURN", "ERROR", "CANCELED", "EARCHIVEDCANCELED", "DELETED",
                    "EVOUCHERCANCELED", "PRECEIPTCANCELED" -> "Reddedildi";
            default -> s;
        };
    }
}
