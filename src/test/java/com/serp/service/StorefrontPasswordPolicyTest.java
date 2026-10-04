package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** bkz. Faz S / S3a - vitrin parola politikası: uzunluk, yaygın parola, kimlik içermeme, k-anonymity sızıntı denetimi (yerel sahte sunucu). */
class StorefrontPasswordPolicyTest {

    private HttpServer server;

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    private final StorefrontPasswordPolicy offline = new StorefrontPasswordPolicy("");

    @Test
    void rejectsShortLongCommonRepeatedAndSequentialPasswords_butHasNoCompositionRules() {
        assertThat(offline.violation("kisa1")).contains("en az 8");
        assertThat(offline.violation("a".repeat(73))).contains("en fazla 72");
        assertThat(offline.violation("ş".repeat(37))).contains("en fazla 72"); // 74 bayt
        assertThat(offline.violation("Password123")).contains("yaygın"); // büyük/küçük harf farkı korumayı aşmaz
        assertThat(offline.violation("Password-4455")).isNull(); // listede yalnız tam eşleşme engellenir
        assertThat(offline.violation("PASSWORD")).contains("yaygın");
        assertThat(offline.violation("Galatasaray")).contains("yaygın");
        assertThat(offline.violation("aaaaaaaaaa")).contains("yaygın");
        assertThat(offline.violation("abababababab")).contains("yaygın");
        assertThat(offline.violation("abcdefghij")).contains("yaygın");
        assertThat(offline.violation("987654321")).contains("yaygın");
        // bileşim kuralı yok: yalnız küçük harfli ama uzun/benzersiz parola geçerlidir
        assertThat(offline.violation("mavi kedi sabah yuruyor")).isNull();
    }

    @Test
    void rejectsPasswordsContainingTheEmailLocalPartOrName() {
        assertThat(offline.violation("ahmet.tunahan2026", "ahmet.tunahan@ornek.com", null)).contains("e-posta");
        assertThat(offline.violation("Zeynep!Kaya-1", null, "Zeynep Kaya")).isNull(); // ad içinde boşluk: yerel kısım yok
        assertThat(offline.violation("Kuzey-Yildizi-77", "kuzey@ornek.com", null)).contains("e-posta");
        assertThat(offline.violation("Kuzey-Yildizi-77", "ali@ornek.com", null)).isNull(); // 4 karakterden kısa yerel kısım yok sayılır
    }

    @Test
    void breachCheck_usesOnlyTheFirstFiveHashCharacters_andRejectsKnownBreaches() throws Exception {
        String password = "tamamen-ozgun-bir-parola-77";
        String sha1 = HexFormat.of().withUpperCase().formatHex(MessageDigest.getInstance("SHA-1").digest(password.getBytes(StandardCharsets.UTF_8)));
        AtomicReference<String> requested = new AtomicReference<>();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/range/", ex -> {
            requested.set(ex.getRequestURI().getPath() + "|" + ex.getRequestHeaders().getFirst("Add-Padding"));
            byte[] out = ("0018A45C4D1DEF81644B54AB7F969B88D65:0\r\n" + sha1.substring(5) + ":42\r\nFFFFF45C4D1DEF81644B54AB7F969B88D65:3\r\n")
                    .getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, out.length);
            ex.getResponseBody().write(out);
            ex.close();
        });
        server.start();
        StorefrontPasswordPolicy online = new StorefrontPasswordPolicy("http://127.0.0.1:" + server.getAddress().getPort() + "/range/");

        assertThat(online.violation(password)).contains("sızıntı");
        assertThat(requested.get()).isEqualTo("/range/" + sha1.substring(0, 5) + "|true");
        assertThat(requested.get()).doesNotContain(password).doesNotContain(sha1.substring(5));
        assertThat(online.violation("baska-tamamen-ozgun-parola-88")).isNull(); // listede yok
    }

    @Test
    void breachCheck_failsOpenWhenTheServiceIsUnreachable() {
        StorefrontPasswordPolicy unreachable = new StorefrontPasswordPolicy("http://127.0.0.1:1/range/");
        assertThat(unreachable.violation("tamamen-ozgun-bir-parola-77")).isNull();
    }
}
