package com.serp.security.rbac;

import java.sql.Connection;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Uygulama açılışında {@link PermissionCatalog}'u {@code permissions} tablosuna senkronlar (yeni ekran/buton
 * eklendiğinde Rol ve İzin Yönetimi ağacına kendiliğinden düşer). Idempotent.
 */
@Component
public class PermissionCatalogSync implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(PermissionCatalogSync.class);

    private final DataSource dataSource;

    public PermissionCatalogSync(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        try (Connection c = dataSource.getConnection()) {
            boolean auto = c.getAutoCommit();
            c.setAutoCommit(false);
            try {
                int size = PermissionCatalogWriter.upsert(c).size();
                c.commit();
                log.info("İzin kataloğu senkronlandı ({} düğüm)", size);
            } catch (Exception e) {
                c.rollback();
                throw e;
            } finally {
                c.setAutoCommit(auto);
            }
        }
    }
}
