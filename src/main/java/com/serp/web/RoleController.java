package com.serp.web;

import com.serp.domain.user.PermissionNode;
import com.serp.domain.user.Role;
import com.serp.domain.user.RolePermission;
import com.serp.repository.PermissionNodeRepository;
import com.serp.repository.RolePermissionRepository;
import com.serp.repository.RoleRepository;
import com.serp.security.CurrentUser;
import com.serp.service.PermissionService;
import com.serp.web.dto.PermissionNodeDto;
import com.serp.web.dto.RoleDto;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
 * REFACTORING" bölüm 9.B - "Rol ve İzin Yönetimi (/roles)". CustomerGroupController.java
 * ile AYNI "protected setup screen" ilkesi - yalnızca Admin/Manager erişebilir.
 */
@RestController
public class RoleController {

    private final RoleRepository roleRepository;
    private final PermissionNodeRepository permissionNodeRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final PermissionService permissionService;

    public RoleController(
            RoleRepository roleRepository,
            PermissionNodeRepository permissionNodeRepository,
            RolePermissionRepository rolePermissionRepository,
            PermissionService permissionService) {
        this.roleRepository = roleRepository;
        this.permissionNodeRepository = permissionNodeRepository;
        this.rolePermissionRepository = rolePermissionRepository;
        this.permissionService = permissionService;
    }

    @GetMapping("/api/permissions")
    public List<PermissionNodeDto> listPermissions() {
        return permissionNodeRepository.findAllByOrderBySortOrderAsc().stream().map(this::toDto).toList();
    }

    /** bkz. GÖREV bölüm 9.B "UI Directives" - admin Rol Yönetimi ekranından canlı yeni izin
     * düğümü ekleyebilir (kod seviyesindeki tohumlanmış ağaç dışında). */
    @PostMapping("/api/permissions")
    public ResponseEntity<PermissionNodeDto> createPermission(@RequestBody PermissionNodeDto req) {
        permissionService.requireAdminOrManager(CurrentUser.get().role());
        if (req.getKey() == null || req.getKey().isBlank()) {
            throw new IllegalArgumentException("İzin anahtarı (key) boş olamaz");
        }
        if (permissionNodeRepository.findByKey(req.getKey()).isPresent()) {
            throw new IllegalStateException("Bu izin anahtarı zaten kullanılıyor: " + req.getKey());
        }
        PermissionNode node = new PermissionNode();
        node.setParentId(req.getParentId());
        node.setLevel(req.getLevel());
        node.setKey(req.getKey());
        node.setLabel(req.getLabel());
        node.setModule(req.getModule());
        node.setSortOrder(req.getSortOrder() == null ? 0 : req.getSortOrder());
        return ResponseEntity.status(201).body(toDto(permissionNodeRepository.save(node)));
    }

    @GetMapping("/api/roles")
    public List<RoleDto> list() {
        Long companyId = CurrentUser.get().companyId();
        return roleRepository.findByCompanyIdOrderByNameAsc(companyId).stream().map(this::toDto).toList();
    }

    @PostMapping("/api/roles")
    public ResponseEntity<RoleDto> create(@RequestBody RoleDto req) {
        permissionService.requireAdminOrManager(CurrentUser.get().role());
        Long companyId = CurrentUser.get().companyId();
        if (req.getCode() == null || req.getCode().isBlank() || req.getName() == null || req.getName().isBlank()) {
            throw new IllegalArgumentException("Rol kodu ve adı zorunludur");
        }
        Role role = new Role();
        role.setCompanyId(companyId);
        role.setCode(req.getCode().trim().toUpperCase().replace(' ', '_'));
        role.setName(req.getName());
        role.setDescription(req.getDescription());
        role.setIsSystem(false);
        role.setCreatedAt(LocalDateTime.now());
        return ResponseEntity.status(201).body(toDto(roleRepository.save(role)));
    }

    @PutMapping("/api/roles/{id}")
    public ResponseEntity<RoleDto> update(@PathVariable Long id, @RequestBody RoleDto req) {
        permissionService.requireAdminOrManager(CurrentUser.get().role());
        Long companyId = CurrentUser.get().companyId();
        return roleRepository
                .findByIdAndCompanyId(id, companyId)
                .map(role -> {
                    role.setName(req.getName());
                    role.setDescription(req.getDescription());
                    return ResponseEntity.ok(toDto(roleRepository.save(role)));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/api/roles/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        permissionService.requireAdminOrManager(CurrentUser.get().role());
        Long companyId = CurrentUser.get().companyId();
        return roleRepository
                .findByIdAndCompanyId(id, companyId)
                .map(role -> {
                    if (Boolean.TRUE.equals(role.getIsSystem())) {
                        throw new com.serp.service.BusinessRuleViolationException("Sistem rolleri (7 varsayılan rol) silinemez.");
                    }
                    rolePermissionRepository.deleteByRoleId(id);
                    roleRepository.delete(role);
                    return ResponseEntity.<Void>noContent().build();
                })
                .orElse(ResponseEntity.notFound().build());
    }

    /** GÖREV bölüm 9.B "Ağaç Yapılı İzin Matrisi" - bir rolün TÜM izin kümesini TEK istekte
     * değiştirir (checkbox ağacının "Kaydet" butonu). */
    @PutMapping("/api/roles/{id}/permissions")
    public ResponseEntity<RoleDto> setPermissions(@PathVariable Long id, @RequestBody Map<String, List<Long>> body) {
        permissionService.requireAdminOrManager(CurrentUser.get().role());
        Long companyId = CurrentUser.get().companyId();
        Role role = roleRepository.findByIdAndCompanyId(id, companyId).orElseThrow(() -> new IllegalArgumentException("Rol bulunamadı"));
        rolePermissionRepository.deleteByRoleId(id);
        List<Long> permissionIds = body.getOrDefault("permissionIds", List.of());
        for (Long permissionId : permissionIds) {
            RolePermission rp = new RolePermission();
            rp.setRoleId(id);
            rp.setPermissionId(permissionId);
            rolePermissionRepository.save(rp);
        }
        return ResponseEntity.ok(toDto(role));
    }

    private RoleDto toDto(Role role) {
        RoleDto dto = new RoleDto();
        dto.setId(role.getId());
        dto.setCode(role.getCode());
        dto.setName(role.getName());
        dto.setDescription(role.getDescription());
        dto.setIsSystem(role.getIsSystem());
        var permissionsById = permissionNodeRepository.findAll().stream()
                .collect(java.util.stream.Collectors.toMap(PermissionNode::getId, p -> p));
        dto.setPermissionKeys(
                rolePermissionRepository.findByRoleId(role.getId()).stream()
                        .map(RolePermission::getPermissionId)
                        .map(permissionsById::get)
                        .filter(java.util.Objects::nonNull)
                        .map(PermissionNode::getKey)
                        .toList());
        return dto;
    }

    private PermissionNodeDto toDto(PermissionNode node) {
        return new PermissionNodeDto(node.getId(), node.getParentId(), node.getLevel(), node.getKey(), node.getLabel(), node.getModule(), node.getSortOrder());
    }
}
