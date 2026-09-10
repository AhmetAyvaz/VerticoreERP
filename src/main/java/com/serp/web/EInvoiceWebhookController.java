package com.serp.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.domain.common.EfaturaStatus;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteState;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.sales.Invoice;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.DeliveryNoteService;
import com.serp.service.PurchaseInvoiceService;
import com.serp.service.SalesInvoiceService;
import com.serp.service.einvoice.EInvoiceWebhookSecurityService;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. kullanıcının "MASTER PROMPT: E-DÖNÜŞÜM (E-FATURA &amp; E-İRSALİYE) MİMARİSİ VE
 * ENTEGRASYON REFACTORING" bölüm 4 - entegratörün kendi kararını (Onaylandı/Reddedildi/Kısmi
 * Onaylandı) ASENKRON olarak BİZE PUSH ettiği uç noktalar. {@link
 * com.serp.security.SecurityConfig}'te {@code permitAll} - JWT GEREKMEZ (çağıran bizim bir
 * kullanıcımız değil, harici entegratör sistemidir); kimlik doğrulama tamamen {@link
 * EInvoiceWebhookSecurityService} (X-Signature/Bearer + {@code E_INTEGRATION_WEBHOOK_SECRET})
 * ile yapılır. Belge, gövdedeki UUID'den (efaturaUuid/ettn) bulunur - hangi şirkete ait olduğu
 * BU KAYITTAN çözülüp imza o şirketin gizli anahtarıyla doğrulanır (klasik çok-kiracılı webhook
 * deseni: önce belge bulunur, sonra imza doğrulanır).
 *
 * <p><b>Idempotency (bölüm 4 - "Mükerrer gelen webhook çağrılarında aynı UUID ikinci kez
 * işlenmemeli, 200 OK dönülüp işlem atlanmalıdır"):</b> ayrı bir "işlendi" log tablosu
 * EKLENMEDİ - belgenin KENDİ durumu zaten doğal bir idempotency anahtarıdır (yalnızca PENDING/
 * ONAYLANDI+gönderilmiş durumdaki belgeler işlenir; belge zaten CONFIRMED/REJECTED/
 * GIB_ONAYLANDI/vb. ise webhook sessizce {@code ALREADY_PROCESSED} ile 200 döner) - iki kaynağın
 * (bir DB sütunu + ayrı bir log tablosu) senkron kalması riskini taşıyan bir tasarımdan
 * kaçınıldı.
 */
@RestController
@RequestMapping("/api/v1")
public class EInvoiceWebhookController {

    private static final Logger log = LoggerFactory.getLogger(EInvoiceWebhookController.class);

    private final InvoiceRepository invoiceRepository;
    private final PurchaseInvoiceRepository purchaseInvoiceRepository;
    private final DeliveryNoteRepository deliveryNoteRepository;
    private final SalesInvoiceService salesInvoiceService;
    private final PurchaseInvoiceService purchaseInvoiceService;
    private final DeliveryNoteService deliveryNoteService;
    private final EInvoiceWebhookSecurityService webhookSecurityService;
    private final ObjectMapper objectMapper;
    private final com.serp.repository.CompanyRepository companyRepository;
    private final com.serp.service.einvoice.inbound.InboundEDocumentService inboundEDocumentService;

    public EInvoiceWebhookController(
            InvoiceRepository invoiceRepository,
            PurchaseInvoiceRepository purchaseInvoiceRepository,
            DeliveryNoteRepository deliveryNoteRepository,
            SalesInvoiceService salesInvoiceService,
            PurchaseInvoiceService purchaseInvoiceService,
            DeliveryNoteService deliveryNoteService,
            EInvoiceWebhookSecurityService webhookSecurityService,
            ObjectMapper objectMapper,
            com.serp.repository.CompanyRepository companyRepository,
            com.serp.service.einvoice.inbound.InboundEDocumentService inboundEDocumentService) {
        this.invoiceRepository = invoiceRepository;
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.deliveryNoteRepository = deliveryNoteRepository;
        this.salesInvoiceService = salesInvoiceService;
        this.purchaseInvoiceService = purchaseInvoiceService;
        this.deliveryNoteService = deliveryNoteService;
        this.webhookSecurityService = webhookSecurityService;
        this.objectMapper = objectMapper;
        this.companyRepository = companyRepository;
        this.inboundEDocumentService = inboundEDocumentService;
    }

    /**
     * bkz. PROGRESS madde 156 - entegratör BİZE yeni bir gelen belge (e-Fatura / e-Arşiv /
     * e-İrsaliye) düştüğünü PUSH eder. Gövde: {@code {"uuid":"...", "kind":"INVOICE"|"DESPATCH",
     * "receiverVkn":"..."}}. Şirket alıcı VKN'den çözülür (tek şirketli kurulumda tek şirket).
     * İmza doğrulandıktan sonra belge entegratörden çekilip staging'e yazılır (idempotent).
     */
    @PostMapping("/edocument/inbound")
    public Map<String, Object> inboundEDocument(
            @RequestBody String rawBody,
            @RequestHeader(name = "X-Signature", required = false) String signature,
            @RequestHeader(name = "Authorization", required = false) String authorization) {
        JsonNode node = parse(rawBody);
        String uuid = text(node, "uuid");
        String kindRaw = text(node, "kind");
        String receiverVkn = text(node, "receiverVkn");
        if (uuid == null) {
            throw new BusinessRuleViolationException("Webhook gövdesinde 'uuid' zorunludur.");
        }
        com.serp.domain.edocument.InboundEDocumentKind kind =
                "DESPATCH".equalsIgnoreCase(kindRaw) || "IRSALIYE".equalsIgnoreCase(kindRaw)
                        ? com.serp.domain.edocument.InboundEDocumentKind.DESPATCH
                        : com.serp.domain.edocument.InboundEDocumentKind.INVOICE;

        Long companyId = resolveCompanyId(receiverVkn);
        webhookSecurityService.verify(companyId, rawBody, signature, authorization);

        var doc = inboundEDocumentService.stageByUuid(companyId, kind, uuid);
        return Map.of("result", "OK", "id", doc.getId(), "status", doc.getStatus().name());
    }

    private Long resolveCompanyId(String receiverVkn) {
        var companies = companyRepository.findAll();
        if (companies.size() == 1) {
            return companies.get(0).getId();
        }
        if (receiverVkn != null && !receiverVkn.isBlank()) {
            return companies.stream()
                    .filter(c -> receiverVkn.replaceAll("\\D", "").equals(
                            c.getTaxNumber() == null ? "" : c.getTaxNumber().replaceAll("\\D", "")))
                    .findFirst()
                    .map(com.serp.domain.company.Company::getId)
                    .orElseThrow(() -> new IllegalArgumentException(
                            "receiverVkn ile eşleşen şirket bulunamadı: " + receiverVkn));
        }
        throw new IllegalArgumentException("Çok şirketli kurulumda 'receiverVkn' zorunludur.");
    }

    /** bkz. sınıf yorumu - beklenen gövde: {@code {"uuid": "...", "status": "ACCEPTED"|
     * "REJECTED", "message": "..."}}; hem Satış hem Alış Faturası UUID'lerinde arar (ikisi de
     * aynı efatura_uuid alanını kullanır). */
    @PostMapping("/efatura/webhook")
    public Map<String, Object> efaturaWebhook(
            @RequestBody String rawBody,
            @RequestHeader(name = "X-Signature", required = false) String signature,
            @RequestHeader(name = "Authorization", required = false) String authorization) {
        JsonNode node = parse(rawBody);
        String uuid = text(node, "uuid");
        String status = text(node, "status");
        if (uuid == null || status == null) {
            throw new BusinessRuleViolationException("Webhook gövdesinde 'uuid' ve 'status' alanları zorunludur.");
        }
        status = status.toUpperCase(java.util.Locale.ROOT);

        Invoice invoice = invoiceRepository.findByEfaturaUuid(uuid).orElse(null);
        if (invoice != null) {
            webhookSecurityService.verify(invoice.getCompanyId(), rawBody, signature, authorization);
            if (invoice.getEfaturaStatus() != EfaturaStatus.PENDING) {
                log.info("e-Fatura webhook: uuid={} zaten işlenmiş (efaturaStatus={}), atlanıyor.", uuid, invoice.getEfaturaStatus());
                return Map.of("result", "ALREADY_PROCESSED");
            }
            applyInvoiceStatus(invoice.getId(), status, true);
            return Map.of("result", "OK");
        }

        PurchaseInvoice purchaseInvoice = purchaseInvoiceRepository.findByEfaturaUuid(uuid).orElse(null);
        if (purchaseInvoice != null) {
            webhookSecurityService.verify(purchaseInvoice.getCompanyId(), rawBody, signature, authorization);
            if (purchaseInvoice.getEfaturaStatus() != EfaturaStatus.PENDING) {
                log.info(
                        "e-Fatura webhook: uuid={} zaten işlenmiş (efaturaStatus={}), atlanıyor.", uuid, purchaseInvoice.getEfaturaStatus());
                return Map.of("result", "ALREADY_PROCESSED");
            }
            applyInvoiceStatus(purchaseInvoice.getId(), status, false);
            return Map.of("result", "OK");
        }

        throw new IllegalArgumentException("uuid ile eşleşen fatura bulunamadı: " + uuid);
    }

    private void applyInvoiceStatus(Long id, String status, boolean sales) {
        // bkz. bulunan gerçek uyumsuzluk - kullanıcının kendi test entegratör paneli
        // "ACCEPTED" yerine "APPROVED" gönderiyordu; gerçek entegratörler arasında da bu iki
        // sözcük birbirinin yerine kullanılabiliyor, ikisi de kabul edilir.
        switch (status) {
            case "ACCEPTED", "APPROVED" -> {
                if (sales) {
                    salesInvoiceService.confirmEfatura(id, null);
                } else {
                    purchaseInvoiceService.confirmEfatura(id, null, null);
                }
            }
            case "REJECTED" -> {
                if (sales) {
                    salesInvoiceService.rejectEfatura(id, null);
                } else {
                    purchaseInvoiceService.rejectEfatura(id, null);
                }
            }
            default -> throw new BusinessRuleViolationException("Bilinmeyen webhook durumu: " + status);
        }
    }

    /** bkz. sınıf yorumu - beklenen gövde: {@code {"uuid": "...", "status": "ACCEPTED"|
     * "PARTIAL"|"REJECTED", "message": "..."}}. */
    @PostMapping("/eirsaliye/webhook")
    public Map<String, Object> eirsaliyeWebhook(
            @RequestBody String rawBody,
            @RequestHeader(name = "X-Signature", required = false) String signature,
            @RequestHeader(name = "Authorization", required = false) String authorization) {
        JsonNode node = parse(rawBody);
        String uuid = text(node, "uuid");
        String status = text(node, "status");
        if (uuid == null || status == null) {
            throw new BusinessRuleViolationException("Webhook gövdesinde 'uuid' ve 'status' alanları zorunludur.");
        }
        status = status.toUpperCase(java.util.Locale.ROOT);

        DeliveryNote deliveryNote =
                deliveryNoteRepository.findByEttn(uuid).orElseThrow(() -> new IllegalArgumentException("uuid ile eşleşen irsaliye bulunamadı: " + uuid));
        webhookSecurityService.verify(deliveryNote.getCompanyId(), rawBody, signature, authorization);
        if (deliveryNote.getState() != DeliveryNoteState.ONAYLANDI || deliveryNote.getIntegratorSentAt() == null) {
            log.info("e-İrsaliye webhook: uuid={} zaten işlenmiş (state={}), atlanıyor.", uuid, deliveryNote.getState());
            return Map.of("result", "ALREADY_PROCESSED");
        }
        deliveryNoteService.receiveWebhookStatus(deliveryNote.getId(), status);
        return Map.of("result", "OK");
    }

    private JsonNode parse(String rawBody) {
        try {
            return objectMapper.readTree(rawBody);
        } catch (Exception e) {
            throw new BusinessRuleViolationException("Webhook gövdesi geçerli JSON değil.");
        }
    }

    private static String text(JsonNode node, String field) {
        return node != null && node.hasNonNull(field) ? node.get(field).asText() : null;
    }
}
