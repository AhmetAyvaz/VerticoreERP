package com.serp.service;

import com.serp.service.StoreCheckoutService.Cheque;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS Faz T / T6a - B2B bayinin bildirdiği çek/senet ve fotoğrafları: fotoğraf yükleme, bildirimin doğrulanması ve sipariş verilince
 * çek/senet kayıtlarının ({@code store_cheque_submissions}) oluşturulması. Finans tarafındaki inceleme/onay {@link StoreChequeService}'tedir.
 */
@Service
public class StoreChequeIntake {

    static final int MAX_CHEQUES = 10;
    static final int MAX_IMAGE_BYTES = 3 * 1024 * 1024;
    private static final int ORPHAN_DAYS = 14; // iç onay bekleyen siparişin fotoğrafları kaybolmasın

    private final JdbcTemplate jdbc;
    private final SystemParameterService params;

    public StoreChequeIntake(JdbcTemplate jdbc, SystemParameterService params) {
        this.jdbc = jdbc;
        this.params = params;
    }

    /** Fotoğrafı (JPEG/PNG/WEBP, en çok 3 MB) hesap adına saklar; sipariş verilince çek/senede bağlanır. @return görüntü kimliği */
    @Transactional
    public Long storeImage(Long companyId, Long accountId, String side, byte[] data) {
        if (!"FRONT".equals(side) && !"BACK".equals(side)) {
            throw new BusinessRuleViolationException("Fotoğraf yüzü ön ya da arka olmalıdır.");
        }
        if (data == null || data.length == 0 || data.length > MAX_IMAGE_BYTES) {
            throw new BusinessRuleViolationException("Fotoğraf boş ya da 3 MB'tan büyük.");
        }
        String type = sniff(data); // istemcinin bildirdiği içerik türüne güvenilmez
        if (type == null) {
            throw new BusinessRuleViolationException("Yalnızca JPEG, PNG veya WEBP fotoğraf yüklenebilir.");
        }
        return jdbc.queryForObject("INSERT INTO store_cheque_images (company_id, account_id, side, content_type, size_bytes, data) VALUES (?, ?, ?, ?, ?, ?) RETURNING id", Long.class,
                companyId, accountId, side, type, data.length, data);
    }

    /** Bildirimi doğrular (adet, alan, toplam tutar, fotoğraf sahipliği, ortalama vade); geçerli listeyi (alanlar temizlenmiş) döner. */
    public List<Cheque> validate(Long companyId, Long accountId, Long customerId, List<Cheque> in, BigDecimal orderTotal) {
        if (in == null || in.isEmpty()) {
            throw new BusinessRuleViolationException("En az bir çek/senet bildirmelisiniz.");
        }
        if (in.size() > MAX_CHEQUES) {
            throw new BusinessRuleViolationException("En fazla " + MAX_CHEQUES + " çek/senet bildirilebilir.");
        }
        Set<String> seen = new HashSet<>();
        Set<Long> usedImages = new HashSet<>();
        BigDecimal sum = BigDecimal.ZERO;
        java.util.ArrayList<Cheque> out = new java.util.ArrayList<>();
        for (Cheque c : in) {
            if (c == null || !("CEK".equals(c.type()) || "SENET".equals(c.type()))) {
                throw new BusinessRuleViolationException("Çek ya da senet türünü seçin.");
            }
            String number = required(c.number(), "Çek/senet numarası", 50);
            if (!seen.add(c.type() + "|" + StoreTransferMatchService.norm(c.bankName()) + "|" + number)) {
                throw new BusinessRuleViolationException("Aynı çek/senet iki kez girilmiş: " + number);
            }
            String bank = "CEK".equals(c.type()) ? required(c.bankName(), "Banka", 100) : optional(c.bankName(), 100);
            if (c.dueDate() == null || c.dueDate().isBefore(java.time.LocalDate.now()) || c.dueDate().isAfter(java.time.LocalDate.now().plusYears(1))) {
                throw new BusinessRuleViolationException("Vade tarihi bugünden itibaren en fazla 1 yıl olmalıdır (" + number + ").");
            }
            if (c.issueDate() != null && c.issueDate().isAfter(java.time.LocalDate.now())) {
                throw new BusinessRuleViolationException("Keşide tarihi ileri tarihli olamaz (" + number + ").");
            }
            if (c.amount() == null || c.amount().signum() <= 0) {
                throw new BusinessRuleViolationException("Tutar sıfırdan büyük olmalıdır (" + number + ").");
            }
            String drawer = required(c.drawerName(), "Keşideci / borçlu unvanı", 200);
            List<Long> ids = c.imageIds() == null ? List.of() : c.imageIds();
            assertImages(companyId, accountId, ids, usedImages, number);
            sum = sum.add(c.amount());
            out.add(new Cheque(c.type(), number, bank, optional(c.branchName(), 100), optional(c.accountNo(), 40), drawer, optional(c.drawerTaxNo(), 20), c.issueDate(),
                    optional(c.issuePlace(), 100), "SENET".equals(c.type()) ? optional(c.guarantorName(), 200) : null, c.dueDate(), c.amount().setScale(2, java.math.RoundingMode.HALF_UP), ids));
        }
        if (sum.compareTo(orderTotal) != 0) {
            throw new BusinessRuleViolationException("Çek/senet tutarları toplamı (" + sum.toPlainString() + ") sipariş tutarına (" + orderTotal.toPlainString() + ") eşit olmalıdır.");
        }
        assertAverageTerm(companyId, customerId, out);
        return out;
    }

