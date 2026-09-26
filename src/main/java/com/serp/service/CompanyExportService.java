package com.serp.service;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Şirket verisinin tamamını (şirket kimliği taşıyan tablolar + bunlara bağlı satır tabloları) tablo başına CSV olarak ZIP'ler.
 * Parola/sır/token/kimlik bilgisi sütunları ve kullanıcı/oturum/entegrasyon tabloları dışarıda bırakılır (sızıntı önleme).
 */
@Service
public class CompanyExportService {

    private static final List<String> EXCLUDED_TABLES = List.of("users", "user_sessions", "integration_configs", "flyway_schema_history");
    private static final Pattern SENSITIVE_COLUMN = Pattern.compile("(?i).*(password|secret|token|credential|api_?key|totp|hash|salt).*");

    private final JdbcTemplate jdbc;

    public CompanyExportService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** tablo → şirket satırlarını seçen WHERE koşulu (company_id'li tablolar doğrudan; satır tabloları tek üst tablo yoluyla). */
    Map<String, String> scope() {
        Map<String, String> scope = new LinkedHashMap<>();
        for (String t : jdbc.queryForList("SELECT table_name FROM information_schema.columns WHERE table_schema = 'public' "
                + "AND column_name = 'company_id' ORDER BY table_name", String.class)) {
            if (!EXCLUDED_TABLES.contains(t) && !t.equals("companies")) {
                scope.put(t, "company_id = ?");
            }
        }
        scope.put("companies", "id = ?");
        List<Map<String, Object>> fks = jdbc.queryForList(
                "SELECT c.conrelid::regclass::text AS child, a.attname AS child_col, c.confrelid::regclass::text AS parent, af.attname AS parent_col "
                        + "FROM pg_constraint c JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = c.conkey[1] "
                        + "JOIN pg_attribute af ON af.attrelid = c.confrelid AND af.attnum = c.confkey[1] "
                        + "WHERE c.contype = 'f' AND array_length(c.conkey, 1) = 1 AND c.connamespace = 'public'::regnamespace");
        boolean grew = true;
        while (grew) {
            grew = false;
            for (Map<String, Object> fk : fks) {
                String child = (String) fk.get("child");
                String parent = (String) fk.get("parent");
                if (!scope.containsKey(child) && scope.containsKey(parent) && !EXCLUDED_TABLES.contains(child)
                        && !parent.equals("companies")) {
                    scope.put(child, fk.get("child_col") + " IN (SELECT " + fk.get("parent_col") + " FROM " + parent + " WHERE " + scope.get(parent) + ")");
                    grew = true;
                }
            }
        }
        return scope;
    }

    /** Sıkıştırılmış CSV dosyalarını çıktı akışına yazar; tablo başına satır sayısını döner. */
    public Map<String, Long> export(Long companyId, OutputStream out) throws IOException {
        Map<String, Long> counts = new LinkedHashMap<>();
        try (ZipOutputStream zip = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
            for (Map.Entry<String, String> e : scope().entrySet()) {
                String table = e.getKey();
                List<String> cols = jdbc.queryForList("SELECT column_name FROM information_schema.columns WHERE table_schema = 'public' "
                        + "AND table_name = ? ORDER BY ordinal_position", String.class, table)
                        .stream().filter(c -> !SENSITIVE_COLUMN.matcher(c).matches()).toList();
                if (cols.isEmpty()) {
                    continue;
                }
                // Koşuldaki '?' sayısı kadar şirket kimliği bağlanır (iç içe alt sorgular aynı parametreyi tekrar eder).
                String where = e.getValue();
                int params = (int) where.chars().filter(ch -> ch == '?').count();
                Object[] args = new Object[params];
                java.util.Arrays.fill(args, companyId);
                long[] rows = {0};
                zip.putNextEntry(new ZipEntry(table + ".csv"));
                StringBuilder header = new StringBuilder(String.join(",", cols)).append('\n');
                zip.write(header.toString().getBytes(StandardCharsets.UTF_8));
                jdbc.query("SELECT " + String.join(", ", cols.stream().map(c -> "\"" + c + "\"").toList()) + " FROM " + table + " WHERE " + where,
                        (org.springframework.jdbc.core.RowCallbackHandler) (ResultSet rs) -> {
                            try {
                                StringBuilder line = new StringBuilder();
                                ResultSetMetaData md = rs.getMetaData();
                                for (int i = 1; i <= md.getColumnCount(); i++) {
                                    if (i > 1) {
                                        line.append(',');
                                    }
                                    line.append(csv(rs.getObject(i)));
                                }
                                line.append('\n');
                                zip.write(line.toString().getBytes(StandardCharsets.UTF_8));
                                rows[0]++;
                            } catch (IOException io) {
                                throw new IllegalStateException(io);
                            }
                        }, args);
                zip.closeEntry();
                counts.put(table, rows[0]);
            }
            zip.putNextEntry(new ZipEntry("OKUBENI.txt"));
            List<String> readme = new ArrayList<>();
            readme.add("VertiCore şirket veri dışa aktarımı. Her dosya bir tablonun CSV (UTF-8) dökümüdür.");
            readme.add("Parola, sır, token ve kimlik bilgisi sütunları ile kullanıcı/oturum/entegrasyon tabloları güvenlik için dışarıda bırakılmıştır.");
            counts.forEach((t, n) -> readme.add(t + ": " + n + " satır"));
            zip.write(String.join("\n", readme).getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return counts;
    }

    private static String csv(Object v) {
        if (v == null) {
            return "";
        }
        String s = v.toString();
        // CSV enjeksiyonu (=, +, -, @ ile başlayan hücreler Excel'de formül olur) için başa tek tırnak eklenir.
        if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0 && !(v instanceof Number)) {
            s = "'" + s;
        }
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }
}
