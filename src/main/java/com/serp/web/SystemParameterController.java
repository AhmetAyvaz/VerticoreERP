package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.SystemParameterService;
import com.serp.web.dto.CreateSystemParameterRequest;
import com.serp.web.dto.SystemParameterDto;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Kurulum ekranlarinin (SS4, SS10.3) parametreleri okuyup duzenlemesi icin
 * genel amacli uc nokta. Route'lar sabit kod tarafinda tanimlanir; bu
 * controller yalnizca system_parameters tablosunu module bazli listeler ve
 * tekil deger guncellemesi yapar (bkz. SS15 ek gorev 16).
 *
 * <p>CRUD mantığının TEK gerçek kaynağı {@link SystemParameterService} - platform panelinden
 * (bkz. kullanıcı direktifi: "Sistem" modülü şirket tarafından kaldırılır, Kontrol Paneli dahil
 * tüm ayarlar platformdan yönetilir - bkz. {@code PlatformAdminController#companyParameters})
 * de AYNI servis çağrılır, kod tekrar edilmez. Şirket tarafı sırları HER ZAMAN maskeler
 * ({@code revealSecrets=false}) - platform paneli KASITLI olarak farklı davranır.
 */
@RestController
@RequestMapping("/api/settings/parameters")
public class SystemParameterController {

    private final SystemParameterService systemParameterService;

    public SystemParameterController(SystemParameterService systemParameterService) {
        this.systemParameterService = systemParameterService;
    }

    @GetMapping
    public List<SystemParameterDto> listByModule(@RequestParam String module) {
        return systemParameterService.listByModule(CurrentUser.get().companyId(), module, false);
    }

    /** bkz. "SİSTEM KONTROL PANELİ" master promptu bölüm 3.A "Sekme Yapısı" - yeni tek sayfalı
     * kontrol paneli 6 modülü de AYNI ekranda gösterdiğinden, sekme değiştirirken tekrar
     * tekrar `GET ?module=X` çağırmak yerine TÜM şirketin parametreleri TEK istekte yüklenir
     * (client-side sekme filtrelemesi) - hem daha az round-trip hem sekmeler arası geçişte
     * yeniden-yükleme titremesi (flicker) olmaz. */
    @GetMapping("/all")
    public List<SystemParameterDto> listAll() {
        return systemParameterService.listAll(CurrentUser.get().companyId(), false);
    }

    @PostMapping
    public ResponseEntity<SystemParameterDto> create(
            @RequestParam(required = false) String module, @RequestBody CreateSystemParameterRequest req) {
        var saved = systemParameterService.create(CurrentUser.get().companyId(), req, CurrentUser.get().userId(), false);
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @PutMapping("/{paramKey}")
    public ResponseEntity<SystemParameterDto> update(@PathVariable String paramKey, @RequestBody Map<String, String> body) {
        String incoming = body.getOrDefault("value", "");
        var saved = systemParameterService.update(CurrentUser.get().companyId(), paramKey, incoming, CurrentUser.get().userId(), false);
        return ResponseEntity.ok(saved);
    }
}
