package com.serp.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.domain.accounting.AmountBasis;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.accounting.PostingRule;
import com.serp.domain.accounting.PostingRuleLine;
import com.serp.domain.accounting.PostingSide;
import com.serp.engine.token.DefaultCashAccountTokenStrategy;
import com.serp.engine.token.DefaultPaymentAccountTokenStrategy;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.repository.PostingRuleRepository;
import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import com.serp.web.dto.PostingRuleDto;
import com.serp.web.dto.PostingRuleLineDto;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/**
 * bkz. "YEV MİYE OTOMASYONU" MİMARİSİ VE GÖRSEL KURAL OLUŞTURUCU (PHASE 2)" master promptu -
 * Faz 1'in salt-okunur görünümü (bkz. serp-spec.md SS5.3, eski sınıf yorumu) TAM CRUD'a
 * (create/update/delete/duplicate/toggle-active) yükseltildi; kurallar artık `/accounting/
 * posting-rules` sayfasındaki görsel "Yevmiye Otomasyonu" panelinden yönetilebilir - V2
 * migration'ın seed ettiği 5 kural hâlâ geçerli, sadece artık salt-okunur DEĞİL.
 */
@RestController
@RequestMapping("/api/accounting/posting-rules")
public class PostingRuleController {

    private final PostingRuleRepository postingRuleRepository;
    private final ChartOfAccountRepository chartOfAccountRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    /** bkz. AccountCodeResolver'ın DESTEKLEDİĞİ gerçek token'lar (bkz. DefaultCashAccountTokenStrategy/
     * DefaultPaymentAccountTokenStrategy) - kural satırı `account_code`si TDHP kodu DEĞİLSE
     * SADECE bu iki değerden biri olabilir, aksi halde motor rotayı bulamaz. */
    private static final List<String> KNOWN_ACCOUNT_TOKENS;

    static {
        List<String> tokens = new ArrayList<>(List.of(
                DefaultCashAccountTokenStrategy.TOKEN,
                DefaultPaymentAccountTokenStrategy.TOKEN,
                // bkz. PROGRESS madde 114 bölüm 4 - Tahsilat/Ödeme + Cari Mahsup kural motoru
                // token'ları (işleme özgü - kullanıcının SEÇTİĞİ Kasa/Banka/POS kartından çözülür).
                com.serp.engine.token.PartyAccountTokenStrategy.TOKEN,
                com.serp.engine.token.SelectedCashAccountTokenStrategy.TOKEN,
                com.serp.engine.token.SelectedCommissionExpenseAccountTokenStrategy.TOKEN,
                com.serp.engine.token.SelectedCommissionVatAccountTokenStrategy.TOKEN,
                com.serp.engine.token.BankFeeVatAccountTokenStrategy.TOKEN,
                // bkz. "Yevmiye Otomasyonu {} Token Sadeleştirmesi" - canlı doğrulamada bulundu:
                // bu ikisi zaten AccountCodeResolver'ın desteklediği gerçek token'lardı ama bu
                // doğrulama listesinde HİÇ yoktu - "Kasa/Banka İç Transfer" kuralı bu yüzden
                // Yevmiye Otomasyonu'ndan düzenlenip yeniden kaydedilseydi "Geçersiz Hesap Kodu"
                // hatası alırdı.
                com.serp.engine.token.SourceAccountTokenStrategy.TOKEN,
                com.serp.engine.token.TargetAccountTokenStrategy.TOKEN,
                // bkz. canlı doğrulamada bulunan İKİNCİ eksik-liste bulgusu (madde 239 sonrası
                // mimari denetim) - {PARTY_OVERRIDE_ACCOUNT_120}/{_320} (Cari Hesap Bağlantısı,
                // "Hesap Eşleştirme Kuralları" Faz 1'den beri VAR) bu listede HİÇ yoktu; onu
                // kullanan (Vadeli Satış Faturası gibi) EN ÇOK kullanılan kurallar Yevmiye
                // Otomasyonu'ndan düzenlenip kaydedilseydi "Geçersiz Hesap Kodu" hatası alırdı.
                com.serp.engine.token.CustomerOverrideAccountTokenStrategy.TOKEN,
                com.serp.engine.token.SupplierOverrideAccountTokenStrategy.TOKEN));
        // bkz. PROGRESS madde 115 QA (FINDING-26) - {VAT_SUBACCOUNT_600} vb. KDV oran alt-hesap
        // token'ları (motor VatRateAccountRouter'da belgenin KDV kırılımına göre böler).
        tokens.addAll(com.serp.engine.token.VatRateSubAccountToken.KNOWN);
        // bkz. PROGRESS madde 235/239 - {PRODUCT_SUBACCOUNT_xxx} (Stok Hesap Bağlantısı) VE
        // "Hesap Eşleştirme Kuralları" ÖTV'nin {SPECIAL_TAX_SUBACCOUNT_360}'ı - ikisinin de kendi
        // sınıf yorumu AÇIKÇA "Yevmiye Otomasyonu / doğrulama için bilinen token listesi" diyordu
        // ama bu listeye HİÇ eklenmemişlerdi (aynı unutulma deseni - yeni bir token eklendiğinde
        // bu listenin de güncellenmesi GEREKİYOR, tek başına router'a eklemek YETMİYOR).
        tokens.addAll(com.serp.engine.token.ProductSubAccountToken.KNOWN);
        tokens.addAll(com.serp.engine.token.SpecialTaxSubAccountToken.KNOWN);
        KNOWN_ACCOUNT_TOKENS = List.copyOf(tokens);
    }

