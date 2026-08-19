package com.serp.web;

import com.serp.domain.common.Direction;
import com.serp.domain.common.PartyType;
import com.serp.domain.returns.CreditNote;
import com.serp.domain.returns.CreditNoteItem;
import com.serp.repository.CreditNoteRepository;
import com.serp.security.CurrentUser;
import com.serp.service.DocumentNumberingService;
import com.serp.service.PricingCalculator;
import com.serp.service.PricingCalculator.LineTotals;
import com.serp.service.ReturnService;
import com.serp.web.dto.CreditNoteDto;
import com.serp.web.dto.CreditNoteItemDto;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** bkz. serp-spec.md SS1.13 (Satis Iadesi) ve SS2.8 (Satin Alma Iadesi), SS15 madde 4d. */
@RestController
@RequestMapping("/api/returns")
public class ReturnController {

    private final CreditNoteRepository creditNoteRepository;
    private final ReturnService returnService;
    private final DocumentNumberingService documentNumberingService;

    public ReturnController(
            CreditNoteRepository creditNoteRepository, ReturnService returnService, DocumentNumberingService documentNumberingService) {
        this.creditNoteRepository = creditNoteRepository;
        this.returnService = returnService;
        this.documentNumberingService = documentNumberingService;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<CreditNoteDto> list(@RequestParam(required = false) String direction) {
        Long companyId = CurrentUser.get().companyId();
        return creditNoteRepository.findAll().stream()
                .filter(cn -> companyId.equals(cn.getCompanyId()) && !Boolean.TRUE.equals(cn.getIsDeleted()))
                .filter(cn -> direction == null || cn.getDirection().name().equals(direction))
                .map(this::toDto)
                .toList();
    }

    @GetMapping("/{id}")
    @Transactional(readOnly = true)
    public ResponseEntity<CreditNoteDto> get(@PathVariable Long id) {
        return creditNoteRepository.findById(id).map(cn -> ResponseEntity.ok(toDto(cn))).orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    public CreditNoteDto create(@RequestBody CreditNoteDto request) {
        Long companyId = CurrentUser.get().companyId();
        Direction direction = Direction.valueOf(request.getDirection());
        CreditNote creditNote = new CreditNote();
        creditNote.setCompanyId(companyId);
        creditNote.setDirection(direction);
        creditNote.setOriginalInvoiceId(request.getOriginalInvoiceId());
        creditNote.setCreditNoteNumber(
                request.getCreditNoteNumber() != null
                        ? request.getCreditNoteNumber()
                        : documentNumberingService.next("IADE", java.time.LocalDate.now().getYear(), creditNoteRepository.count() + 1));
        creditNote.setPartyType(PartyType.valueOf(request.getPartyType()));
        creditNote.setPartyId(request.getPartyId());
        creditNote.setWarehouseId(request.getWarehouseId());
        creditNote.setCreditNoteDate(request.getCreditNoteDate());
        creditNote.setReason(request.getReason());
        creditNote.setCreatedAt(LocalDateTime.now());

        BigDecimal net = BigDecimal.ZERO;
        BigDecimal vat = BigDecimal.ZERO;
        for (CreditNoteItemDto itemDto : request.getItems()) {
            LineTotals totals = PricingCalculator.computeLine(
                    itemDto.getQuantity(), itemDto.getUnitPrice(), null, null, itemDto.getVatRate());
            CreditNoteItem item = new CreditNoteItem();
            item.setProductId(itemDto.getProductId());
            item.setQuantity(itemDto.getQuantity());
            item.setUnitPrice(itemDto.getUnitPrice());
            item.setVatRate(itemDto.getVatRate());
            item.setLineTotal(totals.grand());
            item.setCreditNote(creditNote);
            creditNote.getItems().add(item);
            net = net.add(totals.net());
            vat = vat.add(totals.vat());
        }
        creditNote.setNetTotal(net);
        creditNote.setVatTotal(vat);
        creditNote.setGrandTotal(net.add(vat));

        return toDto(creditNoteRepository.save(creditNote));
    }

    @PostMapping("/{id}/approve")
    public ResponseEntity<CreditNoteDto> approve(@PathVariable Long id) {
        CreditNote approved = returnService.approve(id, CurrentUser.get().userId());
        return ResponseEntity.ok(toDto(approved));
    }

    private CreditNoteDto toDto(CreditNote creditNote) {
        CreditNoteDto dto = new CreditNoteDto();
        dto.setId(creditNote.getId());
        dto.setCompanyId(creditNote.getCompanyId());
        dto.setDirection(creditNote.getDirection().name());
        dto.setOriginalInvoiceId(creditNote.getOriginalInvoiceId());
        dto.setCreditNoteNumber(creditNote.getCreditNoteNumber());
        dto.setPartyType(creditNote.getPartyType().name());
        dto.setPartyId(creditNote.getPartyId());
        dto.setWarehouseId(creditNote.getWarehouseId());
        dto.setCreditNoteDate(creditNote.getCreditNoteDate());
        dto.setReason(creditNote.getReason());
        dto.setStatus(creditNote.getStatus().name());
        dto.setNetTotal(creditNote.getNetTotal());
        dto.setVatTotal(creditNote.getVatTotal());
        dto.setGrandTotal(creditNote.getGrandTotal());
        List<CreditNoteItemDto> items = new ArrayList<>();
        for (CreditNoteItem item : creditNote.getItems()) {
            CreditNoteItemDto itemDto = new CreditNoteItemDto();
            itemDto.setProductId(item.getProductId());
            itemDto.setQuantity(item.getQuantity());
            itemDto.setUnitPrice(item.getUnitPrice());
            itemDto.setVatRate(item.getVatRate());
            itemDto.setLineTotal(item.getLineTotal());
            items.add(itemDto);
        }
        dto.setItems(items);
        return dto;
    }
}
