package com.serp.engine.dynamic.component;

import com.serp.domain.accounting.AccountRole;
import com.serp.domain.accounting.AmountBasis;
import com.serp.domain.accounting.PostingSide;
import com.serp.engine.PostingContext;
import com.serp.engine.ResolvedPostingLine;
import com.serp.engine.amount.AmountBasisResolver;
import com.serp.service.AccountRoleService;
import java.util.List;

/**
 * Muhasebe Hesap Tanımları - kodda sabit yazılı hesabın yerini alır: hesap kodu şirketin "Muhasebe Hesap
 * Tanımları" ekranındaki {@link AccountRole} atamasından çözülür. Rol tanımsızsa {@link AccountRoleService#require}
 * belge onayını engelleyen anlaşılır bir hata fırlatır (varsayılan YOK).
 */
public final class RoleAccountComponent extends AbstractAmountGatedComponent {

    private final AccountRole role;
    private final PostingSide side;
    private final AccountRoleService accountRoleService;

    public RoleAccountComponent(
            AccountRole role, PostingSide side, AmountBasis basis, AmountBasisResolver amountBasisResolver,
            AccountRoleService accountRoleService) {
        super(basis, amountBasisResolver);
        this.role = role;
        this.side = side;
        this.accountRoleService = accountRoleService;
    }

    @Override
    public List<ResolvedPostingLine> contribute(PostingContext context) {
        String accountCode = accountRoleService.require(context.getCompanyId(), role);
        return List.of(new ResolvedPostingLine(accountCode, side, amountBasisResolver.resolve(basis, context)));
    }
}
