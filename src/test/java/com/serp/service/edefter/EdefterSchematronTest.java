package com.serp.service.edefter;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.jupiter.api.Test;

/** GİB'in resmî Schematron kuralları paketlenmiş örnek dosyalarda hata vermez; bozulan içerik yakalanır. */
class EdefterSchematronTest {

    private final EdefterSchematron schematron = new EdefterSchematron();

    private static String sample(String name) throws Exception {
        return Files.readString(Paths.get("src/test/resources/edefter/gib-samples", name), StandardCharsets.UTF_8);
    }

    @Test
    void officialJournalSamplePasses() throws Exception {
        String name = "1234567808-201804-Y-000000.xml";
        assertThat(schematron.validate(EdefterSchematron.Kind.YEVMIYE, name, sample(name))).isEmpty();
    }

    @Test
    void officialLedgerSamplePasses() throws Exception {
        String name = "1234567808-201804-K-000000.xml";
        // GİB örnek K dosyasında "Kurum Unvanı" metni satır sonuyla bölünmüş (kendi kuralını bozuyor); boşluk düzeltilip denenir.
        String xml = sample(name).replaceAll(">Kurum\\s+Unvan", ">Kurum Unvan");
        assertThat(schematron.validate(EdefterSchematron.Kind.KEBIR, name, xml)).isEmpty();
    }

    @Test
    void brokenJournalIsReported() throws Exception {
        String name = "1234567808-201804-Y-000000.xml";
        // toplam borç ≠ alacak olacak şekilde ilk madde tutarını bozar
        String broken = sample(name).replaceFirst("unitRef=\"try\">925</gl-cor:amount>", "unitRef=\"try\">926</gl-cor:amount>");
        assertThat(schematron.validate(EdefterSchematron.Kind.YEVMIYE, name, broken)).isNotEmpty();
    }
}