    /** bkz. sınıf yorumu bölüm 3.D "Bakiye Dengesi ve Matematiksel Doğrulama" - gerçek fatura
     * tutarları bu aşamada (kural TASARIM zamanı, henüz hiçbir belge YOK) bilinmediğinden,
     * PostingRuleEngine#assertBalanced'ın YAPTIĞI gerçek tutar toplamı burada YAPILAMAZ; bunun
     * yerine her `AmountBasis`in GERÇEKTE hangi temel bileşenlerden (net/vat/cost) oluştuğunu
     * bilen simgesel bir "ağırlık vektörü" karşılaştırması yapılır - GRAND_TOTAL = NET_TOTAL +
     * VAT_TOTAL (bu projenin değişmez muhasebe özdeşliği) olduğundan, örn. Borç[GRAND_TOTAL] ile
     * Alacak[NET_TOTAL + VAT_TOTAL] bu vektör karşılaştırmasında EŞİT çıkar - GÖREV'in kendi
     * "Borç tarafında GRAND_TOTAL varsa, Alacak tarafında NET_TOTAL + VAT_TOTAL... bulunması
     * zorunludur" örneğiyle BİREBİR. Frontend'deki `balanceCheck` fonksiyonu AYNI mantığı
     * kullanır (bkz. PostingRuleModal.tsx) - bu, backend'in SADECE bir tekrar/güvenlik ağı
     * olduğu, tek kaynak olmadığı anlamına gelir.
     */
    private static Map<String, Integer> basisWeight(AmountBasis basis) {
        Map<String, Integer> w = new java.util.HashMap<>();
        switch (basis) {
            case NET_TOTAL -> w.put("net", 1);
            case VAT_TOTAL -> w.put("vat", 1);
            case GRAND_TOTAL -> {
                w.put("net", 1);
                w.put("vat", 1);
            }
            case COST_TOTAL -> w.put("cost", 1);
            // bkz. PROGRESS madde 114 bölüm 4 - Tahsilat/Ödeme tutar bazları BİLİNÇLİ olarak
            // BOŞ ağırlık taşır: GROSS = NET_CASH + KOMİSYON + KOMİSYON_KDV gibi kimlikler
            // SEMBOLİK olarak ifade edilemez (aynı anda hem düz 2-satırlı hem 4-satırlı POS
            // kuralını doğru kabul edecek tek bir vektör modeli YOK). Bu bazların dengesi
            // ÇALIŞMA ZAMANINDA PostingRuleEngine.assertBalanced ile garanti edilir.
            default -> { /* GROSS_AMOUNT / NET_CASH_AMOUNT / COMMISSION_* / BANK_FEE_* / OFFSET_AMOUNT */ }
        }
        return w;
    }

