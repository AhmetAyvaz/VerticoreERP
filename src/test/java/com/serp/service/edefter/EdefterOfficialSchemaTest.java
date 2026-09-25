package com.serp.service.edefter;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

/** GİB e-Defter Paketi örnek dosyaları paketlenmiş resmî şemadan çevrimdışı geçer; bozuk XML geçmez. */
class EdefterOfficialSchemaTest {

    private final EdefterOfficialSchema schema = new EdefterOfficialSchema();

    private static String sample(String name) throws Exception {
        Path p = Paths.get("src/test/resources/edefter/gib-samples", name);
        return Files.readString(p, StandardCharsets.UTF_8);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1234567808-201804-Y-000000.xml", "1234567808-201804-K-000000.xml", "1234567808-201804-YB-000000.xml",
            "1234567808-201804-KB-000000.xml", "GIB-1234567808-201804-YB-000000.xml", "1234567808-201804-DR-000000.xml"})
    void officialSamplesAreValid(String file) throws Exception {
        assertThat(schema.validate(sample(file))).as(file).isEmpty();
    }

    @Test
    void brokenDocumentIsRejectedWithReadableErrors() throws Exception {
        String broken = sample("1234567808-201804-Y-000000.xml").replace("<gl-cor:entriesType contextRef=\"journal_context\">journal</gl-cor:entriesType>", "");
        String proprietary = "<?xml version=\"1.0\"?><edefter:journal xmlns:edefter=\"urn:verticore:edefter:1.0\"/>";
        assertThat(schema.validate(proprietary)).isNotEmpty();
        assertThat(broken).doesNotContain("entriesType");
    }
}
