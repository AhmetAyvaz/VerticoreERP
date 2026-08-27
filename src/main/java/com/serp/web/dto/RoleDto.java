package com.serp.web.dto;

import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class RoleDto {
    private Long id;
    private String code;
    private String name;
    private String description;
    private Boolean isSystem;
    /** bkz. RoleController - bu role atanmış izin düğümlerinin `key` listesi (frontend'in
     * "Canlı Yetki Özet Paneli" hesaplaması ve Rol Yönetimi ağaç görünümü BUNU kullanır). */
    private List<String> permissionKeys;
}
