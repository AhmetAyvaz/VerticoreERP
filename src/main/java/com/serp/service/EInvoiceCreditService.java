package com.serp.service;

import com.serp.domain.integration.CompanyEinvoiceCreditSnapshot;
import com.serp.domain.integration.IntegrationCategory;
import com.serp.repository.CompanyEinvoiceCreditSnapshotRepository;
import com.serp.repository.CompanyRepository;
import com.serp.service.einvoice.UyumsoftEInvoiceClient;
import com.serp.service.integration.IntegrationConfigService;
import com.serp.service.integration.IntegrationContext;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Platform paneli: şirketin e-Fatura kontörü (Uyumsoft {@code GetCustomerCreditInfo}). Her yenileme yeni bir anlık görüntü
 * yazar; böylece kalan kontör ve kullanım zaman içinde izlenebilir. Sorgu şirketin KENDİ entegrasyon bilgileriyle yapılır.
 */
@Service
public class EInvoiceCreditService {

    private static final Logger log = LoggerFactory.getLogger(EInvoiceCreditService.class);

    private final IntegrationConfigService integrationConfigService;
    private final UyumsoftEInvoiceClient uyumsoftClient;
    private final CompanyEinvoiceCreditSnapshotRepository snapshotRepository;
    private final CompanyRepository companyRepository;
    private final JdbcTemplate jdbc;

    public EInvoiceCreditService(IntegrationConfigService integrationConfigService, UyumsoftEInvoiceClient uyumsoftClient,
            CompanyEinvoiceCreditSnapshotRepository snapshotRepository, CompanyRepository companyRepository, JdbcTemplate jdbc) {
        this.integrationConfigService = integrationConfigService;
        this.uyumsoftClient = uyumsoftClient;
        this.snapshotRepository = snapshotRepository;
        this.companyRepository = companyRepository;
        this.jdbc = jdbc;
    }

    /**
     * Şirketin kontörünü entegratörden çeker ve kaydeder. Entegrasyon yoksa/Uyumsoft değilse boş döner (sorgulanacak bir şey yok);
     * sorgu başarısızsa hata mesajlı bir satır yazılır (panoda "sorgulanamadı" görünür).
     */
    public Optional<CompanyEinvoiceCreditSnapshot> refresh(Long companyId) {
        IntegrationContext ctx = integrationConfigService.resolveActive(companyId, IntegrationCategory.E_TRANSFORMATION).orElse(null);
        if (ctx == null || !UyumsoftEInvoiceClient.PROVIDER_CODE.equalsIgnoreCase(ctx.providerCode())) {
            return Optional.empty();
        }
        UyumsoftEInvoiceClient.CreditResult result = uyumsoftClient.getCustomerCreditInfo(ctx);
        CompanyEinvoiceCreditSnapshot s = new CompanyEinvoiceCreditSnapshot();
        s.setCompanyId(companyId);
        s.setProvider(UyumsoftEInvoiceClient.PROVIDER_CODE);
        if (!result.success()) {
            s.setErrorMessage(truncate(result.error()));
        } else {
            List<UyumsoftEInvoiceClient.CreditInfo> items = result.items();
            s.setCredits(items.stream().map(UyumsoftEInvoiceClient.CreditInfo::credits).filter(java.util.Objects::nonNull)
                    .reduce(Integer::sum).orElse(null));
            s.setLastBoughtQuantity(items.stream().map(UyumsoftEInvoiceClient.CreditInfo::lastBoughtQuantity)
                    .filter(java.util.Objects::nonNull).reduce(Integer::sum).orElse(null));
            s.setContractEnd(items.stream().map(UyumsoftEInvoiceClient.CreditInfo::contractEnd).filter(java.util.Objects::nonNull)
                    .min(LocalDate::compareTo).orElse(null));
            s.setIsPrepaid(items.stream().anyMatch(i -> Boolean.TRUE.equals(i.prepaid())));
            s.setNeedToBuy(items.stream().anyMatch(i -> Boolean.TRUE.equals(i.needToBuy())));
            s.setDetail(items.stream().map(i -> (i.product() == null ? "?" : i.product()) + ":" + (i.credits() == null ? "-" : i.credits()))
                    .collect(Collectors.joining("; ")));
        }
        return Optional.of(snapshotRepository.save(s));
    }

    public Optional<CompanyEinvoiceCreditSnapshot> latest(Long companyId) {
        return snapshotRepository.findFirstByCompanyIdOrderByCapturedAtDesc(companyId);
    }

    public List<CompanyEinvoiceCreditSnapshot> history(Long companyId) {
        return snapshotRepository.findTop30ByCompanyIdOrderByCapturedAtDesc(companyId);
    }

    /** Sistemin son N günde gönderdiği e-belge (e-Fatura/e-Arşiv) sayısı; entegratör sayacıyla karşılaştırma içindir. */
    public long sentDocumentsLastDays(Long companyId, int days) {
        Long n = jdbc.queryForObject(
                "SELECT count(*) FROM invoices WHERE company_id = ? AND invoice_date >= ? AND efatura_status IS NOT NULL AND efatura_status <> 'NONE'",
                Long.class, companyId, LocalDate.now().minusDays(days));
        return n == null ? 0 : n;
    }

    /** Her sabah tüm kullanılabilir şirketlerin kontörünü kaydeder; bir şirketteki hata diğerlerini durdurmaz. */
    @Scheduled(cron = "${serp.platform.credit-refresh-cron:0 15 6 * * *}")
    public void refreshAll() {
        for (var c : companyRepository.findAll()) {
            if (!c.usable()) {
                continue;
            }
            try {
                refresh(c.getId());
            } catch (RuntimeException e) {
                log.warn("Şirket {} kontör yenilemesi başarısız: {}", c.getId(), e.getMessage());
            }
        }
    }

    private static String truncate(String s) {
        return s == null ? null : s.length() > 480 ? s.substring(0, 480) : s;
    }
}
