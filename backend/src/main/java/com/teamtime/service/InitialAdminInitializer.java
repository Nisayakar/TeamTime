package com.teamtime.service;

import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import com.teamtime.entity.SystemRole;
import com.teamtime.entity.User;
import com.teamtime.repository.UserRepository;

/**
 * Açılışta ADMIN_EMAIL, ADMIN_USERNAME ve ADMIN_PASSWORD üçü de tanımlıysa ilk yöneticiyi hazırlar:
 * kullanıcı yoksa ADMIN olarak oluşturur, varsa ADMIN yapar (şifresine dokunmaz). Biri eksikse hiçbir şey yapmaz.
 * Şifre ve e-posta loglara yazılmaz.
 */
@Component
@Order(2) // DatabaseMigrationRunner'dan (Order 1) sonra
public class InitialAdminInitializer implements CommandLineRunner {

    private static final Logger LOGGER = LoggerFactory.getLogger(InitialAdminInitializer.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final String adminEmail;
    private final String adminUsername;
    private final String adminPassword;

    public InitialAdminInitializer(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            @Value("${app.admin.email:}") String adminEmail,
            @Value("${app.admin.username:}") String adminUsername,
            @Value("${app.admin.password:}") String adminPassword
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.adminEmail = adminEmail;
        this.adminUsername = adminUsername;
        this.adminPassword = adminPassword;
    }

    @Override
    public void run(String... args) {
        boolean emailSet = !isBlank(adminEmail);
        boolean usernameSet = !isBlank(adminUsername);
        boolean passwordSet = !isBlank(adminPassword);

        if (!emailSet && !usernameSet && !passwordSet) {
            return;
        }

        if (!(emailSet && usernameSet && passwordSet)) {
            LOGGER.warn("İlk yönetici oluşturulmadı: ADMIN_EMAIL, ADMIN_USERNAME ve ADMIN_PASSWORD birlikte tanımlanmalıdır.");
            return;
        }

        try {
            Optional<User> existing = userRepository.findByEmailIgnoreCase(adminEmail.trim());

            if (existing.isPresent()) {
                User user = existing.get();
                user.setSystemRole(SystemRole.ADMIN);
                // Engelli bir yönetici sisteme giremez; ilk yönetici hesabının kilitli kalmaması için engel kalkar.
                user.setBlocked(false);
                userRepository.save(user);
                LOGGER.info("Mevcut kullanıcı (id={}) yönetici yapıldı.", user.getId());
                return;
            }

            if (userRepository.existsByUsernameIgnoreCase(adminUsername.trim())) {
                LOGGER.warn("İlk yönetici oluşturulamadı: ADMIN_USERNAME başka bir kullanıcı tarafından kullanılıyor.");
                return;
            }

            User admin = new User();
            admin.setName("Sistem");
            admin.setSurname("Yöneticisi");
            admin.setUsername(adminUsername.trim());
            admin.setEmail(adminEmail.trim());
            admin.setPassword(passwordEncoder.encode(adminPassword));
            admin.setSystemRole(SystemRole.ADMIN);
            User saved = userRepository.save(admin);
            LOGGER.info("İlk yönetici oluşturuldu (id={}).", saved.getId());
        } catch (RuntimeException exception) {
            // Yönetici hazırlanamaması uygulamanın açılmasını engellememeli
            LOGGER.error("İlk yönetici hazırlanırken hata oluştu.", exception);
        }
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
