package com.serp.service.edefter;

import com.helger.schematron.ISchematronResource;
import com.helger.schematron.sch.SchematronResourceSCH;
import com.helger.schematron.svrl.jaxb.SchematronOutputType;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.xml.transform.stream.StreamSource;
import org.springframework.stereotype.Component;

/**
 * GİB e-Defter Paketi'ndeki resmî Schematron kurallarını ({@code /edefter/sch}) uygular. Kurallar dosya adına da bakar
 * (VKN-DÖNEM-TÜR-PARÇA); bu yüzden doğrulamada resmî ad biçimi ({@link #officialName}) verilmelidir.
 */
@Component
public class EdefterSchematron {

    /** Belge türü → kural dosyası. */
    public enum Kind {
        YEVMIYE("edefter_yevmiye.sch"), KEBIR("edefter_kebir.sch"), BERAT("edefter_berat.sch"), RAPOR("edefter_rapor.sch"),
        ENVANTER("envanter_defter.sch"), ENVANTER_BERAT("envanter_berat.sch");

        private final String file;

        Kind(String file) {
            this.file = file;
        }
    }

    private final Map<Kind, ISchematronResource> rules = new ConcurrentHashMap<>();

    /** Resmî dosya adı: {VKN}-{YYYYMM}-{Y|K|YB|KB}-{parça 6 hane}.xml (tüm ayı kapsayan tek dosya = 000000). */
    public static String officialName(String vkn, int year, int month, String type, int part) {
        return String.format("%s-%d%02d-%s-%06d.xml", vkn, year, month, type, part);
    }

    /** İmzalanmamış dosya için: imzaya (ds:/xades:) ilişkin kurallar hariç tüm resmî kurallar. İmza sonrası tam {@link #validate} çalıştırılır. */
    public List<String> validateUnsigned(Kind kind, String fileName, String xml) {
        return validate(kind, fileName, xml).stream()
                .filter(m -> !m.contains("ds:") && !m.contains("xades:") && !m.toLowerCase(java.util.Locale.ROOT).contains("imza")).toList();
    }

    /** Kural ihlallerini Türkçe mesajlarıyla döndürür (boş liste = uygun). */
    public List<String> validate(Kind kind, String fileName, String xml) {
        ISchematronResource sch = rules.computeIfAbsent(kind, k -> SchematronResourceSCH.fromClassPath("edefter/sch/" + k.file));
        if (!sch.isValidSchematron()) {
            throw new IllegalStateException("Geçersiz Schematron: " + kind.file);
        }
        try {
            StreamSource source = new StreamSource(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)), "file:///" + fileName);
            SchematronOutputType svrl = sch.applySchematronValidationToSVRL(source);
            List<String> errors = new ArrayList<>();
            if (svrl != null) {
                for (var fa : com.helger.schematron.svrl.SVRLHelper.getAllFailedAssertions(svrl)) {
                    errors.add(fa.getText() == null ? fa.getTest() : fa.getText().trim());
                }
            }
            return errors;
        } catch (Exception e) {
            throw new IllegalStateException("Schematron uygulanamadı: " + e.getMessage(), e);
        }
    }
}
