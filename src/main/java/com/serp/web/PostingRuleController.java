package com.serp.web;

import com.serp.domain.accounting.PostingRule;
import com.serp.domain.accounting.PostingRuleLine;
import com.serp.repository.PostingRuleRepository;
import com.serp.security.CurrentUser;
import com.serp.web.dto.PostingRuleDto;
import com.serp.web.dto.PostingRuleLineDto;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. serp-spec.md SS5.3 (Otomatik Yevmiye Entegrasyon Kurallari Sayfasi).
 * Faz 1'de salt-okunur: kurallar V2 migration ile seed edilir (bkz. SS9.3
 * ornek kurallari); dinamik JSON kosul editoru gelecek bir fazin kapsamidir.
 */
@RestController
@RequestMapping("/api/accounting/posting-rules")
public class PostingRuleController {

    private final PostingRuleRepository postingRuleRepository;

    public PostingRuleController(PostingRuleRepository postingRuleRepository) {
        this.postingRuleRepository = postingRuleRepository;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<PostingRuleDto> list() {
        Long companyId = CurrentUser.get().companyId();
        return postingRuleRepository.findAll().stream()
                .filter(r -> companyId.equals(r.getCompanyId()))
                .map(this::toDto)
                .toList();
    }

    private PostingRuleDto toDto(PostingRule rule) {
        PostingRuleDto dto = new PostingRuleDto();
        dto.setId(rule.getId());
        dto.setEventType(rule.getEventType() == null ? null : rule.getEventType().name());
        dto.setConditionJson(rule.getConditionJson());
        dto.setPriority(rule.getPriority());
        dto.setIsActive(rule.getIsActive());
        dto.setLines(rule.getLines().stream().map(this::toLineDto).toList());
        return dto;
    }

    private PostingRuleLineDto toLineDto(PostingRuleLine line) {
        PostingRuleLineDto dto = new PostingRuleLineDto();
        dto.setAccountCode(line.getAccountCode());
        dto.setSide(line.getSide() == null ? null : line.getSide().name());
        dto.setAmountBasis(line.getAmountBasis() == null ? null : line.getAmountBasis().name());
        dto.setLineOrder(line.getLineOrder());
        return dto;
    }
}
