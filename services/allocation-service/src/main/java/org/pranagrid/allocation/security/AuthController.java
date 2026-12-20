package org.pranagrid.allocation.security;

import jakarta.validation.Valid;
import org.pranagrid.allocation.common.ApiResponse;
import org.pranagrid.allocation.common.DomainExceptions;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthController(AppUserRepository userRepository,
                          PasswordEncoder passwordEncoder,
                          JwtService jwtService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<AuthDtos.LoginResponse>> login(
            @Valid @RequestBody AuthDtos.LoginRequest request) {
        AppUser user = userRepository.findByEmailIgnoreCase(request.email().trim())
                .filter(AppUser::isActive)
                .orElseThrow(() -> new BadCredentialsException("Invalid credentials"));

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new BadCredentialsException("Invalid credentials");
        }

        AuthUser authUser = new AuthUser(user.getId(), user.getEmail(), user.getRole(), user.getHospitalId());
        String token = jwtService.issueToken(authUser);
        var resp = new AuthDtos.LoginResponse(
                token,
                "Bearer",
                jwtService.getExpiryMinutes() * 60,
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getRole(),
                user.getHospitalId()
        );
        return ResponseEntity.ok(ApiResponse.ok(resp));
    }

    @PostMapping("/users")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<AuthDtos.UserResponse>> registerUser(
            @Valid @RequestBody AuthDtos.RegisterUserRequest request) {
        if (userRepository.existsByEmailIgnoreCase(request.email().trim())) {
            throw new DomainExceptions.ConflictException("Email already registered");
        }
        AppUser user = new AppUser(
                UUID.randomUUID(),
                request.email().trim().toLowerCase(),
                request.fullName().trim(),
                passwordEncoder.encode(request.password()),
                request.role(),
                request.hospitalId(),
                true,
                Instant.now()
        );
        AppUser saved = userRepository.save(user);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(new AuthDtos.UserResponse(
                        saved.getId(), saved.getEmail(), saved.getFullName(),
                        saved.getRole(), saved.getHospitalId(), saved.isActive())));
    }

    @GetMapping("/me")
    public ResponseEntity<ApiResponse<AuthUser>> me(@AuthenticationPrincipal AuthUser user) {
        return ResponseEntity.ok(ApiResponse.ok(user));
    }
}
