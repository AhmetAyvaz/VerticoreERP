package com.serp.service;

import org.springframework.stereotype.Service;

/**
 * bkz. docs/ui-patterns.md SS2 (Parametrik Silme Kurali). Bagli hareketi
 * olan bir kaydin silinmesi, ilgili modulun Kurulum ekranindaki bir
 * Enum parametresine (BLOCK/WARN_AND_ALLOW/ALLOW) gore kontrol edilir.
 * Musteri/Tedarikci/Urun controller'lari tarafindan ortak kullanilir.
 */
@Service
public class DeletePolicyService {

    private final SystemParameterService systemParameterService;

    public DeletePolicyService(SystemParameterService systemParameterService) {
        this.systemParameterService = systemParameterService;
    }

    /**
     * @param hasRelatedRecords kayda bagli hareket/bakiye var mi
     * @param force kullanici WARN_AND_ALLOW onayini verdi mi (?force=true)
     * @throws DeleteBlockedException BLOCK politikasinda bagli kayit varsa
     * @throws DeleteNeedsConfirmationException WARN_AND_ALLOW politikasinda bagli kayit var ve force=false ise
     */
    public void checkDeletable(Long companyId, String paramKey, boolean hasRelatedRecords, boolean force) {
        if (!hasRelatedRecords) {
            return;
        }
        String policy = systemParameterService.getString(companyId, paramKey, "WARN_AND_ALLOW");
        if ("ALLOW".equals(policy)) {
            return;
        }
        if ("BLOCK".equals(policy)) {
            throw new DeleteBlockedException("Bu kayıt ile ilişkili hareketler/bakiye olduğu için silinemez. Yasal saklama (VUK/TTK) nedeniyle silmek yerine kaydı pasife alın.");
        }
        // WARN_AND_ALLOW
        if (!force) {
            throw new DeleteNeedsConfirmationException("Bu kayıt ile iliskili hareketler var. Yine de silmek istiyor musunuz?");
        }
    }
}
