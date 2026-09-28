package com.serp.service;

import com.serp.domain.accounting.DepreciationScheduleEntry;
import com.serp.domain.accounting.FixedAsset;
import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.PostingEventType;
import com.serp.repository.DepreciationScheduleRepository;
import com.serp.repository.FixedAssetRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 133 FAZ B ([TC-MIZAN-008 / TC-EKRAN-008]) - Duran Varlık + Amortisman
 * motoru. Eşit Tutarlı (STRAIGHT_LINE) veya Azalan Bakiyeler (DECLINING_BALANCE); {@code
 * proRataFirstYear} ise kıst amortisman (ilk yıl aktife giriş ayından itibaren). Aylık plan
 * ({@code depreciation_schedule}) üretilir; "Amortisman Fişi Üret" ile bir dönemin tüm varlık
 * satırları KENDİ hesaplarına (bkz. {@link FixedAsset#getExpenseAccount()}/{@link
 * FixedAsset#getAccumDeprAccount()}) göre postalanır, AYNI hesaba düşenler TEK satırda birleşir
 * (DEPRECIATION_POSTED) - bkz. {@link #postPeriod} sınıf içi yorumu (PROGRESS madde 239 FAZ 1,
 * madde 235'in {@code ProductAccountRouter}/madde 238'in {@code PayrollJournalBuilder}'ındaki
 * "hesaba göre merge" deseniyle AYNI).
 */
@Service
public class DepreciationService {

    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.AccountRoleService accountRoleService;

    private final FixedAssetRepository assetRepository;
    private final DepreciationScheduleRepository scheduleRepository;
    private final com.serp.repository.JournalEntryRepository journalEntryRepository;
    private final DocumentNumberGenerator documentNumberGenerator;
    private final AccountingPeriodLockService accountingPeriodLockService;
    private final ResilientJournalNumberService resilientJournalNumberService;
    private final SystemParameterService systemParameterService;
    private final LegalRateService legalRateService;
    private final JournalVoucherTypeResolver journalVoucherTypeResolver;

    // bkz. test.md HC-04 - hesap kodlari V137 ile system_parameters'a tasindi; asagidakiler
    // parametre yoksa kullanilan (onceki davranisla ayni) varsayilanlardir.

    public DepreciationService(FixedAssetRepository assetRepository, DepreciationScheduleRepository scheduleRepository,
            com.serp.repository.JournalEntryRepository journalEntryRepository,
            DocumentNumberGenerator documentNumberGenerator,
            AccountingPeriodLockService accountingPeriodLockService,
            ResilientJournalNumberService resilientJournalNumberService,
            SystemParameterService systemParameterService,
            LegalRateService legalRateService,
            JournalVoucherTypeResolver journalVoucherTypeResolver) {
        this.assetRepository = assetRepository;
        this.scheduleRepository = scheduleRepository;
        this.journalEntryRepository = journalEntryRepository;
        this.documentNumberGenerator = documentNumberGenerator;
        this.accountingPeriodLockService = accountingPeriodLockService;
        this.resilientJournalNumberService = resilientJournalNumberService;
        this.systemParameterService = systemParameterService;
        this.legalRateService = legalRateService;
        this.journalVoucherTypeResolver = journalVoucherTypeResolver;
    }

    public List<FixedAsset> list(Long companyId) {
        return assetRepository.findByCompanyIdOrderByAssetCodeAsc(companyId);
    }

    public List<DepreciationScheduleEntry> schedule(Long assetId) {
        return scheduleRepository.findByAssetIdOrderByPeriodYearAscPeriodMonthAsc(assetId);
    }

    @Transactional
    public FixedAsset save(Long companyId, Long userId, FixedAsset asset) {
        asset.setCompanyId(companyId);
        if (asset.getDepreciationBasis() == null || asset.getDepreciationBasis().isBlank()) {
            asset.setDepreciationBasis(systemParameterService.getString(companyId, "ACCT_DEPRECIATION_BASIS", "VUK"));
        }
        if ("VUK".equals(asset.getDepreciationBasis())) {
            asset.setSalvageValue(BigDecimal.ZERO); // VUK'ta hurda/kalıntı değer düşülmez
        }
        if (asset.getId() == null) {
            if (assetRepository.existsByCompanyIdAndAssetCode(companyId, asset.getAssetCode())) {
                throw new BusinessRuleViolationException("Bu demirbaş kodu zaten kayıtlı: " + asset.getAssetCode());
            }
            asset.setCreatedBy(userId);
        }
        FixedAsset saved = assetRepository.save(asset);
        rebuildSchedule(saved);
        return saved;
    }

    /** Amortisman planını (baştan) üretir. Zaten AKTARILMIŞ satırlar korunur, yalnızca
     * kalan (posted=false) satırlar yeniden hesaplanır. */
    @Transactional
    public void rebuildSchedule(FixedAsset asset) {
        List<DepreciationScheduleEntry> existing = scheduleRepository.findByAssetIdOrderByPeriodYearAscPeriodMonthAsc(asset.getId());
        BigDecimal postedAccum = existing.stream().filter(e -> Boolean.TRUE.equals(e.getPosted()))
                .map(DepreciationScheduleEntry::getDepreciationAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        int lastPostedIndex = -1;
        for (int i = 0; i < existing.size(); i++) {
            if (Boolean.TRUE.equals(existing.get(i).getPosted())) {
                lastPostedIndex = i;
            }
        }
        // aktarılmamış satırları sil
        for (int i = existing.size() - 1; i > lastPostedIndex; i--) {
            scheduleRepository.delete(existing.get(i));
        }
        scheduleRepository.flush(); // (asset_id, year, month) UNIQUE - insert'ten önce delete'ler DB'ye gitmeli

        if ("VUK".equals(asset.getDepreciationBasis())) {
            scheduleRepository.saveAll(planVuk(asset, existing.stream().filter(e -> Boolean.TRUE.equals(e.getPosted())).toList()));
            return;
        }
        BigDecimal cost = asset.getAcquisitionCost();
        BigDecimal salvage = nz(asset.getSalvageValue());
        BigDecimal depreciableBase = cost.subtract(salvage).max(BigDecimal.ZERO);
        int lifeMonths = Math.max(1, asset.getUsefulLifeYears() * 12);

        LocalDate start = asset.getAcquisitionDate();
        BigDecimal accum = postedAccum;
        List<DepreciationScheduleEntry> plan = new ArrayList<>();

        if ("DECLINING_BALANCE".equalsIgnoreCase(asset.getMethod())) {
            BigDecimal rate = asset.getDecliningRate() != null && asset.getDecliningRate().signum() > 0
                    ? asset.getDecliningRate().divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP)
                    : BigDecimal.valueOf(2).divide(BigDecimal.valueOf(asset.getUsefulLifeYears()), 6, RoundingMode.HALF_UP);
            BigDecimal maxRate = legalRateService.decimal(asset.getCompanyId(), "LEGAL_DECLINING_MAX_RATE", null)
                    .divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP); // VUK azalan bakiyeler tavanı (varsayılan %50)
            if (rate.compareTo(maxRate) > 0) {
                rate = maxRate;
            }
            BigDecimal bookValue = cost.subtract(accum);
            for (int y = 0; y < asset.getUsefulLifeYears(); y++) {
                BigDecimal yearDepr = (y == asset.getUsefulLifeYears() - 1)
                        ? bookValue.subtract(salvage).max(BigDecimal.ZERO)  // son yıl: kalanı bitir
                        : bookValue.multiply(rate).setScale(2, RoundingMode.HALF_UP);
                BigDecimal monthly = yearDepr.divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_UP);
                for (int m = 0; m < 12; m++) {
                    BigDecimal amt = (m == 11) ? yearDepr.subtract(monthly.multiply(BigDecimal.valueOf(11))) : monthly;
                    accum = accum.add(amt);
                    bookValue = bookValue.subtract(amt);
                    plan.add(entry(asset, start.plusMonths((long) y * 12 + m), amt, accum, cost.subtract(accum)));
                }
            }
        } else {
            BigDecimal monthly = depreciableBase.divide(BigDecimal.valueOf(lifeMonths), 2, RoundingMode.HALF_UP);
            BigDecimal remaining = depreciableBase.subtract(accum);
            int monthsDone = lastPostedIndex + 1;
            int monthsLeft = lifeMonths - monthsDone;
            for (int m = 0; m < monthsLeft; m++) {
                BigDecimal amt = (m == monthsLeft - 1) ? remaining.max(BigDecimal.ZERO) : monthly;
                if (amt.signum() <= 0) {
                    break;
                }
                accum = accum.add(amt);
                remaining = remaining.subtract(amt);
                plan.add(entry(asset, start.plusMonths((long) monthsDone + m), amt, accum, cost.subtract(accum)));
            }
        }
        scheduleRepository.saveAll(plan);
    }

    /** VUK 313-321: amortisman mali yıl (takvim yılı) esaslıdır; her yılın tutarı yıl sonunda (Aralık) ayrılır.
     * Kıst (aktife giriş ayından itibaren) yalnız binek otomobilde (VUK 320) — varlık kartındaki "Kıst" işaretiyle.
     * Azalan bakiyelerde oran 2×normal, en çok %50; ilk yıl alış bedeli, sonrası net defter değeri üzerinden; normal
     * yöntemle bulunan tutar daha yüksekse normale geçilir (VUK 315 serbest), son dönemde kalan bakiye tümüyle yok edilir.
     * Aktarılmış (posted) yıllar aynen korunur; plan yalnız kalan yıllar için yeniden kurulur. */
    private List<DepreciationScheduleEntry> planVuk(FixedAsset asset, List<DepreciationScheduleEntry> posted) {
        BigDecimal cost = asset.getAcquisitionCost();
        int life = Math.max(1, asset.getUsefulLifeYears());
        int firstMonth = asset.getAcquisitionDate().getMonthValue();
        boolean prorata = Boolean.TRUE.equals(asset.getProRataFirstYear()) && firstMonth > 1;
        BigDecimal firstFraction = prorata
                ? BigDecimal.valueOf(13 - firstMonth).divide(BigDecimal.valueOf(12), 6, RoundingMode.HALF_UP) : BigDecimal.ONE;
        int periods = prorata ? life + 1 : life;
        boolean declining = "DECLINING_BALANCE".equalsIgnoreCase(asset.getMethod());
        BigDecimal rate = asset.getDecliningRate() != null && asset.getDecliningRate().signum() > 0
                ? asset.getDecliningRate().divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP)
                : BigDecimal.valueOf(2).divide(BigDecimal.valueOf(life), 6, RoundingMode.HALF_UP);
        BigDecimal maxRate = legalRateService.decimal(asset.getCompanyId(), "LEGAL_DECLINING_MAX_RATE", null)
                .divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP);
        if (rate.compareTo(maxRate) > 0) {
            rate = maxRate;
        }
        Map<Integer, BigDecimal> postedByYear = new HashMap<>();
        for (DepreciationScheduleEntry e : posted) {
            postedByYear.merge(e.getPeriodYear(), e.getDepreciationAmount(), BigDecimal::add);
        }
        BigDecimal annual = cost.divide(BigDecimal.valueOf(life), 2, RoundingMode.HALF_UP);
        BigDecimal accum = BigDecimal.ZERO;
        boolean switched = false;
        List<DepreciationScheduleEntry> plan = new ArrayList<>();
        for (int i = 0; i < periods; i++) {
            int year = asset.getAcquisitionDate().getYear() + i;
            BigDecimal book = cost.subtract(accum);
            BigDecimal amt;
            if (postedByYear.containsKey(year)) {
                accum = accum.add(postedByYear.get(year));
                continue;
            }
            if (i == periods - 1) {
                amt = book;
            } else if (declining) {
                BigDecimal decl = book.multiply(rate).multiply(i == 0 ? firstFraction : BigDecimal.ONE).setScale(2, RoundingMode.HALF_UP);
                BigDecimal normal = prorata ? decl : book.divide(BigDecimal.valueOf(periods - i), 2, RoundingMode.HALF_UP);
                if (switched || normal.compareTo(decl) > 0) {
                    switched = true;
                    amt = normal;
                } else {
                    amt = decl;
                }
            } else {
                amt = i == 0 ? annual.multiply(firstFraction).setScale(2, RoundingMode.HALF_UP) : annual;
            }
            amt = amt.min(book).max(BigDecimal.ZERO);
            if (amt.signum() <= 0) {
                continue;
            }
            accum = accum.add(amt);
            plan.add(entry(asset, LocalDate.of(year, 12, 1), amt, accum, cost.subtract(accum)));
        }
        return plan;
    }

    private DepreciationScheduleEntry entry(FixedAsset asset, LocalDate period, BigDecimal amt, BigDecimal accumAfter, BigDecimal bookAfter) {
        DepreciationScheduleEntry e = new DepreciationScheduleEntry();
        e.setCompanyId(asset.getCompanyId());
        e.setAssetId(asset.getId());
        e.setPeriodYear(period.getYear());
        e.setPeriodMonth(period.getMonthValue());
        e.setDepreciationAmount(amt.setScale(2, RoundingMode.HALF_UP));
        e.setAccumulatedAfter(accumAfter.setScale(2, RoundingMode.HALF_UP));
        e.setBookValueAfter(bookAfter.setScale(2, RoundingMode.HALF_UP));
        e.setPosted(false);
        return e;
    }

    /** bkz. PROGRESS madde 239 FAZ 1 - bir dönemin (yıl+ay) aktarılmamış tüm amortisman
     * satırları artık HER varlığın KENDİ {@code expenseAccount}/{@code accumDeprAccount}
     * alanlarına göre postalanır, AYNI hesaba düşen varlıklar TEK satırda birleşir (madde 235/
     * 238'in "hesaba göre merge" deseniyle AYNI). {@link com.serp.engine.PostingRuleEngine}/
     * {@code posting_rules} BİLİNÇLİ olarak BYPASS edilir - o motor "sabit N satır" varsayımıyla
     * tasarlanmış, varlık başına DEĞİŞKEN hesap/satır sayısını desteklemez (madde 238'deki
     * {@code PayrollService#postViaPayrollAccountMappings} İLE AYNI gerekçe) - ama numara
     * üretimi/fiş tipi tespiti/kilitli dönem kontrolü İÇİN AYNI paylaşılan servisler kullanılır.
     *
     * <p><b>Sıfır regresyon</b>: tüm varlıklar hâlâ varsayılan hesaplardaysa (770.20/257.01,
     * {@link FixedAsset} sınıf varsayılanı) çıktı BUGÜNKÜYLE (bu düzeltme ÖNCESİ) BİREBİR aynı
     * 2 satıra ("hesaba göre merge" TEK hesaba düştüğünden) toplanır - yeni bir "opt-in" bayrağı
     * GEREKMEDİ, çünkü hesap kodları zaten {@link FixedAsset} satırının KENDİSİNDE (ayrı bir
     * eşleştirme tablosunda değil) tutuluyor. */
    @Transactional
    public JournalEntry postPeriod(Long companyId, int year, int month, Long userId) {
        // bkz. test.md MUH-01 - önceden yalnızca TALEP EDİLEN dönem kontrol ediliyordu; atlanan
        // önceki dönemler varsa (kullanıcı bir ayı hiç postalamadan sonraki ayı postalamaya
        // çalışırsa) bunlar SESSİZCE hep "postalanmamış" kalıyor, sonra e-Defter kilidiyle
        // birleşince KALICI olarak postalanamaz hale geliyordu. Otomatik telafi: en erken
        // atlanan dönemden başlanıp talep edilen döneme kadar sırayla (her biri kendi ayı için,
        // kendi accountingPeriodLockService kontrolünden geçerek) postalanır - kilitli bir ara
        // dönem varsa o adımda mevcut, doğru hatayla durur (bu İSTENEN davranış).
        int targetKey = year * 12 + month;
        List<DepreciationScheduleEntry> unposted = scheduleRepository.findByCompanyIdAndPostedFalseOrderByPeriodYearAscPeriodMonthAsc(companyId);
        java.util.Optional<int[]> earliestSkipped = unposted.stream()
                .map(e -> new int[] {e.getPeriodYear(), e.getPeriodMonth()})
                .filter(p -> p[0] * 12 + p[1] < targetKey)
                .min(java.util.Comparator.comparingInt(p -> p[0] * 12 + p[1]));
        if (earliestSkipped.isPresent()) {
            int[] p = earliestSkipped.get();
            postSinglePeriod(companyId, p[0], p[1], userId);
            return postPeriod(companyId, year, month, userId);
        }
        return postSinglePeriod(companyId, year, month, userId);
    }

    private JournalEntry postSinglePeriod(Long companyId, int year, int month, Long userId) {
        List<DepreciationScheduleEntry> due = scheduleRepository
                .findByCompanyIdAndPeriodYearAndPeriodMonthAndPostedFalse(companyId, year, month);
        if (due.isEmpty()) {
            throw new BusinessRuleViolationException(year + "-" + String.format("%02d", month)
                    + " döneminde aktarılacak amortisman satırı yok.");
        }
        LocalDate entryDate = LocalDate.of(year, month, 1).withDayOfMonth(LocalDate.of(year, month, 1).lengthOfMonth());
        accountingPeriodLockService.assertNotLocked(companyId, entryDate);

        Map<Long, FixedAsset> assetCache = new HashMap<>();
        Map<String, BigDecimal> debitByAccount = new LinkedHashMap<>();
        Map<String, BigDecimal> creditByAccount = new LinkedHashMap<>();
        for (DepreciationScheduleEntry e : due) {
            FixedAsset asset = assetCache.computeIfAbsent(e.getAssetId(), id -> assetRepository.findById(id).orElse(null));
            if (asset == null) {
                continue;
            }
            debitByAccount.merge(asset.getExpenseAccount(), e.getDepreciationAmount(), BigDecimal::add);
            creditByAccount.merge(asset.getAccumDeprAccount(), e.getDepreciationAmount(), BigDecimal::add);
        }

        JournalEntry entry = new JournalEntry();
        entry.setCompanyId(companyId);
        entry.setEntryNumber(resilientJournalNumberService.next(companyId));
        entry.setEntryDate(entryDate);
        entry.setEntryType(com.serp.domain.accounting.JournalEntryType.OTOMATIK);
        entry.setSourceEvent(PostingEventType.DEPRECIATION_POSTED);
        entry.setSourceDocumentId((long) (year * 100 + month));
        entry.setDescription("Dönem Sonu Amortisman Fişi - " + year + "/" + String.format("%02d", month));
        entry.setCreatedBy(userId);
        entry.setCreatedAt(LocalDateTime.now());
        entry.setStatus(com.serp.domain.accounting.JournalStatus.POSTED);
        debitByAccount.forEach((account, amount) -> entry.addLine(jline(account, amount, true, null)));
        creditByAccount.forEach((account, amount) -> entry.addLine(jline(account, amount, false, null)));
        entry.setVoucherType(journalVoucherTypeResolver.resolve(entry.getLines()));
        JournalEntry saved = journalEntryRepository.save(entry);

        for (DepreciationScheduleEntry e : due) {
            e.setPosted(true);
            e.setJournalEntryId(saved.getId());
            scheduleRepository.save(e);
            FixedAsset asset = assetCache.get(e.getAssetId());
            if (asset != null) {
                asset.setAccumulatedDepreciation(nz(asset.getAccumulatedDepreciation()).add(e.getDepreciationAmount()));
                if (asset.getAccumulatedDepreciation().compareTo(asset.getAcquisitionCost().subtract(nz(asset.getSalvageValue()))) >= 0) {
                    asset.setStatus("FULLY_DEPRECIATED");
                }
                assetRepository.save(asset);
            }
        }
        return saved;
    }

    /** bkz. PROGRESS madde 134 FAZ C ([TC-MIZAN-005]) - Duran Varlık Elden Çıkarma. proceeds =
     * satış bedeli (KDV hariç), tahsilAccount = 100.01 (nakit) / 120.01 (vadeli). Fiş: 257 birikmiş
     * amortisman BORÇ + tahsilat BORÇ / 25x maliyet ALACAK + kâr 679.03 / zarar 689.03. */
    @Transactional
    public FixedAsset dispose(Long companyId, Long assetId, LocalDate date, BigDecimal proceeds, String collectionAccount, Long userId) {
        FixedAsset a = assetRepository.findById(assetId)
                .filter(x -> companyId.equals(x.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Demirbaş bulunamadı: id=" + assetId));
        if ("DISPOSED".equals(a.getStatus())) {
            throw new BusinessRuleViolationException("Bu duran varlık zaten elden çıkarılmış.");
        }
        LocalDate d = date != null ? date : LocalDate.now();
        accountingPeriodLockService.assertNotLocked(companyId, d);
        BigDecimal cost = nz(a.getAcquisitionCost());
        BigDecimal accum = nz(a.getAccumulatedDepreciation());
        BigDecimal netBook = cost.subtract(accum);
        BigDecimal cash = nz(proceeds).max(BigDecimal.ZERO);
        BigDecimal gainLoss = cash.subtract(netBook); // + kâr, - zarar
        String collAcc = (collectionAccount == null || collectionAccount.isBlank())
                ? accountRoleService.require(companyId, com.serp.domain.accounting.AccountRole.ASSET_DISPOSAL_COLLECTION)
                : collectionAccount.trim();

        java.util.List<JournalEntryLine> lines = new java.util.ArrayList<>();
        if (accum.signum() > 0) {
            lines.add(jline(a.getAccumDeprAccount(), accum, true, "Birikmiş amortisman kapama"));
        }
        if (cash.signum() > 0) {
            lines.add(jline(collAcc, cash, true, "Satış bedeli tahsilat"));
        }
        lines.add(jline(a.getAssetAccount(), cost, false, "Varlık maliyeti çıkışı"));
        if (gainLoss.signum() > 0) {
            lines.add(jline(accountRoleService.require(companyId, com.serp.domain.accounting.AccountRole.ASSET_DISPOSAL_GAIN),
                    gainLoss, false, "Sabit kıymet satış kârı"));
        } else if (gainLoss.signum() < 0) {
            lines.add(jline(accountRoleService.require(companyId, com.serp.domain.accounting.AccountRole.ASSET_DISPOSAL_LOSS),
                    gainLoss.negate(), true, "Sabit kıymet satış zararı"));
        }
        JournalEntry entry = buildManualEntry(companyId, d, userId,
                "Duran Varlık Elden Çıkarma - " + a.getAssetCode() + " (" + a.getName() + ")", lines,
                PostingEventType.ASSET_DISPOSAL_POSTED, a.getId());
        journalEntryRepository.save(entry);

        a.setStatus("DISPOSED");
        a.setDisposalDate(d);
        return assetRepository.save(a);
    }

    /** bkz. PROGRESS madde 134 FAZ C ([TC-MIZAN-005]) - VUK Mük.298 Yeniden Değerleme:
     * maliyet ve birikmiş amortisman {@code rate}% oranında artırılır; net artış 522.01
     * (Yeniden Değerleme Artışları) özkaynağına yazılır. */
    @Transactional
    public FixedAsset revalue(Long companyId, Long assetId, BigDecimal ratePercent, LocalDate date, Long userId) {
        FixedAsset a = assetRepository.findById(assetId)
                .filter(x -> companyId.equals(x.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Demirbaş bulunamadı: id=" + assetId));
        if (ratePercent == null || ratePercent.signum() <= 0) {
            throw new BusinessRuleViolationException("Yeniden değerleme oranı pozitif olmalı.");
        }
        LocalDate d = date != null ? date : LocalDate.now();
        accountingPeriodLockService.assertNotLocked(companyId, d);
        BigDecimal factor = ratePercent.divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP);
        BigDecimal costIncrease = nz(a.getAcquisitionCost()).multiply(factor).setScale(2, RoundingMode.HALF_UP);
        BigDecimal accumIncrease = nz(a.getAccumulatedDepreciation()).multiply(factor).setScale(2, RoundingMode.HALF_UP);
        BigDecimal equityIncrease = costIncrease.subtract(accumIncrease);

        java.util.List<JournalEntryLine> lines = new java.util.ArrayList<>();
        lines.add(jline(a.getAssetAccount(), costIncrease, true, "Yeniden değerleme - maliyet artışı"));
        if (accumIncrease.signum() > 0) {
            lines.add(jline(a.getAccumDeprAccount(), accumIncrease, false, "Yeniden değerleme - birikmiş amortisman artışı"));
        }
        lines.add(jline(accountRoleService.require(companyId, com.serp.domain.accounting.AccountRole.ASSET_REVALUATION_FUND),
                equityIncrease, false, "MDV yeniden değerleme artışı"));
        JournalEntry entry = buildManualEntry(companyId, d, userId,
                "VUK Mük.298 Yeniden Değerleme - " + a.getAssetCode() + " (%" + ratePercent + ")", lines,
                PostingEventType.ASSET_REVALUATION_POSTED, a.getId());
        journalEntryRepository.save(entry);

        a.setAcquisitionCost(nz(a.getAcquisitionCost()).add(costIncrease));
        a.setAccumulatedDepreciation(nz(a.getAccumulatedDepreciation()).add(accumIncrease));
        assetRepository.save(a);
        rebuildSchedule(a);
        return a;
    }

    private JournalEntry buildManualEntry(Long companyId, LocalDate date, Long userId, String description,
            java.util.List<JournalEntryLine> lines, PostingEventType event, Long sourceDocId) {
        JournalEntry entry = new JournalEntry();
        entry.setCompanyId(companyId);
        entry.setEntryNumber(resilientJournalNumberService.next(companyId)); // bkz. test.md KAT-MUHASEBE-16
        entry.setEntryDate(date);
        entry.setEntryType(com.serp.domain.accounting.JournalEntryType.MAHSUP);
        entry.setVoucherType(com.serp.domain.accounting.JournalVoucherType.MAHSUP);
        entry.setSourceEvent(event);
        entry.setSourceDocumentId(sourceDocId);
        entry.setDescription(description);
        entry.setCreatedBy(userId);
        entry.setCreatedAt(java.time.LocalDateTime.now());
        entry.setStatus(com.serp.domain.accounting.JournalStatus.POSTED);
        lines.forEach(entry::addLine);
        return entry;
    }

    private static JournalEntryLine jline(String accountCode, BigDecimal amount, boolean debit, String desc) {
        JournalEntryLine l = new JournalEntryLine();
        l.setAccountCode(accountCode);
        l.setDescription(desc);
        BigDecimal a = amount.abs().setScale(2, RoundingMode.HALF_UP);
        if (debit) {
            l.setDebit(a);
        } else {
            l.setCredit(a);
        }
        return l;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
