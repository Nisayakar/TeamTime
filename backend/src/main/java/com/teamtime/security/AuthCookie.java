package com.teamtime.security;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Oturum çerezi. JWT tarayıcıya yalnızca bununla verilir: HttpOnly olduğu için sayfadaki JavaScript
 * (dolayısıyla bir XSS açığı) token'ı okuyamaz.
 */
@Component
public class AuthCookie {

    public static final String NAME = "teamtime_token";
    private static final String PATH = "/api";

    private final boolean secure;
    private final Duration maxAge;

    public AuthCookie(
            @Value("${app.security.cookie.secure:false}") boolean secure,
            @Value("${jwt.expiration}") long jwtExpiration
    ) {
        this.secure = secure;
        this.maxAge = Duration.ofMillis(jwtExpiration);
    }

    /** Set-Cookie değeri: token'ı JWT ile aynı ömürle saklar. */
    public String create(String token) {
        return build(token, maxAge);
    }

    /** Set-Cookie değeri: çerezi siler (Max-Age=0). */
    public String clear() {
        return build("", Duration.ZERO);
    }

    /**
     * CSRF token deposu. XSRF-TOKEN çerezi bilerek okunabilir: arayüz değerini X-XSRF-TOKEN başlığında
     * geri gönderir. SameSite ve Secure oturum çereziyle aynıdır.
     */
    public CsrfTokenRepository csrfTokenRepository() {
        CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setCookieCustomizer(cookie -> {
            cookie.sameSite("Strict");
            if (secure) {
                cookie.secure(true);
            }
        });
        return repository;
    }

    /** İstekteki token; çerez yoksa ya da boşsa null. */
    public String read(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();

        if (cookies == null) {
            return null;
        }

        for (Cookie cookie : cookies) {
            if (NAME.equals(cookie.getName()) && cookie.getValue() != null && !cookie.getValue().isBlank()) {
                return cookie.getValue();
            }
        }

        return null;
    }

    private String build(String value, Duration age) {
        return ResponseCookie.from(NAME, value)
                .httpOnly(true)
                .secure(secure)
                .sameSite("Strict")
                .path(PATH)
                .maxAge(age)
                .build()
                .toString();
    }
}
