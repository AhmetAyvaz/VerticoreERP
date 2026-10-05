package com.serp.service;

import com.serp.domain.user.User;
import com.serp.domain.user.UserRole;
import com.serp.repository.UserRepository;
import com.serp.security.AuthenticatedPrincipal;
import java.util.List;
import java.util.function.Supplier;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * bkz. Faz S / S5b - vitrin müşterisi bir ERP kullanıcısı değildir; ama sipariş/cari üretimi ERP kurallarından (CurrentUser isteyen servisler) geçmelidir.
 * İş, şirketin ilk ADMIN kullanıcısı adına ve YALNIZ bu çağrı süresince çalışır (önceki kimlik geri konur). Denetim izinde işlem bu kullanıcıya görünür;
 * gerçek sahibi kanal siparişindeki hesap kimliğidir.
 */
@Service
public class StoreSystemActor {

    private final UserRepository users;

    public StoreSystemActor(UserRepository users) {
        this.users = users;
    }

    public Long userId(Long companyId) {
        return systemUser(companyId).getId();
    }

    public <T> T run(Long companyId, Supplier<T> work) {
        User u = systemUser(companyId);
        Authentication previous = SecurityContextHolder.getContext().getAuthentication();
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(u.getId(), companyId, u.getUsername(), u.getRole(), 0L), "store-system", List.of()));
        try {
            return work.get();
        } finally {
            SecurityContextHolder.getContext().setAuthentication(previous);
        }
    }

    private User systemUser(Long companyId) {
        return users.findFirstByCompanyIdAndRoleOrderByIdAsc(companyId, UserRole.ADMIN)
                .orElseThrow(() -> new BusinessRuleViolationException("Şirkette sipariş üretimi için yönetici kullanıcı bulunamadı."));
    }
}
