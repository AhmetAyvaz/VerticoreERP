package com.serp.domain.hr;

import com.serp.domain.accounting.PostingSide;
import java.util.List;

/**
 * bkz. PROGRESS madde 238 - "Personel Hesap Bağlantısı" kapsamındaki TÜM hesap rolleri. Sabit bir
 * Java kaydı (DB'de enum DEĞİL - {@link PayrollAccountMapping#getBaseCode()} serbest metin) - bu
 * liste hem Kurulum ekranının "Hesap Rolü" dropdown'unu hem de motorun ({@code
 * com.serp.service.PayrollAccountRouter}) varsayılan hesap kodlarını besler.
 *
 * <p>{@code side}: rolün KENDİ hedef hesabına normalde hangi tarafta (Borç/Alacak) yazıldığı.
 * {@code defaultAccountCode}: hiç eşleştirme tanımlanmamışsa düşülecek sabit hesap - bugünkü (bu
 * proje ÖNCESİ) davranışla BİREBİR aynı 4 hesaba (770.01/335.01/361.01/360.01) karşılık gelir,
 * böylece hiç eşleştirme yokken motor çıktısı DEĞİŞMEZ (bkz. PayrollJournalBuilder).
 */
public record PayrollAccountRole(String code, String label, PostingSide side, String category, String defaultAccountCode) {

    public static final String PERSONEL_GIDERI = "PERSONEL_GIDERI";
    public static final String YEMEK_YARDIMI = "YEMEK_YARDIMI";
    public static final String YOL_YARDIMI = "YOL_YARDIMI";
    public static final String PERSONELE_BORCLAR = "PERSONELE_BORCLAR";
    public static final String SGK_ISCI = "SGK_ISCI";
    public static final String SGK_ISVEREN = "SGK_ISVEREN";
    public static final String ISSIZLIK_ISCI = "ISSIZLIK_ISCI";
    public static final String ISSIZLIK_ISVEREN = "ISSIZLIK_ISVEREN";
    public static final String GELIR_VERGISI = "GELIR_VERGISI";
    public static final String DAMGA_VERGISI = "DAMGA_VERGISI";
    public static final String BES_KESINTISI = "BES_KESINTISI";
    public static final String ICRA_KESINTISI = "ICRA_KESINTISI";
    public static final String OZEL_SIGORTA_KESINTISI = "OZEL_SIGORTA_KESINTISI";
    public static final String AVANS_MAHSUP = "AVANS_MAHSUP";
    public static final String SGK_TESVIK_GELIRI = "SGK_TESVIK_GELIRI";
    // bkz. PROGRESS madde 239 FAZ 2 - Kıdem/İhbar Tazminatı (SeveranceService) da bordro İLE AYNI
    // "sabit hesap, kişi/departman/şirket bazlı DEĞİŞMESİ gerekir" sorununu yaşıyordu (770.10/
    // 335.01/360.01 sabit). SeveranceCalculation zaten kıdem/ihbar/izin brütünü AYRI AYRI
    // hesaplıyordu ("pure split" fırsatı) - bu 5 rol o kırılımı hesap eşleştirmesine açar.
    public static final String KIDEM_GIDERI = "KIDEM_GIDERI";
    public static final String IHBAR_GIDERI = "IHBAR_GIDERI";
    public static final String TAZMINAT_IZIN_GIDERI = "TAZMINAT_IZIN_GIDERI";
    public static final String TAZMINAT_BORCLAR = "TAZMINAT_BORCLAR";
    public static final String TAZMINAT_VERGI = "TAZMINAT_VERGI";