    public PostingRuleController(
            PostingRuleRepository postingRuleRepository, ChartOfAccountRepository chartOfAccountRepository) {
        this.postingRuleRepository = postingRuleRepository;
        this.chartOfAccountRepository = chartOfAccountRepository;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<PostingRuleDto> list() {
        Long companyId = CurrentUser.get().companyId();
        return postingRuleRepository.findByCompanyId(companyId).stream()
                .map(this::toDto)
                .toList();
    }

    @PostMapping
    @Transactional
    public PostingRuleDto create(@RequestBody PostingRuleDto request) {
        Long companyId = CurrentUser.get().companyId();
        PostingRule rule = new PostingRule();
        rule.setCompanyId(companyId);
        rule.setCreatedAt(java.time.LocalDateTime.now());
        applyAndValidate(rule, request, companyId);
        PostingRule saved = postingRuleRepository.save(rule);
        return toDto(saved);
    }

    @PutMapping("/{id}")
    @Transactional
    public PostingRuleDto update(@PathVariable Long id, @RequestBody PostingRuleDto request) {
        Long companyId = CurrentUser.get().companyId();
        PostingRule rule = findOwned(id, companyId);
        applyAndValidate(rule, request, companyId);
        PostingRule saved = postingRuleRepository.save(rule);
        return toDto(saved);
    }

    /** bkz. GÖREV bölüm 2.A "Aktif/Pasif Toggle Switch" - kart üzerindeki tek-tıkla aç/kapa
     * anahtarı; kuralın GERİ KALANINI (koşullar/satırlar) yeniden GÖNDERMEDEN tek bir alanı
     * değiştirir - modal açmayı gerektiren tam `update`den BİLİNÇLİ olarak ayrı, hafif bir
     * uç nokta. */
    @PatchMapping("/{id}/active")
    @Transactional
    public PostingRuleDto setActive(@PathVariable Long id, @RequestBody Map<String, Boolean> body) {
        Long companyId = CurrentUser.get().companyId();
        PostingRule rule = findOwned(id, companyId);
        Boolean isActive = body.get("isActive");
        if (isActive == null) {
            throw new BusinessRuleViolationException("isActive alani zorunludur.");
        }
        rule.setIsActive(isActive);
        return toDto(postingRuleRepository.save(rule));
    }

    /** bkz. GÖREV bölüm 2.A "📋 Kopyala" - kuralın TAMAMINI (koşullar + satırlar) yeni, BAĞIMSIZ
     * bir kayda klonlar. Kopya BİLİNÇLİ olarak `isActive=false` başlar (iki aktif kuralın AYNI
     * event/öncelikte aynı anda motoru tetiklemesi gibi sürpriz bir durumu önlemek için) -
     * kullanıcı kopyayı düzenleyip kasıtlı olarak aktifleştirmelidir.
     */
    @PostMapping("/{id}/duplicate")
    @Transactional
    public PostingRuleDto duplicate(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        PostingRule original = findOwned(id, companyId);
        PostingRule copy = new PostingRule();
        copy.setCompanyId(companyId);
        copy.setName(original.getName() + " (Kopya)");
        copy.setEventType(original.getEventType());
        copy.setConditionJson(original.getConditionJson());
        copy.setPriority(original.getPriority());
        copy.setIsActive(false);
        copy.setCreatedAt(java.time.LocalDateTime.now());
        List<PostingRuleLine> lines = new ArrayList<>();
        for (PostingRuleLine src : original.getLines()) {
            PostingRuleLine line = new PostingRuleLine();
            line.setPostingRule(copy);
            line.setAccountCode(src.getAccountCode());
            line.setSide(src.getSide());
            line.setAmountBasis(src.getAmountBasis());
            line.setLineOrder(src.getLineOrder());
            lines.add(line);
        }
        copy.setLines(lines);
        return toDto(postingRuleRepository.save(copy));
    }

    @DeleteMapping("/{id}")
    @Transactional
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        PostingRule rule = findOwned(id, companyId);
        postingRuleRepository.delete(rule);
        return ResponseEntity.noContent().build();
    }

    private PostingRule findOwned(Long id, Long companyId) {
        return postingRuleRepository
                .findById(id)
                .filter(r -> companyId.equals(r.getCompanyId()))
                .orElseThrow(() -> new ResponseStatusException(
                        org.springframework.http.HttpStatus.NOT_FOUND, "Kural bulunamadi: id=" + id));
    }

