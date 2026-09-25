package com.serp.service.edefter;

import com.serp.repository.ChartOfAccountRepository;
import com.serp.repository.CompanyRepository;
import com.serp.repository.JournalEntryLineRepository;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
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

    public EdefterInventoryService(CompanyRepository companyRepository, ChartOfAccountRepository chartOfAccountRepository,
            JournalEntryLineRepository lineRepository, EdefterEnvanterGenerator generator, LocalPkcs12SignerProvider signer,
            EdefterOfficialSchema officialSchema, EdefterSchematron schematron) {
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
        String defter = generator.generateDefter(ctx, asOf, balances);
        return new String[] {defter, generator.generateBerat(defter, defter.getBytes(java.nio.charset.StandardCharsets.UTF_8).length)};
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
