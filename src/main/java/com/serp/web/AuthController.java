package com.serp.web;

import com.serp.domain.user.User;
import com.serp.repository.UserRepository;
import com.serp.security.InvalidCredentialsException;
import com.serp.security.JwtService;
import com.serp.web.dto.LoginRequest;
import com.serp.web.dto.LoginResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** bkz. serp-spec.md SS2A (Spring Security + OAuth2/JWT) ve SS15 ek gorev 12. */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthController(UserRepository userRepository, PasswordEncoder passwordEncoder, JwtService jwtService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @PostMapping("/login")
    public LoginResponse login(@RequestBody LoginRequest request) {
        User user = userRepository
                .findByUsername(request.getUsername())
                .filter(u -> Boolean.TRUE.equals(u.getIsActive()))
                .orElseThrow(() -> new InvalidCredentialsException("Kullanici adi veya parola hatali"));

        if (user.getPasswordHash() == null || !passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw new InvalidCredentialsException("Kullanici adi veya parola hatali");
        }

        String token = jwtService.generateToken(user);
        return new LoginResponse(token, user.getId(), user.getCompanyId(), user.getUsername(), user.getRole().name());
    }
}