    /** bkz. GÖREV bölüm 3 (Rule Builder Modal) - hem create hem update AYNI doğrulama zincirinden
     * geçer: isim/tetikleyici zorunlu, en az 2 satır (dengeli bir kayıt için asgari), her satırın
     * hesap kodu GEÇERLİ (gerçek bir TDHP kodu ya da bilinen bir sistem değişkeni token'ı) olmalı,
     * ve Borç/Alacak vektörleri DENGELİ olmalı (bkz. sınıf yorumu `basisWeight`). */
    private void applyAndValidate(PostingRule rule, PostingRuleDto request, Long companyId) {
        if (request.getName() == null || request.getName().isBlank()) {
            throw new BusinessRuleViolationException("Kural Adi zorunludur.");
        }
        if (request.getEventType() == null || request.getEventType().isBlank()) {
            throw new BusinessRuleViolationException("Tetikleyici Olay (eventType) zorunludur.");
        }
        PostingEventType eventType;
        try {
            eventType = PostingEventType.valueOf(request.getEventType());
        } catch (IllegalArgumentException e) {
            throw new BusinessRuleViolationException("Gecersiz Tetikleyici Olay: " + request.getEventType());
        }
        if (request.getConditionJson() != null && !request.getConditionJson().isBlank()) {
            try {
                objectMapper.readTree(request.getConditionJson());
            } catch (Exception e) {
                throw new BusinessRuleViolationException("Gecersiz sart JSON'i.");
            }
        }
        List<PostingRuleLineDto> lineDtos = request.getLines();
        if (lineDtos == null || lineDtos.size() < 2) {
            throw new BusinessRuleViolationException("Bir kuralda en az bir Borc, en az bir Alacak satiri olmalidir (asgari 2 satir).");
        }
        List<PostingRuleLine> lines = new ArrayList<>();
        Map<String, Integer> debitVector = new java.util.HashMap<>();
        Map<String, Integer> creditVector = new java.util.HashMap<>();
        boolean hasDebit = false;
        boolean hasCredit = false;
        int order = 1;
        for (PostingRuleLineDto lineDto : lineDtos) {
            if (lineDto.getAccountCode() == null || lineDto.getAccountCode().isBlank()) {
                throw new BusinessRuleViolationException("Her satirin Hesap Kodu secilmelidir.");
            }
            String accountCode = lineDto.getAccountCode().trim();
            boolean isToken = KNOWN_ACCOUNT_TOKENS.contains(accountCode);
            if (!isToken && chartOfAccountRepository.findByCompanyIdAndAccountCode(companyId, accountCode).isEmpty()) {
                throw new BusinessRuleViolationException(
                        "Gecersiz Hesap Kodu: " + accountCode + " (Tek Duzen Hesap Plani'nda tanimli degil ve bilinen bir sistem degiskeni de degil).");
            }
            if (lineDto.getSide() == null) {
                throw new BusinessRuleViolationException("Her satirin Yonu (Borc/Alacak) secilmelidir.");
            }
            PostingSide side;
            AmountBasis basis;
            try {
                side = PostingSide.valueOf(lineDto.getSide());
                basis = AmountBasis.valueOf(lineDto.getAmountBasis());
            } catch (Exception e) {
                throw new BusinessRuleViolationException("Gecersiz Yon veya Tutar Bazi.");
            }
            Map<String, Integer> vector = side == PostingSide.DEBIT ? debitVector : creditVector;
            if (side == PostingSide.DEBIT) hasDebit = true; else hasCredit = true;
            basisWeight(basis).forEach((k, v) -> vector.merge(k, v, Integer::sum));

            PostingRuleLine line = new PostingRuleLine();
            line.setPostingRule(rule);
            line.setAccountCode(accountCode);
            line.setSide(side);
            line.setAmountBasis(basis);
            line.setLineOrder(lineDto.getLineOrder() != null ? lineDto.getLineOrder() : order);
            lines.add(line);
            order++;
        }
        if (!hasDebit || !hasCredit) {
            throw new BusinessRuleViolationException("Kural en az bir Borc VE en az bir Alacak satiri icermelidir.");
        }
        if (!debitVector.equals(creditVector)) {
            throw new BusinessRuleViolationException(
                    "Borc ve Alacak tutar bazlari dengeli degil - Borc/Alacak toplamlarinin (Net+KDV bazinda) esit olmasi gerekir.");
        }
        rule.setName(request.getName().trim());
        rule.setEventType(eventType);
        rule.setConditionJson(request.getConditionJson());
        rule.setPriority(request.getPriority() != null ? request.getPriority() : 0);
        rule.setIsActive(request.getIsActive() != null ? request.getIsActive() : true);
        rule.getLines().clear();
        rule.getLines().addAll(lines);
    }

    private PostingRuleDto toDto(PostingRule rule) {
        PostingRuleDto dto = new PostingRuleDto();
        dto.setId(rule.getId());
        dto.setName(rule.getName());
        dto.setEventType(rule.getEventType() == null ? null : rule.getEventType().name());
        dto.setConditionJson(rule.getConditionJson());
        dto.setPriority(rule.getPriority());
        dto.setIsActive(rule.getIsActive());
        dto.setLines(rule.getLines().stream().map(this::toLineDto).toList());
        return dto;
    }

    private PostingRuleLineDto toLineDto(PostingRuleLine line) {
        PostingRuleLineDto dto = new PostingRuleLineDto();
        dto.setAccountCode(line.getAccountCode());
        dto.setSide(line.getSide() == null ? null : line.getSide().name());
        dto.setAmountBasis(line.getAmountBasis() == null ? null : line.getAmountBasis().name());
        dto.setLineOrder(line.getLineOrder());
        return dto;
    }
}
