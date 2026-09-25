package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import javax.sql.DataSource;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.Signature;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.mockito.Mockito;

@SpringBootTest
class SchedulerLockAspectTest {

    @Autowired
    DataSource dataSource;

    @Autowired
    SchedulerLockAspect aspect;

    private ProceedingJoinPoint jp(Object result, boolean[] ran) throws Throwable {
        ProceedingJoinPoint jp = Mockito.mock(ProceedingJoinPoint.class);
        Signature sig = Mockito.mock(Signature.class);
        Mockito.when(sig.getDeclaringTypeName()).thenReturn("test.Job");
        Mockito.when(sig.getName()).thenReturn("run");
        Mockito.when(jp.getSignature()).thenReturn(sig);
        Mockito.when(jp.proceed()).thenAnswer(i -> { ran[0] = true; return result; });
        return jp;
    }

    @Test
    void runsWhenFreeAndSkipsWhenHeldElsewhere() throws Throwable {
        boolean[] ran = {false};
        assertThat(aspect.lockAround(jp("ok", ran))).isEqualTo("ok");
        assertThat(ran[0]).isTrue();

        long key = "test.Job.run".hashCode();
        try (Connection other = dataSource.getConnection();
             PreparedStatement ps = other.prepareStatement("select pg_advisory_lock(?)")) {
            ps.setLong(1, key);
            ps.execute();
            boolean[] ran2 = {false};
            assertThat(aspect.lockAround(jp("x", ran2))).isNull();
            assertThat(ran2[0]).isFalse();
            try (PreparedStatement un = other.prepareStatement("select pg_advisory_unlock(?)")) {
                un.setLong(1, key);
                try (ResultSet rs = un.executeQuery()) { rs.next(); }
            }
        }
        boolean[] ran3 = {false};
        aspect.lockAround(jp("y", ran3));
        assertThat(ran3[0]).isTrue();
    }
}
