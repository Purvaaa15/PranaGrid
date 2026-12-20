package org.pranagrid.allocation.config;

import org.pranagrid.allocation.security.AppUser;
import org.pranagrid.allocation.security.AppUserRepository;
import org.pranagrid.allocation.security.Role;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

/**
 * Seeds local development RBAC users strictly from environment variables (no hardcoded passwords).
 * Automatically disabled unless pranagrid.security.seed-dev-users=true.
 */
@Component
public class SeedDataRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SeedDataRunner.class);

    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final boolean enabled;
    private final String env;
    private final String adminPassword;
    private final String coordinatorPassword;
    private final String surgeonPassword;
    private final String auditorPassword;

    public SeedDataRunner(
            AppUserRepository userRepository,
            PasswordEncoder passwordEncoder,
            @Value("${pranagrid.security.seed-dev-users:false}") boolean enabled,
            @Value("${pranagrid.env:development}") String env,
            @Value("${pranagrid.security.dev-admin-password:}") String adminPassword,
            @Value("${pranagrid.security.dev-coordinator-password:}") String coordinatorPassword,
            @Value("${pranagrid.security.dev-surgeon-password:}") String surgeonPassword,
            @Value("${pranagrid.security.dev-auditor-password:}") String auditorPassword) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.enabled = enabled;
        this.env = env;
        this.adminPassword = adminPassword;
        this.coordinatorPassword = coordinatorPassword;
        this.surgeonPassword = surgeonPassword;
        this.auditorPassword = auditorPassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled || !"development".equalsIgnoreCase(env)) {
            return;
        }
        seedIfConfigured("admin@pranagrid.local", "PranaGrid Dev Admin", adminPassword, Role.SUPER_ADMIN);
        seedIfConfigured("coordinator@pranagrid.local", "PranaGrid Dev Coordinator", coordinatorPassword, Role.HOSPITAL_COORDINATOR);
        seedIfConfigured("surgeon@pranagrid.local", "PranaGrid Dev Surgeon", surgeonPassword, Role.TRANSPLANT_SURGEON);
        seedIfConfigured("auditor@pranagrid.local", "PranaGrid Dev Auditor", auditorPassword, Role.COMPLIANCE_AUDITOR);
    }

    private void seedIfConfigured(String email, String fullName, String rawPassword, Role role) {
        if (userRepository.existsByEmailIgnoreCase(email)) {
            return;
        }
        if (rawPassword == null || rawPassword.isBlank()) {
            log.info("Skipping dev user seed for {} (env password not set)", email);
            return;
        }
        userRepository.save(new AppUser(
                UUID.randomUUID(), email, fullName, passwordEncoder.encode(rawPassword),
                role, null, true, Instant.now()
        ));
        log.info("Seeded development user {} with role {}", email, role);
    }
}
