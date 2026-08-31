package com.serp.audit;

import java.util.List;
import java.util.Map;
import org.hibernate.boot.Metadata;
import org.hibernate.boot.spi.BootstrapContext;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.EventType;
import org.hibernate.integrator.spi.Integrator;
import org.hibernate.jpa.boot.spi.IntegratorProvider;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.springframework.boot.autoconfigure.orm.jpa.HibernatePropertiesCustomizer;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 115 (Denetim İzi) - {@link HibernateAuditListener}'i Hibernate'in
 * {@code POST_INSERT}/{@code POST_UPDATE}/{@code POST_DELETE} olay kayıt defterine ekler
 * (Spring Boot'un {@link HibernatePropertiesCustomizer} + {@link IntegratorProvider} yolu).
 */
@Component
public class HibernateAuditConfig implements HibernatePropertiesCustomizer {

    private final HibernateAuditListener auditListener;

    public HibernateAuditConfig(HibernateAuditListener auditListener) {
        this.auditListener = auditListener;
    }

    @Override
    public void customize(Map<String, Object> hibernateProperties) {
        hibernateProperties.put(
                "hibernate.integrator_provider",
                (IntegratorProvider) () -> List.of(new AuditIntegrator(auditListener)));
    }

    private record AuditIntegrator(HibernateAuditListener listener) implements Integrator {
        @Override
        public void integrate(Metadata metadata, BootstrapContext bootstrapContext, SessionFactoryImplementor sessionFactory) {
            EventListenerRegistry registry = sessionFactory.getServiceRegistry().getService(EventListenerRegistry.class);
            registry.appendListeners(EventType.POST_INSERT, listener);
            registry.appendListeners(EventType.POST_UPDATE, listener);
            registry.appendListeners(EventType.POST_DELETE, listener);
        }

        @Override
        public void disintegrate(SessionFactoryImplementor sessionFactory, org.hibernate.service.spi.SessionFactoryServiceRegistry serviceRegistry) {
            // no-op
        }
    }
}
