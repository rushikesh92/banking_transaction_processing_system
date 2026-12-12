package com.rushikesh.banking.security;

import com.rushikesh.banking.api.dto.ErrorResponse;
import com.rushikesh.banking.domain.AppUser;
import com.rushikesh.banking.logging.LogContext;
import com.rushikesh.banking.repository.AppUserRepository;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final Logger log = LoggerFactory.getLogger(AuthController.class);

    private final AppUserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthController(AppUserRepository users, PasswordEncoder passwordEncoder, JwtService jwtService) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@Valid @RequestBody LoginRequest request) {
        AppUser user = users.findByUsername(request.username()).orElse(null);
        if (user == null || !user.enabled() || !passwordEncoder.matches(request.password(), user.passwordHash())) {
            try (LogContext ignored = LogContext.empty().authz()) {
                log.warn("Login failed for user {}", request.username());
            }
            return ResponseEntity.status(401).body(new ErrorResponse("UNAUTHENTICATED", null));
        }
        JwtService.IssuedToken token = jwtService.issue(user);
        return ResponseEntity.ok(new LoginResponse(token.value(), "Bearer", token.expiresInSeconds()));
    }
}
