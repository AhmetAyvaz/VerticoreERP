package com.serp.web;

import com.serp.domain.user.User;
import com.serp.domain.user.UserRole;
import com.serp.repository.UserRepository;
import com.serp.security.CurrentUser;
import com.serp.web.dto.UserDto;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * Kullanici olusturma/listeleme (bkz. serp-spec.md SS11, SS15 ek gorev 12).
 * companyId istekten degil, kimlik dogrulanmis cagiranin kendi sirketinden
 * alinir - boylece bir sirketin kullanicisi baska bir sirkete kullanici
 * ekleyemez/goremez.
 */
@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public UserController(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<UserDto> list() {
        Long companyId = CurrentUser.get().companyId();
        return userRepository.findAll().stream()
                .filter(u -> companyId.equals(u.getCompanyId()))
                .map(this::toDto)
                .toList();
    }

    @PostMapping
    public UserDto create(@RequestBody UserDto request) {
        User user = new User();
        user.setCompanyId(CurrentUser.get().companyId());
        user.setUsername(request.getUsername());
        user.setFullName(request.getFullName());
        user.setRole(UserRole.valueOf(request.getRole()));
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        user.setIsActive(true);
        user.setCreatedAt(LocalDateTime.now());
        return toDto(userRepository.save(user));
    }

    @PatchMapping("/{id}/deactivate")
    public ResponseEntity<UserDto> deactivate(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        return userRepository
                .findById(id)
                .filter(u -> companyId.equals(u.getCompanyId()))
                .map(user -> {
                    user.setIsActive(false);
                    return ResponseEntity.ok(toDto(userRepository.save(user)));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    private UserDto toDto(User user) {
        UserDto dto = new UserDto();
        dto.setId(user.getId());
        dto.setCompanyId(user.getCompanyId());
        dto.setUsername(user.getUsername());
        dto.setFullName(user.getFullName());
        dto.setRole(user.getRole().name());
        dto.setIsActive(user.getIsActive());
        return dto;
    }
}
