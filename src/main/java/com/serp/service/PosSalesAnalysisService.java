package com.serp.service;

import com.serp.domain.pos.KasaMutabakati;
import com.serp.domain.pos.KasaMutabakatiStatus;
import com.serp.domain.pos.PosDayLock;
import com.serp.domain.pos.PosPaymentType;
import com.serp.domain.pos.PosSale;
import com.serp.domain.pos.PosTerminal;
import com.serp.domain.pos.Store;
import com.serp.domain.user.User;
import com.serp.repository.KasaMutabakatiRepository;
import com.serp.repository.PosDayLockRepository;
import com.serp.repository.PosSaleRepository;
import com.serp.repository.PosTerminalRepository;
import com.serp.repository.StoreRepository;
import com.serp.repository.UserRepository;
import com.serp.web.dto.report.PosHourlyRowDto;
import com.serp.web.dto.report.PosReceiptRowDto;
import com.serp.web.dto.report.PosReconciliationRowDto;
import com.serp.web.dto.report.PosReconciliationSaveRequestDto;
import com.serp.web.dto.report.PosSalesAnalysisResponseDto;
import com.serp.web.dto.report.PosSalesKpiDto;
import com.serp.web.dto.report.PosTerminalSummaryRowDto;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS.md madde 69 (Rapor 3 - Sıcak Satış ve POS Kasa Raporu). "Gece Vardiyası Guard":
 * bitiş saati başlangıçtan küçükse (örn. 22:00-02:00) bitiş, bir sonraki takvim gününe yuvarlanır
 * (bkz. {@link #resolveShiftWindow}). Görünüm B (Kasa Mutabakatı) KASITLI olarak bu vardiya
 * penceresinden BAĞIMSIZDIR - "Gün Sonu" kavramı gereği her zaman {@code businessDate}'in TAM
 * takvim günü (00:00-24:00) üzerinden hesaplanır (bkz. {@link #systemCashForDay} - bilinçli
 * kapsam kararı, bkz. PROGRESS.md madde 69).
 */
@Service
public class PosSalesAnalysisService {

    private final PosSaleRepository posSaleRepository;
    private final StoreRepository storeRepository;
    private final PosTerminalRepository posTerminalRepository;
    private final UserRepository userRepository;
    private final KasaMutabakatiRepository kasaMutabakatiRepository;
    private final PosDayLockRepository posDayLockRepository;

    public PosSalesAnalysisService(
            PosSaleRepository posSaleRepository,
            StoreRepository storeRepository,
            PosTerminalRepository posTerminalRepository,
            UserRepository userRepository,
            KasaMutabakatiRepository kasaMutabakatiRepository,
            PosDayLockRepository posDayLockRepository) {
        this.posSaleRepository = posSaleRepository;
        this.storeRepository = storeRepository;
        this.posTerminalRepository = posTerminalRepository;
        this.userRepository = userRepository;
        this.kasaMutabakatiRepository = kasaMutabakatiRepository;
        this.posDayLockRepository = posDayLockRepository;
    }

    /** bkz. "Gece Vardiyası Guard". */
    private LocalDateTime[] resolveShiftWindow(LocalDate businessDate, LocalTime startTime, LocalTime endTime) {
        LocalDateTime from = LocalDateTime.of(businessDate, startTime);
        LocalDateTime to = endTime.compareTo(startTime) <= 0
                ? LocalDateTime.of(businessDate.plusDays(1), endTime)
                : LocalDateTime.of(businessDate, endTime);
        return new LocalDateTime[] {from, to};
    }

    public PosSalesAnalysisResponseDto analyze(
            Long companyId,
            LocalDate businessDate,
            LocalTime startTime,
            LocalTime endTime,
            Long storeId,
            Long posTerminalId,
            PosPaymentType paymentType,
            Long cashierUserId) {
        LocalDateTime[] window = resolveShiftWindow(businessDate, startTime, endTime);
        List<PosSale> sales = posSaleRepository.findForAnalysis(
                companyId, window[0], window[1], storeId, posTerminalId, cashierUserId, paymentType);

        Map<Long, Store> storesById = new LinkedHashMap<>();
        storeRepository.findByCompanyIdAndIsDeletedFalse(companyId).forEach(s -> storesById.put(s.getId(), s));
        Map<Long, PosTerminal> terminalsById = new LinkedHashMap<>();
        posTerminalRepository.findByCompanyIdAndIsDeletedFalse(companyId).forEach(t -> terminalsById.put(t.getId(), t));
        Map<Long, User> usersById = new LinkedHashMap<>();
        userRepository.findByCompanyId(companyId).forEach(u -> usersById.put(u.getId(), u));

        // KPI
        BigDecimal totalRevenue = BigDecimal.ZERO;
        Map<PosPaymentType, BigDecimal> distribution = new EnumMap<>(PosPaymentType.class);
        for (PosSale s : sales) {
            totalRevenue = totalRevenue.add(s.getGrossAmount());
            distribution.merge(s.getPaymentType(), s.getGrossAmount(), BigDecimal::add);
        }
        long txCount = sales.size();
        BigDecimal avgBasket =
                txCount == 0 ? BigDecimal.ZERO : totalRevenue.divide(BigDecimal.valueOf(txCount), 2, RoundingMode.HALF_UP);
        Map<String, BigDecimal> distributionByName = new LinkedHashMap<>();
        for (Map.Entry<PosPaymentType, BigDecimal> e : distribution.entrySet()) {
            distributionByName.put(e.getKey().name(), round2(e.getValue()));
        }
        PosSalesKpiDto kpi = new PosSalesKpiDto(round2(totalRevenue), txCount, avgBasket, distributionByName);

        // Görünüm A - kasa/terminal + kasiyer bazlı özet
        record GroupKey(Long storeId, Long terminalId, Long cashierId) {}
        Map<GroupKey, List<PosSale>> grouped = new LinkedHashMap<>();
        for (PosSale s : sales) {
            grouped.computeIfAbsent(new GroupKey(s.getStoreId(), s.getPosTerminalId(), s.getCashierUserId()), k -> new ArrayList<>())
                    .add(s);
        }
        List<PosTerminalSummaryRowDto> terminalSummary = new ArrayList<>();
        for (Map.Entry<GroupKey, List<PosSale>> e : grouped.entrySet()) {
            BigDecimal nakit = BigDecimal.ZERO;
            BigDecimal kk = BigDecimal.ZERO;
            BigDecimal yk = BigDecimal.ZERO;
            BigDecimal net = BigDecimal.ZERO;
            for (PosSale s : e.getValue()) {
                net = net.add(s.getGrossAmount());
                switch (s.getPaymentType()) {
                    case NAKIT -> nakit = nakit.add(s.getGrossAmount());
                    case KREDI_KARTI -> kk = kk.add(s.getGrossAmount());
                    case YEMEK_KARTI -> yk = yk.add(s.getGrossAmount());
                    default -> {
                        /* HEDIYE_CEKI/HAVALE Net Ciro'ya dahil, ayrı kolonu yok */
                    }
                }
            }
            Store store = storesById.get(e.getKey().storeId());
            PosTerminal terminal = terminalsById.get(e.getKey().terminalId());
            User cashier = usersById.get(e.getKey().cashierId());
            terminalSummary.add(new PosTerminalSummaryRowDto(
                    e.getKey().storeId(),
                    store == null ? null : store.getStoreName(),
                    e.getKey().terminalId(),
                    terminal == null ? null : terminal.getTerminalName(),
                    e.getKey().cashierId(),
                    cashier == null ? "Atanmamış" : cashier.getFullName(),
                    e.getValue().size(),
                    round2(nakit),
                    round2(kk),
                    round2(yk),
                    round2(net)));
        }
        terminalSummary.sort(Comparator.comparing(PosTerminalSummaryRowDto::netCiro).reversed());

        // Görünüm C - saatlik yoğunluk (0-23, filtre penceresi içindeki fişler)
        Map<Integer, long[]> hourCounts = new LinkedHashMap<>();
        Map<Integer, BigDecimal> hourRevenue = new LinkedHashMap<>();
        for (PosSale s : sales) {
            int hour = s.getSaleDatetime().getHour();
            hourCounts.merge(hour, new long[] {1}, (a, b) -> new long[] {a[0] + 1});
            hourRevenue.merge(hour, s.getGrossAmount(), BigDecimal::add);
        }
        List<PosHourlyRowDto> hourly = new ArrayList<>();
        for (int h = 0; h < 24; h++) {
            if (hourCounts.containsKey(h)) {
                hourly.add(new PosHourlyRowDto(h, hourCounts.get(h)[0], round2(hourRevenue.get(h))));
            }
        }

        // Görünüm B - Kasa Mutabakatı (TAM takvim günü, vardiya penceresinden bağımsız)
        List<PosTerminal> terminalsForReconciliation = storeId == null
                ? posTerminalRepository.findByCompanyIdAndIsDeletedFalse(companyId)
                : posTerminalRepository.findByStoreIdAndIsDeletedFalse(storeId);
        List<PosReconciliationRowDto> reconciliation = new ArrayList<>();
        boolean allReconciled = !terminalsForReconciliation.isEmpty();
        for (PosTerminal terminal : terminalsForReconciliation) {
            BigDecimal systemCash = systemCashForDay(companyId, terminal.getId(), businessDate);
            var existing = kasaMutabakatiRepository.findByPosTerminalIdAndBusinessDate(terminal.getId(), businessDate);
            Store store = storesById.get(terminal.getStoreId());
            if (existing.isPresent()) {
                KasaMutabakati k = existing.get();
                reconciliation.add(new PosReconciliationRowDto(
                        terminal.getId(),
                        terminal.getTerminalName(),
                        store == null ? null : store.getStoreName(),
                        round2(systemCash),
                        k.getCountedCashAmount() == null ? null : round2(k.getCountedCashAmount()),
                        k.getDifferenceAmount() == null ? null : round2(k.getDifferenceAmount()),
                        k.getStatus().name()));
                if (k.getStatus() != KasaMutabakatiStatus.CONFIRMED) {
                    allReconciled = false;
                }
            } else {
                reconciliation.add(new PosReconciliationRowDto(
                        terminal.getId(), terminal.getTerminalName(), store == null ? null : store.getStoreName(),
                        round2(systemCash), null, null, "DRAFT"));
                allReconciled = false;
            }
        }

        boolean dayLocked = posDayLockRepository.findByCompanyIdAndBusinessDate(companyId, businessDate).isPresent();

        return new PosSalesAnalysisResponseDto(kpi, terminalSummary, reconciliation, hourly, dayLocked, allReconciled);
    }

    private BigDecimal systemCashForDay(Long companyId, Long posTerminalId, LocalDate businessDate) {
        LocalDateTime from = LocalDateTime.of(businessDate, LocalTime.MIN);
        LocalDateTime to = LocalDateTime.of(businessDate.plusDays(1), LocalTime.MIN);
        BigDecimal total = BigDecimal.ZERO;
        for (PosSale s : posSaleRepository.findByTerminalAndRange(companyId, posTerminalId, from, to)) {
            if (s.getPaymentType() == PosPaymentType.NAKIT) {
                total = total.add(s.getGrossAmount());
            }
        }
        return total;
    }

    /** bkz. Görünüm B - satır bazlı "Fiziksel Sayılan Nakit" [Kaydet/Taslak]. */
    @Transactional
    public PosReconciliationRowDto saveReconciliation(Long companyId, Long userId, PosReconciliationSaveRequestDto request) {
        if (posDayLockRepository.findByCompanyIdAndBusinessDate(companyId, request.businessDate()).isPresent()) {
            throw new BusinessRuleViolationException(
                    "Bu gün için mutabakat zaten kilitlenmiş, değişiklik yapılamaz: " + request.businessDate());
        }
        PosTerminal terminal = posTerminalRepository
                .findById(request.posTerminalId())
                .orElseThrow(() -> new IllegalArgumentException("Kasa/Terminal bulunamadi: id=" + request.posTerminalId()));
        BigDecimal systemCash = systemCashForDay(companyId, terminal.getId(), request.businessDate());

        KasaMutabakati row = kasaMutabakatiRepository
                .findByPosTerminalIdAndBusinessDate(terminal.getId(), request.businessDate())
                .orElseGet(KasaMutabakati::new);
        row.setCompanyId(companyId);
        row.setPosTerminalId(terminal.getId());
        row.setBusinessDate(request.businessDate());
        row.setSystemCashAmount(systemCash);
        row.setCountedCashAmount(request.countedCashAmount());
        if (request.countedCashAmount() != null) {
            row.setDifferenceAmount(request.countedCashAmount().subtract(systemCash));
        }
        if (row.getCreatedAt() == null) {
            row.setCreatedBy(userId);
            row.setCreatedAt(LocalDateTime.now());
        }
        if (request.confirm()) {
            if (request.countedCashAmount() == null) {
                throw new BusinessRuleViolationException("Onaylamak icin Fiziksel Sayilan Nakit girilmelidir.");
            }
            row.setStatus(KasaMutabakatiStatus.CONFIRMED);
            row.setConfirmedBy(userId);
            row.setConfirmedAt(LocalDateTime.now());
        } else {
            row.setStatus(KasaMutabakatiStatus.DRAFT);
        }
        KasaMutabakati saved = kasaMutabakatiRepository.save(row);

        return new PosReconciliationRowDto(
                terminal.getId(),
                terminal.getTerminalName(),
                null,
                round2(saved.getSystemCashAmount()),
                saved.getCountedCashAmount() == null ? null : round2(saved.getCountedCashAmount()),
                saved.getDifferenceAmount() == null ? null : round2(saved.getDifferenceAmount()),
                saved.getStatus().name());
    }

    /** bkz. "[🔒 Gün Sonu Kasa Mutabakatını Onayla]" - o günkü TÜM terminallerin mutabakatı
     * CONFIRMED olmadıkça devre dışı kalmalı (bkz. frontend allReconciled bayrağı); burada
     * SUNUCU tarafında da aynı kural TEKRAR doğrulanır (istemci kontrolüne güvenilmez). */
    @Transactional
    public void confirmDayLock(Long companyId, Long userId, LocalDate businessDate) {
        if (posDayLockRepository.findByCompanyIdAndBusinessDate(companyId, businessDate).isPresent()) {
            return; // idempotent - zaten kilitli
        }
        List<PosTerminal> terminals = posTerminalRepository.findByCompanyIdAndIsDeletedFalse(companyId);
        if (terminals.isEmpty()) {
            throw new BusinessRuleViolationException("Hic kasa/terminal tanimli degil.");
        }
        for (PosTerminal terminal : terminals) {
            var recon = kasaMutabakatiRepository.findByPosTerminalIdAndBusinessDate(terminal.getId(), businessDate);
            if (recon.isEmpty() || recon.get().getStatus() != KasaMutabakatiStatus.CONFIRMED) {
                throw new BusinessRuleViolationException(
                        "Tum kasalarin mutabakati onaylanmadan gun sonu kilitlenemez: " + terminal.getTerminalName());
            }
        }
        PosDayLock lock = new PosDayLock();
        lock.setCompanyId(companyId);
        lock.setBusinessDate(businessDate);
        lock.setLockedBy(userId);
        lock.setLockedAt(LocalDateTime.now());
        posDayLockRepository.save(lock);
    }

    /** bkz. Görünüm A - kasa satırı tıklanınca açılan Popup: o terminalin o günkü fiş listesi. */
    public List<PosReceiptRowDto> receiptsForTerminal(Long companyId, Long posTerminalId, LocalDate businessDate) {
        LocalDateTime from = LocalDateTime.of(businessDate, LocalTime.MIN);
        LocalDateTime to = LocalDateTime.of(businessDate.plusDays(1), LocalTime.MIN);
        List<PosReceiptRowDto> result = new ArrayList<>();
        for (PosSale s : posSaleRepository.findByTerminalAndRange(companyId, posTerminalId, from, to)) {
            result.add(new PosReceiptRowDto(s.getId(), s.getReceiptNumber(), s.getSaleDatetime(), s.getPaymentType().name(), s.getGrossAmount()));
        }
        return result;
    }

    private static BigDecimal round2(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value).setScale(2, RoundingMode.HALF_UP);
    }
}
