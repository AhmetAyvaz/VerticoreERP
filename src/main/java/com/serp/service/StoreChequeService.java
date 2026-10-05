package com.serp.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.web.CheckNoteController;
import com.serp.web.dto.CheckNoteDto;
import java.time.LocalDate;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §5.2 - Faz S / S8e. Bayinin çek/senet ile vadeli ödemesi: bayi siparişte çek/senet bilgisini bildirir (sipariş "Ödeme Bekliyor"), kurum çalışanı
 * evrağı eline alınca siparişi onaylar; onay anında bildirim ERP'de ALINAN çek/senet olarak ({@link CheckNoteController#create}: mükerrer no, vade, kabul kaydı kuralları) cari adına
 * kaydedilir. Kayıt çalışanın oturumuyla yapılır; aynı sipariş için tekrar onay çift kayıt üretmez (idempotency anahtarı sipariş no).
 */
@Service
public class StoreChequeService {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final JdbcTemplate jdbc;
    private final CheckNoteController checkNotes;

    public StoreChequeService(JdbcTemplate jdbc, CheckNoteController checkNotes) {
        this.jdbc = jdbc;
        this.checkNotes = checkNotes;
    }

    /** CHEQUE_NOTE ödemeli siparişin bildirimini ERP çek/senedine çevirir; başka ödeme yönteminde bir şey yapmaz. */
    @Transactional
    public void registerIfCheque(Long companyId, Long channelOrderId) {
        Map<String, Object> o = jdbc.queryForMap("SELECT channel_order_no, payment_method, customer_id, grand_total, currency, payload FROM channel_orders WHERE id = ? AND company_id = ?", channelOrderId, companyId);
        if (!"CHEQUE_NOTE".equals(o.get("payment_method"))) {
            return;
        }
        JsonNode c;
        try {
            c = JSON.readTree((String) o.get("payload")).path("cheque");
        } catch (Exception e) {
            throw new BusinessRuleViolationException("Çek/senet bilgisi okunamadı.");
        }
        if (c.isMissingNode() || c.isNull()) {
            throw new BusinessRuleViolationException("Siparişte çek/senet bildirimi yok.");
        }
        CheckNoteDto dto = new CheckNoteDto();
        dto.setInstrumentType(c.path("type").asText());
        dto.setDirection("ALINAN");
        dto.setPartyType("CUSTOMER");
        dto.setPartyId(((Number) o.get("customer_id")).longValue());
        dto.setInstrumentNumber(c.path("number").asText());
        dto.setBankName(c.path("bankName").isNull() ? null : c.path("bankName").asText(null));
        dto.setDueDate(LocalDate.parse(c.path("dueDate").asText()));
        dto.setAmount((java.math.BigDecimal) o.get("grand_total"));
        dto.setCurrency((String) o.get("currency"));
        checkNotes.create(dto, "WEB-" + o.get("channel_order_no"));
    }
}