    /** Carinin azami ortalama vadesi (gün) tanımlıysa, bildirilen evrakların ortalama vadesi aşamaz; ağırlıklı (tutarla) ya da basit ortalama parametreyle seçilir. */
    void assertAverageTerm(Long companyId, Long customerId, List<Cheque> cheques) {
        List<Integer> max = jdbc.queryForList("SELECT max_cheque_term_days FROM customers WHERE id = ? AND company_id = ? AND max_cheque_term_days IS NOT NULL", Integer.class, customerId, companyId);
        if (max.isEmpty()) {
            return;
        }
        boolean weighted = !"SIMPLE".equals(params.getString(companyId, "STORE_CHEQUE_TERM_METHOD", "WEIGHTED"));
        BigDecimal avg = averageTermDays(cheques, weighted, java.time.LocalDate.now());
        if (avg.compareTo(BigDecimal.valueOf(max.get(0))) > 0) {
            throw new BusinessRuleViolationException("Çek/senetlerin " + (weighted ? "tutar ağırlıklı " : "") + "ortalama vadesi " + avg.setScale(0, java.math.RoundingMode.HALF_UP).toPlainString()
                    + " gün; hesabınıza tanımlı azami ortalama vade " + max.get(0) + " gündür. Vadeleri kısaltın.");
        }
    }

    static BigDecimal averageTermDays(List<Cheque> cheques, boolean weighted, java.time.LocalDate today) {
        BigDecimal num = BigDecimal.ZERO;
        BigDecimal den = BigDecimal.ZERO;
        for (Cheque c : cheques) {
            BigDecimal w = weighted ? c.amount() : BigDecimal.ONE;
            num = num.add(w.multiply(BigDecimal.valueOf(java.time.temporal.ChronoUnit.DAYS.between(today, c.dueDate()))));
            den = den.add(w);
        }
        return den.signum() == 0 ? BigDecimal.ZERO : num.divide(den, 2, java.math.RoundingMode.HALF_UP);
    }

    /** Sipariş verilince bildirimi çek/senet kayıtlarına çevirir ve fotoğrafları bağlar. */
    @Transactional
    public void attach(Long companyId, Long channelOrderId, List<Cheque> cheques) {
        for (Cheque c : cheques) {
            Long id = jdbc.queryForObject("INSERT INTO store_cheque_submissions (company_id, channel_order_id, instrument_type, instrument_number, bank_name, branch_name, account_no, drawer_name, "
                    + "drawer_tax_no, issue_date, issue_place, guarantor_name, due_date, amount) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id", Long.class, companyId, channelOrderId, c.type(),
                    c.number(), c.bankName(), c.branchName(), c.accountNo(), c.drawerName(), c.drawerTaxNo(), c.issueDate(), c.issuePlace(), c.guarantorName(), c.dueDate(), c.amount());
            for (Long imageId : c.imageIds()) {
                jdbc.update("UPDATE store_cheque_images SET submission_id = ? WHERE id = ? AND company_id = ? AND submission_id IS NULL", id, imageId, companyId);
            }
        }
    }

    /** Siparişe hiç bağlanmamış eski fotoğrafları siler. */
    @Scheduled(initialDelay = 300_000, fixedDelay = 86_400_000)
    public void purgeOrphans() {
        jdbc.update("DELETE FROM store_cheque_images WHERE submission_id IS NULL AND created_at < now() - make_interval(days => ?)", ORPHAN_DAYS);
    }

    private void assertImages(Long companyId, Long accountId, List<Long> ids, Set<Long> used, String number) {
        boolean front = false;
        boolean back = false;
        for (Long id : ids) {
            if (!used.add(id)) {
                throw new BusinessRuleViolationException("Aynı fotoğraf birden çok çek/senette kullanılamaz (" + number + ").");
            }
            List<String> sides = jdbc.queryForList("SELECT side FROM store_cheque_images WHERE id = ? AND company_id = ? AND account_id = ? AND submission_id IS NULL", String.class, id, companyId, accountId);
            if (sides.isEmpty()) {
                throw new BusinessRuleViolationException("Fotoğraf bulunamadı ya da size ait değil (" + number + ").");
            }
            front |= "FRONT".equals(sides.get(0));
            back |= "BACK".equals(sides.get(0));
        }
        if (!front || !back) {
            throw new BusinessRuleViolationException("Çek/senedin ön ve arka yüz fotoğrafı zorunludur (" + number + ").");
        }
    }

    /** Dosya imzasından (magic bytes) içerik türü; desteklenmiyorsa null. */
    static String sniff(byte[] d) {
        if (d.length > 3 && (d[0] & 0xFF) == 0xFF && (d[1] & 0xFF) == 0xD8 && (d[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (d.length > 8 && (d[0] & 0xFF) == 0x89 && d[1] == 'P' && d[2] == 'N' && d[3] == 'G') {
            return "image/png";
        }
        if (d.length > 12 && d[0] == 'R' && d[1] == 'I' && d[2] == 'F' && d[3] == 'F' && d[8] == 'W' && d[9] == 'E' && d[10] == 'B' && d[11] == 'P') {
            return "image/webp";
        }
        return null;
    }

    private static String required(String v, String label, int max) {
        if (v == null || v.isBlank()) {
            throw new BusinessRuleViolationException(label + " zorunludur.");
        }
        return optional(v, max);
    }

    private static String optional(String v, int max) {
        if (v == null || v.isBlank()) {
            return null;
        }
        String t = v.trim();
        if (t.length() > max) {
            throw new BusinessRuleViolationException("En fazla " + max + " karakter girilebilir.");
        }
        return t;
    }
}
