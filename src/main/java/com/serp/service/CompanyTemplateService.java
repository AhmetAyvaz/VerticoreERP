package com.serp.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.domain.parameter.SystemParameter;
import com.serp.domain.parameter.catalog.ParameterCatalog;
import com.serp.repository.SystemParameterRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Sürümlü sektör şablonları: paket + parametre seti. Kurulumda uygulanır; şablondan sapma platformda görünür. */
@Service
public class CompanyTemplateService {

    public record TemplateInfo(String code, String name, String description, String planCode, int version,
            Map<String, String> parameters) {}

    public record DriftEntry(String key, String templateValue, String currentValue) {}

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final JdbcTemplate jdbc;
    private final SystemParameterRepository parameterRepository;
    private final CompanyEntitlementService entitlementService;

    public CompanyTemplateService(JdbcTemplate jdbc, SystemParameterRepository parameterRepository,
            CompanyEntitlementService entitlementService) {
        this.jdbc = jdbc;
        this.parameterRepository = parameterRepository;
        this.entitlementService = entitlementService;
    }

    public List<TemplateInfo> templates() {
        return jdbc.query("SELECT code, name, description, plan_code, version, parameters FROM company_templates ORDER BY sort_order",
                (rs, i) -> new TemplateInfo(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getInt(5), parse(rs.getString(6))));
    }

    public TemplateInfo template(String code) {
        return templates().stream().filter(t -> t.code().equals(code)).findFirst()
                .orElseThrow(() -> new BusinessRuleViolationException("Bilinmeyen şablon: " + code));
    }

    /** Şablonun paketini ve parametrelerini şirkete yazar; uygulanan şablon/sürüm şirkette saklanır. */
    @Transactional
    public void apply(Long companyId, String templateCode, Long actorId) {
        TemplateInfo t = template(templateCode);
        if (t.planCode() != null) {
            entitlementService.applyPlan(companyId, t.planCode(), actorId);
        }
        t.parameters().forEach((key, value) -> upsert(companyId, key, value));
        jdbc.update("UPDATE companies SET template_code = ?, template_version = ? WHERE id = ?", t.code(), t.version(), companyId);
    }

    /** Şablon değeri ile şirketin güncel değeri farklı olan parametreler. */
    public List<DriftEntry> drift(Long companyId) {
        String code = jdbc.query("SELECT template_code FROM companies WHERE id = ?", rs -> rs.next() ? rs.getString(1) : null, companyId);
        if (code == null) {
            return List.of();
        }
        return template(code).parameters().entrySet().stream()
                .map(e -> new DriftEntry(e.getKey(), e.getValue(),
                        parameterRepository.findByCompanyIdAndParamKey(companyId, e.getKey()).map(SystemParameter::getParamValue).orElse(null)))
                .filter(d -> !d.templateValue().equals(d.currentValue()))
                .toList();
    }

    private void upsert(Long companyId, String paramKey, String paramValue) {
        var def = ParameterCatalog.byKey(paramKey)
                .orElseThrow(() -> new IllegalStateException("Şablon anahtarı katalogda yok: " + paramKey));
        SystemParameter p = parameterRepository.findByCompanyIdAndParamKey(companyId, paramKey).orElseGet(() -> {
            SystemParameter c = new SystemParameter();
            c.setCompanyId(companyId);
            c.setParamKey(paramKey);
            c.setDataType(def.dataType());
            c.setModule(def.module().name());
            c.setDisplayTitle(def.displayTitle());
            c.setDescription(def.description());
            c.setEnumOptions(def.enumOptions());
            c.setUnitLabel(def.unitLabel());
            c.setIsActiveLogic(def.bound());
            return c;
        });
        p.setParamValue(paramValue);
        p.setUpdatedAt(LocalDateTime.now());
        parameterRepository.save(p);
    }

    private static Map<String, String> parse(String json) {
        try {
            return MAPPER.readValue(json, new TypeReference<>() {});
        } catch (Exception e) {
            throw new IllegalStateException("Şablon parametreleri okunamadı", e);
        }
    }
}
