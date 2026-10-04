package com.serp.service;

import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §4 - E-Ticaret modülü rol şablonları. Rol şablonları şirkete modül AÇILDIĞINDA
 * ({@link CompanyEntitlementService#setModules}) oluşturulur; böylece vitrin satılmayan şirketlerde hiç rol oluşmaz.
 * Roller yalnızca yeni oluşturulduklarında izinlerle doldurulur: kurumun sonradan yaptığı ince ayarlar (Rol ve İzin
 * Yönetimi) modül kapatılıp açılsa da ezilmez.
 */
@Service
public class StorefrontRoleService {

    private record Template(String code, String name, String description, List<String> keyPatterns) {}

    /** İzin anahtarı desenleri: "STOREFRONT" modül düğümü + sayfa ve butonları ({@code LIKE}). */
    private static final List<Template> TEMPLATES = List.of(
            new Template("VITRIN_YONETICISI", "Vitrin Yöneticisi",
                    "E-Ticaret modülünün tüm ekran ve butonları: vitrin ayarları, ürün/içerik yayını, sipariş yönetimi.",
                    List.of("STOREFRONT", "STOREFRONT.%")),
            new Template("VITRIN_SIPARIS_OPERATORU", "Vitrin Sipariş Operatörü",
                    "Kanal siparişlerini izler; havale onayı, stok bekleyen ve hatalı siparişleri işler. Vitrin ayarlarını göremez.",
                    List.of("STOREFRONT", "STOREFRONT.ORDERS", "STOREFRONT.ORDERS.%")),
            new Template("VITRIN_ICERIK_EDITORU", "Vitrin İçerik Editörü",
                    "Vitrin ürünlerini, kategorileri ve içerik sayfalarını düzenler; sipariş ve ayarlara erişemez.",
                    List.of("STOREFRONT", "STOREFRONT.PRODUCTS", "STOREFRONT.PRODUCTS.%", "STOREFRONT.CONTENT", "STOREFRONT.CONTENT.%")));

    private final JdbcTemplate jdbc;

    public StorefrontRoleService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Şirkette eksik olan vitrin rollerini oluşturur (idempotent). Oluşturulan rol sayısını döner. */
    @Transactional
    public int ensureRoles(Long companyId) {
        int created = 0;
        for (Template t : TEMPLATES) {
            int inserted = jdbc.update("INSERT INTO roles (company_id, code, name, description, is_system) VALUES (?, ?, ?, ?, false) "
                    + "ON CONFLICT (company_id, code) DO NOTHING", companyId, t.code(), t.name(), t.description());
            if (inserted == 0) {
                continue; // zaten var: kurumun ince ayarını ezme
            }
            created++;
            List<Object> args = new ArrayList<>(List.of(companyId, t.code()));
            List<String> conditions = new ArrayList<>();
            for (String pattern : t.keyPatterns()) {
                conditions.add(pattern.contains("%") ? "p.\"key\" LIKE ?" : "p.\"key\" = ?");
                args.add(pattern);
            }
            jdbc.update("INSERT INTO role_permissions (role_id, permission_id) SELECT r.id, p.id FROM roles r, permissions p "
                    + "WHERE r.company_id = ? AND r.code = ? AND (" + String.join(" OR ", conditions) + ") ON CONFLICT DO NOTHING",
                    args.toArray());
        }
        return created;
    }
}
