package com.serp.service.edefter;

import com.serp.repository.ChartOfAccountRepository;
import com.serp.repository.CompanyRepository;
import com.serp.repository.JournalEntryLineRepository;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Envanter Defteri (E) + Beratı (EB): seçilen tarihteki bilanço bakiyelerinden üretilir, yerel PKCS#12 ile imzalanır, resmî
 * XSD + tam Schematron'dan geçmeyen dosya verilmez. Dosyalar VKN-YYYYMM-E/EB-000000.xml adıyla zip'lenir (e-Defter Uygulaması'na yüklenir).
 */
@Service
public class EdefterInventoryService {

    private final CompanyRepository companyRepository;
    private final ChartOfAccountRepository chartOfAccountRepository;
    private final JournalEntryLineRepository lineRepository;
    private final EdefterEnvanterGenerator generator;
    private final LocalPkcs12SignerProvider signer;
    private final EdefterOfficialSchema officialSchema;
    private final EdefterSchematron schematron;
    private final com.serp.repository.ProductRepository productRepository;
    private final com.serp.repository.StockMovementRepository movementRepository;
    private final com.serp.service.ProductAccountMappingResolverService accountResolver;
    private final com.serp.service.UnitService unitService;

    public EdefterInventoryService(CompanyRepository companyRepository, ChartOfAccountRepository chartOfAccountRepository,
            JournalEntryLineRepository lineRepository, EdefterEnvanterGenerator generator, LocalPkcs12SignerProvider signer,
            EdefterOfficialSchema officialSchema, EdefterSchematron schematron, com.serp.repository.ProductRepository productRepository,
            com.serp.repository.StockMovementRepository movementRepository,
            com.serp.service.ProductAccountMappingResolverService accountResolver, com.serp.service.UnitService unitService) {
        this.productRepository = productRepository;
        this.movementRepository = movementRepository;
        this.accountResolver = accountResolver;
        this.unitService = unitService;
        this.companyRepository = companyRepository;
        this.chartOfAccountRepository = chartOfAccountRepository;
        this.lineRepository = lineRepository;
        this.generator = generator;
        this.signer = signer;
        this.officialSchema = officialSchema;
        this.schematron = schematron;
    }

    /** İmzasız E ve EB (önizleme/test): [defter, berat]. */
    @Transactional(readOnly = true)
    public String[] generateUnsigned(Long companyId, LocalDate asOf) {
        var company = companyRepository.findById(companyId)
                .orElseThrow(() -> EdefterException.notFound("COMPANY_NOT_FOUND", "Şirket bulunamadı: " + companyId));
        Map<String, String> names = new HashMap<>();
        chartOfAccountRepository.findByCompanyId(companyId).forEach(a -> names.put(a.getAccountCode(), a.getAccountName()));
        Map<String, BigDecimal> balances = new HashMap<>();
        for (Object[] r : lineRepository.netBalancesAsOf(companyId, asOf)) {
            balances.put((String) r[0], (BigDecimal) r[1]);
        }
        var ctx = new EdefterXmlGenerator.Ctx(company, LocalDate.of(asOf.getYear(), 1, 1), LocalDate.of(asOf.getYear(), 12, 31), names, id -> null);
        String defter = generator.generateDefter(ctx, asOf, balances, stockLines(companyId, asOf));
        return new String[] {defter, generator.generateBerat(defter, defter.getBytes(java.nio.charset.StandardCharsets.UTF_8).length)};
    }

    /** Ürün bazlı stok satırları: miktar (tüm depolar) × son ağırlıklı ortalama maliyet; hesap = Stok Hesap Bağlantısı override'ı, yoksa 153. */
    private List<EdefterEnvanterGenerator.StockLine> stockLines(Long companyId, LocalDate asOf) {
        LocalDateTime before = asOf.plusDays(1).atStartOfDay();
        Map<Long, BigDecimal> qty = new HashMap<>();
        movementRepository.netQuantitiesBefore(companyId, before).forEach(r -> qty.put((Long) r[0], (BigDecimal) r[1]));
        Map<Long, BigDecimal> cost = new HashMap<>();
        movementRepository.lastAvgCostsBefore(companyId, before).forEach(r -> cost.put((Long) r[0], (BigDecimal) r[1]));
        List<EdefterEnvanterGenerator.StockLine> lines = new ArrayList<>();
        for (var p : productRepository.findByCompanyIdAndIsDeletedFalse(companyId)) {
            BigDecimal q = qty.getOrDefault(p.getId(), BigDecimal.ZERO);
            BigDecimal amount = q.multiply(cost.getOrDefault(p.getId(), BigDecimal.ZERO)).setScale(2, RoundingMode.HALF_UP);
            if (q.signum() <= 0 || amount.signum() <= 0) {
                continue;
            }
            String account = accountResolver.resolveOverride(companyId, "153", p.getId(), p.getCategoryId());
            lines.add(new EdefterEnvanterGenerator.StockLine(account == null ? "153" : account, p.getStockCode(), p.getProductName(),
                    q,
                    unitService.eInvoiceUnit(companyId, p.getUnit()), amount));
        }
        return lines;
    }

    /** İmzalı E + EB'yi resmî adlarıyla zip olarak döndürür. */
    @Transactional(readOnly = true)
    public byte[] exportSignedZip(Long companyId, LocalDate asOf) {
        String[] unsigned = generateUnsigned(companyId, asOf);
        String vkn = companyRepository.findById(companyId).map(c -> c.getTaxNumber()).orElse("");
        String eName = EdefterSchematron.officialName(vkn, asOf.getYear(), asOf.getMonthValue(), "E", 0);
        String ebName = EdefterSchematron.officialName(vkn, asOf.getYear(), asOf.getMonthValue(), "EB", 0);
        var unsignedErrors = schematron.validateUnsigned(EdefterSchematron.Kind.ENVANTER, eName, unsigned[0]);
        if (!unsignedErrors.isEmpty()) {
            throw EdefterException.conflict("XML_RULES_INVALID", "Envanter defteri GİB kurallarına uymuyor: " + first(unsignedErrors));
        }
        var key = signer.load(companyId);
        try {
            var signedDefter = EdefterXadesSigner.signDefter(unsigned[0], key.privateKey(), key.certificate());
            assertCompliant(EdefterSchematron.Kind.ENVANTER, eName, signedDefter.xml());
            String signedBerat = EdefterXadesSigner.signBerat(generator.generateBerat(signedDefter.xml(),
                    signedDefter.xml().getBytes(java.nio.charset.StandardCharsets.UTF_8).length), signedDefter.signatureValue(), key.privateKey(), key.certificate());
            assertCompliant(EdefterSchematron.Kind.ENVANTER_BERAT, ebName, signedBerat);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            try (ZipOutputStream zip = new ZipOutputStream(bos)) {
                put(zip, eName, signedDefter.xml());
                put(zip, ebName, signedBerat);
            }
            return bos.toByteArray();
        } catch (EdefterException e) {
            throw e;
        } catch (Exception e) {
            throw EdefterException.conflict("SIGNATURE_FAILED", "Envanter imzalanamadı: " + e.getMessage());
        }
    }

    private void assertCompliant(EdefterSchematron.Kind kind, String name, String signedXml) {
        var errors = officialSchema.validateEnvanter(signedXml);
        if (errors.isEmpty()) {
            errors = schematron.validate(kind, name, signedXml);
        }
        if (!errors.isEmpty()) {
            throw EdefterException.conflict("XML_RULES_INVALID", "İmzalı envanter dosyası GİB kurallarına uymuyor: " + name + " (" + first(errors) + ")");
        }
    }

    private static String first(java.util.List<String> errors) {
        return String.join("; ", errors.subList(0, Math.min(5, errors.size())));
    }

    private static void put(ZipOutputStream zip, String name, String xml) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(xml.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
