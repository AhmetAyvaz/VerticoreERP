package com.serp.web;

import com.serp.domain.order.OfferStatus;
import com.serp.security.CurrentUser;
import com.serp.service.EmailService;
import com.serp.service.SalesOfferService;
import com.serp.service.SalesOfferToOrderService;
import com.serp.web.dto.BulkMergeRequest;
import com.serp.web.dto.OfferDto;
import com.serp.web.dto.OrderDto;
import com.serp.web.mapper.OfferOrderMapper;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** bkz. PROGRESS madde 116 bölüm 4/26 - Satış Teklifi REST API (`/api/sales/offers`). */
@RestController
@RequestMapping("/api/sales/offers")
public class SalesOfferController {

    private final SalesOfferService offerService;
    private final SalesOfferToOrderService offerToOrderService;
    private final OfferOrderMapper mapper;
    private final EmailService emailService;

    public SalesOfferController(
            SalesOfferService offerService,
            SalesOfferToOrderService offerToOrderService,
            OfferOrderMapper mapper,
            EmailService emailService) {
        this.offerService = offerService;
        this.offerToOrderService = offerToOrderService;
        this.mapper = mapper;
        this.emailService = emailService;
    }

    @GetMapping
    @Transactional
    public List<OfferDto> list() {
        Long companyId = CurrentUser.get().companyId();
        offerService.markExpiredOffers(companyId);
        return offerService.list(companyId).stream().map(mapper::toDto).toList();
    }

    @GetMapping("/{id}")
    @Transactional(readOnly = true)
    public OfferDto get(@PathVariable Long id) {
        return mapper.toDto(offerService.get(CurrentUser.get().companyId(), id));
    }

    @PostMapping
    @Transactional
    public ResponseEntity<OfferDto> create(@RequestBody OfferDto req) {
        var u = CurrentUser.get();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(mapper.toDto(offerService.create(u.companyId(), u.userId(), mapper.toSalesOffer(req))));
    }

    @PutMapping("/{id}")
    @Transactional
    public OfferDto update(@PathVariable Long id, @RequestBody OfferDto req) {
        return mapper.toDto(offerService.update(CurrentUser.get().companyId(), id, mapper.toSalesOffer(req)));
    }

    @PostMapping("/{id}/send")
    @Transactional
    public OfferDto send(@PathVariable Long id) {
        return mapper.toDto(offerService.transition(CurrentUser.get().companyId(), id, OfferStatus.SENT));
    }

    @PostMapping("/{id}/accept")
    @Transactional
    public OfferDto accept(@PathVariable Long id) {
        return mapper.toDto(offerService.transition(CurrentUser.get().companyId(), id, OfferStatus.ACCEPTED));
    }

    @PostMapping("/{id}/reject")
    @Transactional
    public OfferDto reject(@PathVariable Long id) {
        return mapper.toDto(offerService.transition(CurrentUser.get().companyId(), id, OfferStatus.REJECTED));
    }

    @PostMapping("/{id}/cancel")
    @Transactional
    public OfferDto cancel(@PathVariable Long id) {
        return mapper.toDto(offerService.transition(CurrentUser.get().companyId(), id, OfferStatus.CANCELLED));
    }

    @PostMapping("/{id}/convert-to-order")
    @Transactional
    public ResponseEntity<OrderDto> convertToOrder(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        var u = CurrentUser.get();
        Long warehouseId = body != null && body.get("warehouseId") != null
                ? Long.valueOf(body.get("warehouseId").toString())
                : null;
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(mapper.toDto(offerToOrderService.convert(u.companyId(), u.userId(), id, warehouseId)));
    }

    /** bkz. PROGRESS madde 123 bölüm 2 - Teklif Listesi "Toplu İşlemler > Tek Siparişte Birleştir". */
    @PostMapping("/bulk/merge-to-order")
    @Transactional
    public ResponseEntity<OrderDto> bulkMergeToOrder(@RequestBody BulkMergeRequest req) {
        var u = CurrentUser.get();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(mapper.toDto(offerToOrderService.convertMany(u.companyId(), u.userId(), req.getIds(), req.getWarehouseId())));
    }

    @DeleteMapping("/{id}")
    @Transactional
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        offerService.softDelete(CurrentUser.get().companyId(), id);
        return ResponseEntity.noContent().build();
    }

    /**
     * bkz. PROGRESS madde 119 bölüm 6 - Teklifi müşteriye e-posta ile gönderir. PDF, istemcide
     * (OfferOfficialTemplate + html2canvas/jsPDF) üretilir ve base64 olarak buraya gelir; ek
     * olarak {@link EmailService} ile iletilir. SMTP ayarlanmadıysa 400 döner.
     */
    @PostMapping("/{id}/send-email")
    @Transactional(readOnly = true)
    public Map<String, Object> sendEmail(@PathVariable Long id, @RequestBody Map<String, String> body) {
        Long companyId = CurrentUser.get().companyId();
        OfferDto offer = mapper.toDto(offerService.get(companyId, id));
        String to = body.getOrDefault("to", "").trim();
        if (to.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Alıcı e-posta adresi zorunludur.");
        }
        String subject = body.getOrDefault("subject", "").isBlank()
                ? (offer.getOfferNumber() + " - Fiyat Teklifi")
                : body.get("subject");
        String message = body.getOrDefault("message", "");
        String bodyHtml = "<div style=\"font-family:Arial,sans-serif;font-size:14px;color:#0f172a\">"
                + message.replace("\n", "<br>")
                + "</div>";
        byte[] pdf = null;
        String pdfBase64 = body.get("pdfBase64");
        if (pdfBase64 != null && !pdfBase64.isBlank()) {
            try {
                pdf = Base64.getDecoder().decode(pdfBase64);
            } catch (IllegalArgumentException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Geçersiz PDF verisi.");
            }
        }
        String fileName = body.getOrDefault("fileName", offer.getOfferNumber() + ".pdf");
        // bkz. PROGRESS madde 125 bölüm 3 - gönderim email_logs'a "OFFER_ORDER" olarak kaydedilir.
        EmailService.SendResult result = emailService.send(
                companyId, to, subject, bodyHtml, pdf, fileName, "application/pdf", "OFFER_ORDER", offer.getOfferNumber());
        if (!result.success()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    result.errorMessage() == null ? "E-posta gönderilemedi." : result.errorMessage());
        }
        return Map.of("success", true, "to", to);
    }
}
