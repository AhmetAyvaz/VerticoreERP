package com.serp.service;

import com.serp.domain.accounting.PostingSide;
import com.serp.domain.hr.Employee;
import com.serp.domain.hr.PayrollAccountRole;
import com.serp.domain.hr.PayrollItemDefinition;
import com.serp.domain.hr.PayrollLine;
import com.serp.domain.hr.PayrollLineItem;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 238 FAZ 1 - "Personel Hesap Bağlantısı" motoru. Bugüne kadar (bu proje
 * ÖNCESİ) bordro TEK toplu yevmiye fişiyle postalanıyordu (4 sabit hesap, kişi/departman ayrımı
 * YOK - bkz. {@code V59__payroll_posting_rule.sql}). Bu sınıf, her bordro satırını (personeli)
 * {@link PayrollAccountRole}'ün 15 rolüne göre TEK TEK çözüp, AYNI hesaba düşen tutarları
 * BİRLEŞTİREREK (madde 235'in {@code ProductAccountRouter}'ındaki "hesaba göre merge" deseniyle
 * AYNI) bir satır listesi üretir.
 *
 * <p><b>Sıfır regresyon garantisi</b>: 12 rolün ({@code PERSONEL_GIDERI/YEMEK_YARDIMI/
 * YOL_YARDIMI/PERSONELE_BORCLAR/SGK_ISCI/SGK_ISVEREN/ISSIZLIK_ISCI/ISSIZLIK_ISVEREN/
 * GELIR_VERGISI/DAMGA_VERGISI/BES_KESINTISI/ICRA_KESINTISI/OZEL_SIGORTA_KESINTISI}) tutarları,
 * {@link com.serp.service.PayrollService#recalculateLine} içindeki 4 kova formülünün ({@code
 * employerCost/netPayable/sgkEmployer/taxWithholding}) MATEMATİKSEL OLARAK BİREBİR aynı toplamına
 * ("pure split") sahiptir - hiçbir eşleştirme tanımlanmamışsa (hepsi kendi {@link
 * PayrollAccountRole#defaultAccountCode()}'una düşer) her rol grubu AYNI 4 hesapta (770.01/
 * 335.01/361.01/360.01) birleşir, ÇIKTI BUGÜNKÜYLE (bu proje ÖNCESİ) BİREBİR AYNI olur.
 *
 * <p>{@code AVANS_MAHSUP}/{@code SGK_TESVIK_GELIRI} (bugün HİÇ ayrı hesabı olmayan iki kalem) ve
 * Faz 3'ün ({@code madde 237}) dinamik {@link PayrollLineItem} kalemleri (DEDUCTION tipi ve
 * EARNING/{@code exemptAmount}) yalnızca AÇIKÇA eşleştirilmişse (opt-in) "bağımsız dengeli çift"
 * deseniyle eklenir: mapped hesaba CREDİT + karşı tarafın (PERSONEL_GIDERI ya da PERSONELE_BORCLAR)
 * KENDİ çözümlenmiş hesabına AYNI tutarda DEBİT - toplam denge HER ZAMAN korunur (bkz. {@link
 * #build} sonunda {@code assertBalanced}).
 */
@Component
public class PayrollJournalBuilder {

    public record BuiltLine(String accountCode, PostingSide side, BigDecimal amount) {}

    private final PayrollAccountMappingResolverService resolverService;

    public PayrollJournalBuilder(PayrollAccountMappingResolverService resolverService) {
        this.resolverService = resolverService;
    }

    public List<BuiltLine> build(Long companyId, List<PayrollLine> lines, Map<Long, Employee> employeesById,
            Map<Long, List<PayrollLineItem>> itemsByLineId, Map<Long, PayrollItemDefinition> itemDefinitionsById) {
        Map<String, BigDecimal> debitByAccount = new LinkedHashMap<>();
        Map<String, BigDecimal> creditByAccount = new LinkedHashMap<>();
        Map<String, Long> departmentDimensionCache = new HashMap<>();

        for (PayrollLine line : lines) {
            Employee employee = employeesById.get(line.getEmployeeId());
            if (employee == null) {
                continue;
            }
            Long deptDimId = employee.getDepartment() == null || employee.getDepartment().isBlank() ? null
                    : departmentDimensionCache.computeIfAbsent(employee.getDepartment(),
                            code -> resolverService.resolveDepartmentDimensionId(companyId, code));

            // ── DEBİT: yardımların (Yemek/Yol) kendi hesabına, kalanı PERSONEL_GIDERI'ye ──
            BigDecimal mealAmount = nz(line.getMealAllowance());
            BigDecimal transportAmount = nz(line.getTransportAllowance());
            addAmount(debitByAccount, resolve(companyId, PayrollAccountRole.YEMEK_YARDIMI, employee, deptDimId), mealAmount);
            addAmount(debitByAccount, resolve(companyId, PayrollAccountRole.YOL_YARDIMI, employee, deptDimId), transportAmount);
            BigDecimal personelGideriAmount = nz(line.getEmployerCost()).subtract(mealAmount).subtract(transportAmount);

            // ── CREDİT: SGK 4 alt bileşen (teşvik sıralı olarak İŞVEREN paylarından düşülür -
            // LegalPayrollEngine'in kendi tavan formülüyle (sgkEmployer+unemploymentEmployer) AYNI
            // sırayla, "pure split" toplamın matematiksel EŞİTLİĞİNİ korumak için). ──
            BigDecimal incentiveRemaining = nz(line.getSgkIncentiveAmount());
            BigDecimal sgkIsverenReduction = incentiveRemaining.min(nz(line.getSgkEmployerShare()));
            BigDecimal sgkIsverenAmount = nz(line.getSgkEmployerShare()).subtract(sgkIsverenReduction);
            incentiveRemaining = incentiveRemaining.subtract(sgkIsverenReduction);
            BigDecimal issizlikIsverenReduction = incentiveRemaining.min(nz(line.getUnemploymentEmployer()));
            BigDecimal issizlikIsverenAmount = nz(line.getUnemploymentEmployer()).subtract(issizlikIsverenReduction);

            addAmount(creditByAccount, resolve(companyId, PayrollAccountRole.SGK_ISCI, employee, deptDimId), nz(line.getSgkEmployee()));
            addAmount(creditByAccount, resolve(companyId, PayrollAccountRole.SGK_ISVEREN, employee, deptDimId), sgkIsverenAmount);
            addAmount(creditByAccount, resolve(companyId, PayrollAccountRole.ISSIZLIK_ISCI, employee, deptDimId), nz(line.getUnemploymentEmployee()));
            addAmount(creditByAccount, resolve(companyId, PayrollAccountRole.ISSIZLIK_ISVEREN, employee, deptDimId), issizlikIsverenAmount);

            // ── CREDİT: vergi/kesinti 5 alt bileşen (taxWithholding kovasının pure split'i) ──
            BigDecimal incomeTaxNet = nz(line.getIncomeTax()).subtract(nz(line.getMinwageIncomeTaxExemption())).max(BigDecimal.ZERO);
            BigDecimal stampTaxNet = nz(line.getStampTax()).subtract(nz(line.getMinwageStampTaxExemption())).max(BigDecimal.ZERO);
            addAmount(creditByAccount, resolve(companyId, PayrollAccountRole.GELIR_VERGISI, employee, deptDimId), incomeTaxNet);
            addAmount(creditByAccount, resolve(companyId, PayrollAccountRole.DAMGA_VERGISI, employee, deptDimId), stampTaxNet);
            addAmount(creditByAccount, resolve(companyId, PayrollAccountRole.BES_KESINTISI, employee, deptDimId), nz(line.getBesDeduction()));
            addAmount(creditByAccount, resolve(companyId, PayrollAccountRole.ICRA_KESINTISI, employee, deptDimId), nz(line.getGarnishmentDeduction()));
            addAmount(creditByAccount, resolve(companyId, PayrollAccountRole.OZEL_SIGORTA_KESINTISI, employee, deptDimId), nz(line.getPrivateInsuranceDeduction()));

            // ── CREDİT: PERSONELE_BORCLAR (335) - netPayable, AVANS/dinamik DEDUCTION kalemleri
            // "bağımsız dengeli çift" ile ayrıca ele alınır (bu satır asla DEĞİŞMEZ). ──
            String personeleBorclarAccount = resolve(companyId, PayrollAccountRole.PERSONELE_BORCLAR, employee, deptDimId);
            addAmount(creditByAccount, personeleBorclarAccount, nz(line.getNetPayable()));

            // ── Opsiyonel (opt-in) "bağımsız dengeli çift" - yalnızca AÇIKÇA eşleştirilmişse ──
            applyOptionalUnbundle(debitByAccount, creditByAccount,
                    resolverService.resolveOverride(companyId, PayrollAccountRole.SGK_TESVIK_GELIRI, employee, deptDimId),
                    resolve(companyId, PayrollAccountRole.PERSONEL_GIDERI, employee, deptDimId), nz(line.getSgkIncentiveAmount()));
            applyOptionalUnbundle(debitByAccount, creditByAccount,
                    resolverService.resolveOverride(companyId, PayrollAccountRole.AVANS_MAHSUP, employee, deptDimId),
                    personeleBorclarAccount, nz(line.getAdvanceDeduction()));

            addAmount(debitByAccount, resolve(companyId, PayrollAccountRole.PERSONEL_GIDERI, employee, deptDimId), personelGideriAmount);

            // ── Faz 3 (madde 237) dinamik kalemler - yalnızca tanımın KENDİ accountCode'u
            // doluysa (opt-in, PayrollItemDefinition zaten şirket-geneli varsayılanı taşıyor). ──
            for (PayrollLineItem item : itemsByLineId.getOrDefault(line.getId(), List.of())) {
                PayrollItemDefinition def = itemDefinitionsById.get(item.getItemDefinitionId());
                if (def == null || def.getAccountCode() == null || def.getAccountCode().isBlank()) {
                    continue;
                }
                String itemAccount = def.getAccountCode();
                if (def.getItemType() == com.serp.domain.hr.PayrollItemType.DEDUCTION) {
                    // bugün hiç posted değil (advanceDeduction İLE AYNI muamele) - bağımsız çift.
                    applyOptionalUnbundle(debitByAccount, creditByAccount, Optional.of(itemAccount), personeleBorclarAccount, nz(item.getAmount()));
                } else if (nz(item.getExemptAmount()).signum() > 0) {
                    // netPayable'ın İÇİNDE zaten var (pure split - 335'ten bu hesaba TAŞI).
                    addAmount(creditByAccount, personeleBorclarAccount, nz(item.getExemptAmount()).negate());
                    addAmount(creditByAccount, itemAccount, nz(item.getExemptAmount()));
                } else if (nz(item.getTaxableAmount()).signum() > 0) {
                    // employerCost'un İÇİNDE zaten var (pure split - PERSONEL_GIDERI'DEN bu hesaba TAŞI).
                    String gideriAccount = resolve(companyId, PayrollAccountRole.PERSONEL_GIDERI, employee, deptDimId);
                    addAmount(debitByAccount, gideriAccount, nz(item.getTaxableAmount()).negate());
                    addAmount(debitByAccount, itemAccount, nz(item.getTaxableAmount()));
                }
            }
        }

        List<BuiltLine> result = new java.util.ArrayList<>();
        debitByAccount.forEach((account, amount) -> {
            if (amount.signum() != 0) {
                result.add(new BuiltLine(account, PostingSide.DEBIT, amount.setScale(2, java.math.RoundingMode.HALF_UP)));
            }
        });
        creditByAccount.forEach((account, amount) -> {
            if (amount.signum() != 0) {
                result.add(new BuiltLine(account, PostingSide.CREDIT, amount.setScale(2, java.math.RoundingMode.HALF_UP)));
            }
        });
        assertBalanced(result);
        return result;
    }

    /** bkz. sınıf yorumu - mapped hesaba CREDİT + karşı tarafa (counterDebitAccount) AYNI
     * tutarda DEBİT. Yalnızca AÇIKÇA bir override varsa ({@code mappedAccountOpt} dolu) çalışır. */
    private void applyOptionalUnbundle(Map<String, BigDecimal> debitByAccount, Map<String, BigDecimal> creditByAccount,
            Optional<String> mappedAccountOpt, String counterDebitAccount, BigDecimal amount) {
        if (mappedAccountOpt.isEmpty() || amount == null || amount.signum() <= 0) {
            return;
        }
        addAmount(creditByAccount, mappedAccountOpt.get(), amount);
        addAmount(debitByAccount, counterDebitAccount, amount);
    }

    private String resolve(Long companyId, String baseCode, Employee employee, Long deptDimId) {
        return resolverService.resolveOrDefault(companyId, baseCode, employee, deptDimId);
    }

    private static void addAmount(Map<String, BigDecimal> byAccount, String accountCode, BigDecimal amount) {
        if (accountCode == null || amount == null || amount.signum() == 0) {
            return;
        }
        byAccount.merge(accountCode, amount, BigDecimal::add);
    }

    /** bkz. sınıf yorumu - gerçek muhasebe fişi olduğundan, herhangi bir hesaplama hatası
     * DENGESİZ bir fişin SESSİZCE kaydedilmesi yerine burada YÜKSEK SESLE patlar. */
    private void assertBalanced(List<BuiltLine> lines) {
        BigDecimal debit = lines.stream().filter(l -> l.side() == PostingSide.DEBIT).map(BuiltLine::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = lines.stream().filter(l -> l.side() == PostingSide.CREDIT).map(BuiltLine::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (debit.subtract(credit).abs().compareTo(new BigDecimal("0.05")) > 0) {
            throw new IllegalStateException("Bordro yevmiye fişi dengesiz üretildi (borç=" + debit + ", alacak=" + credit
                    + ") - Personel Hesap Bağlantısı eşleştirmeleri gözden geçirilmeli");
        }
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
