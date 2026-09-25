package com.serp.service;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import javax.sql.DataSource;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Zamanlanmış işlerin (@Scheduled) çoklu sunucuda aynı anda çalışmasını engeller: iş başlamadan önce PostgreSQL
 * advisory lock alınır (bloklamadan); alınamazsa iş bu sunucuda ATLANIR. Kilit, işi tutan ayrılmış bağlantıya bağlıdır;
 * sunucu ölürse bağlantı kapanır ve kilit kendiliğinden düşer. (PgBouncer transaction modu arkasında kullanılmamalıdır.) */
@Aspect
@Component
public class SchedulerLockAspect {

    private static final Logger log = LoggerFactory.getLogger(SchedulerLockAspect.class);

    private final DataSource dataSource;

    public SchedulerLockAspect(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Around("@annotation(org.springframework.scheduling.annotation.Scheduled)")
    public Object lockAround(ProceedingJoinPoint joinPoint) throws Throwable {
        String name = joinPoint.getSignature().getDeclaringTypeName() + "." + joinPoint.getSignature().getName();
        long key = name.hashCode();
        try (Connection connection = dataSource.getConnection()) {
            if (!tryLock(connection, key)) {
                log.info("Zamanlanmış iş başka sunucuda çalışıyor, atlandı: {}", name);
                return null;
            }
            try {
                return joinPoint.proceed();
            } finally {
                unlock(connection, key);
            }
        }
    }

    private static boolean tryLock(Connection connection, long key) throws java.sql.SQLException {
        try (PreparedStatement ps = connection.prepareStatement("select pg_try_advisory_lock(?)")) {
            ps.setLong(1, key);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getBoolean(1);
            }
        }
    }

    private static void unlock(Connection connection, long key) {
        try (PreparedStatement ps = connection.prepareStatement("select pg_advisory_unlock(?)")) {
            ps.setLong(1, key);
            ps.execute();
        } catch (java.sql.SQLException e) {
            log.warn("Advisory lock bırakılamadı (bağlantı kapanınca düşer): {}", e.getMessage());
        }
    }
}
