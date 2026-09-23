package com.serp.security.rbac;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;

/**
 * {@link PermissionCatalog}'u {@code permissions} tablosuna yazar (ekler/günceller, ağaç bağlarını kurar). Hem V238
 * Flyway Java migration'ı hem de uygulama açılışı ({@code PermissionCatalogSync}) aynı kodu kullanır - katalog
 * tek kaynaktır, eskiden olduğu gibi frontend'in admin girişinde yüklemesine bağlı değildir. Katalogda OLMAYAN
 * düğümleri silmez (silme yalnızca bilinçli bir migration ile yapılır).
 */
public final class PermissionCatalogWriter {

    private PermissionCatalogWriter() {}

    /** @return anahtar → id (tüm katalog düğümleri) */
    public static Map<String, Long> upsert(Connection c) throws SQLException {
        Map<String, Long> ids = new HashMap<>();
        try (PreparedStatement sel = c.prepareStatement("SELECT id, \"key\" FROM permissions");
                ResultSet rs = sel.executeQuery()) {
            while (rs.next()) {
                ids.put(rs.getString(2), rs.getLong(1));
            }
        }
        try (PreparedStatement ins = c.prepareStatement(
                        "INSERT INTO permissions (\"key\", label, module, level, sort_order) VALUES (?, ?, ?, ?, ?) "
                                + "RETURNING id");
                PreparedStatement upd = c.prepareStatement(
                        "UPDATE permissions SET label = ?, module = ?, level = ?, sort_order = ? WHERE id = ?")) {
            for (PermissionCatalog.Node n : PermissionCatalog.nodes()) {
                Long id = ids.get(n.key());
                if (id == null) {
                    ins.setString(1, n.key());
                    ins.setString(2, n.label());
                    ins.setString(3, n.module());
                    ins.setString(4, n.level());
                    ins.setInt(5, n.sortOrder());
                    try (ResultSet rs = ins.executeQuery()) {
                        rs.next();
                        ids.put(n.key(), rs.getLong(1));
                    }
                } else {
                    upd.setString(1, n.label());
                    upd.setString(2, n.module());
                    upd.setString(3, n.level());
                    upd.setInt(4, n.sortOrder());
                    upd.setLong(5, id);
                    upd.addBatch();
                }
            }
            upd.executeBatch();
        }
        try (PreparedStatement par = c.prepareStatement("UPDATE permissions SET parent_id = ? WHERE id = ?")) {
            for (PermissionCatalog.Node n : PermissionCatalog.nodes()) {
                if (n.parentKey() == null) {
                    par.setNull(1, java.sql.Types.BIGINT);
                } else {
                    par.setLong(1, ids.get(n.parentKey()));
                }
                par.setLong(2, ids.get(n.key()));
                par.addBatch();
            }
            par.executeBatch();
        }
        return ids;
    }
}
