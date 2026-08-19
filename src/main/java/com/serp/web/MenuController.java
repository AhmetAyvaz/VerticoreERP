package com.serp.web;

import com.serp.service.MenuService;
import com.serp.web.dto.MenuItemDto;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. serp-spec.md ilke #9 ve SS15 madde 5: parametre-tabanli menu
 * gorunurlugu. Web ve Mobil ayni uc noktayi okuyup hangi route'larin aktif
 * oldugunu belirler.
 */
@RestController
public class MenuController {

    private final MenuService menuService;

    public MenuController(MenuService menuService) {
        this.menuService = menuService;
    }

    @GetMapping("/api/config/menu")
    public List<MenuItemDto> getMenu(@RequestParam(name = "companyId", defaultValue = "1") Long companyId) {
        return menuService.getMenu(companyId);
    }
}