    public static final List<PayrollAccountRole> ALL = List.of(
            new PayrollAccountRole(PERSONEL_GIDERI, "Personel Gideri (Brüt İşveren Maliyeti)", PostingSide.DEBIT, "GIDER", "770.01"),
            new PayrollAccountRole(YEMEK_YARDIMI, "Yemek Yardımı Gideri", PostingSide.DEBIT, "GIDER", "770.01"),
            new PayrollAccountRole(YOL_YARDIMI, "Yol Yardımı Gideri", PostingSide.DEBIT, "GIDER", "770.01"),
            new PayrollAccountRole(PERSONELE_BORCLAR, "Personele Borçlar (Net Ödenecek)", PostingSide.CREDIT, "BORC", "335.01"),
            new PayrollAccountRole(SGK_ISCI, "SGK İşçi Payı", PostingSide.CREDIT, "SGK", "361.01"),
            new PayrollAccountRole(SGK_ISVEREN, "SGK İşveren Payı", PostingSide.CREDIT, "SGK", "361.01"),
            new PayrollAccountRole(ISSIZLIK_ISCI, "İşsizlik Sigortası İşçi Payı", PostingSide.CREDIT, "SGK", "361.01"),
            new PayrollAccountRole(ISSIZLIK_ISVEREN, "İşsizlik Sigortası İşveren Payı", PostingSide.CREDIT, "SGK", "361.01"),
            new PayrollAccountRole(GELIR_VERGISI, "Gelir Vergisi Stopajı", PostingSide.CREDIT, "VERGI", "360.01"),
            new PayrollAccountRole(DAMGA_VERGISI, "Damga Vergisi", PostingSide.CREDIT, "VERGI", "360.01"),
            new PayrollAccountRole(BES_KESINTISI, "BES Kesintisi", PostingSide.CREDIT, "KESINTI", "360.01"),
            new PayrollAccountRole(ICRA_KESINTISI, "İcra / Nafaka Kesintisi", PostingSide.CREDIT, "KESINTI", "360.01"),
            new PayrollAccountRole(OZEL_SIGORTA_KESINTISI, "Özel Sigorta Kesintisi", PostingSide.CREDIT, "KESINTI", "360.01"),
            // bkz. sınıf yorumu - AVANS_MAHSUP/SGK_TESVIK_GELIRI'nin defaultAccountCode'u BİLİNÇLİ
            // olarak null: bugün bu ikisinin AYRI bir hesap satırı hiç YOK (avans netPayable'a
            // gömülü, teşvik 361 kovasına gömülü) - "hiç eşleştirme yoksa davranış değişmez"
            // garantisi ancak BÖYLE (opt-in, yalnızca AÇIKÇA eşleştirilmişse devreye girer)
            // korunabilir; null default, diğer 14 rolün "pure split" varsayılanlarından FARKLI
            // olarak motorun bu ikisini HİÇ unbundle ETMEMESİNİ (ekstra satır açmamasını) sağlar.
            new PayrollAccountRole(AVANS_MAHSUP, "Avans Mahsubu (Personele Verilen Avanslar)", PostingSide.CREDIT, "KESINTI", null),
            new PayrollAccountRole(SGK_TESVIK_GELIRI, "SGK Teşvik Geliri (Görünür)", PostingSide.CREDIT, "GELIR", null),
            new PayrollAccountRole(KIDEM_GIDERI, "Kıdem Tazminatı Gideri", PostingSide.DEBIT, "TAZMINAT", "770.10"),
            new PayrollAccountRole(IHBAR_GIDERI, "İhbar Tazminatı Gideri", PostingSide.DEBIT, "TAZMINAT", "770.10"),
            new PayrollAccountRole(TAZMINAT_IZIN_GIDERI, "Kullanılmayan İzin Tazminatı Gideri", PostingSide.DEBIT, "TAZMINAT", "770.10"),
            new PayrollAccountRole(TAZMINAT_BORCLAR, "Tazminat - Personele Borçlar", PostingSide.CREDIT, "TAZMINAT", "335.01"),
            new PayrollAccountRole(TAZMINAT_VERGI, "Tazminat - Gelir/Damga Vergisi Kesintisi", PostingSide.CREDIT, "TAZMINAT", "360.01"));

    /** bkz. sınıf yorumu - Faz 3'ün (madde 237) "Bordro Kalem Tanımları" (Kurulum) ekranındaki her
     * kalemin KENDİ {@code accountCode} alanı zaten var (şirket-geneli varsayılan, personel/
     * departman boyutuna BAĞLI DEĞİL) - bu roller listesinin PARÇASI değildir, motor tarafından
     * doğrudan {@code PayrollItemDefinition#getAccountCode()} üzerinden okunur. */

    public static PayrollAccountRole byCode(String code) {
        return ALL.stream().filter(r -> r.code().equals(code)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Bilinmeyen bordro hesap rolü: " + code));
    }
}
