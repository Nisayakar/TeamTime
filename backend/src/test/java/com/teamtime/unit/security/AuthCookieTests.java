package com.teamtime.unit.security;

import com.teamtime.security.AuthCookie;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthCookieTests {

    @Test
    @DisplayName("oturum çerezi HttpOnly, SameSite=Strict, Path=/api ve JWT ömrü kadar Max-Age taşır")
    void cerezOznitelikleri() {
        String cerez = new AuthCookie(false, 86_400_000L).create("belirtec");

        assertTrue(cerez.startsWith(AuthCookie.NAME + "=belirtec;"), cerez);
        assertTrue(cerez.contains("; HttpOnly"), cerez);
        assertTrue(cerez.contains("; SameSite=Strict"), cerez);
        assertTrue(cerez.contains("; Path=/api"), cerez);
        assertTrue(cerez.contains("; Max-Age=86400"), cerez);
        assertFalse(cerez.contains("Secure"), cerez);
    }

    @Test
    @DisplayName("AUTH_COOKIE_SECURE açıkken çerez Secure bayrağı taşır")
    void secureAyari() {
        AuthCookie cerez = new AuthCookie(true, 1000L);

        assertTrue(cerez.create("b").contains("; Secure"));
        assertTrue(cerez.clear().contains("; Secure"));
    }

    @Test
    @DisplayName("silme çerezi boş değer ve Max-Age=0 taşır")
    void silmeCerezi() {
        String cerez = new AuthCookie(false, 86_400_000L).clear();

        assertTrue(cerez.startsWith(AuthCookie.NAME + "=;"), cerez);
        assertTrue(cerez.contains("; Max-Age=0"), cerez);
        assertTrue(cerez.contains("; Path=/api"), cerez);
    }

    @Test
    @DisplayName("istekten yalnızca adı eşleşen dolu çerez okunur")
    void okuma() {
        AuthCookie cerez = new AuthCookie(false, 1000L);
        MockHttpServletRequest istek = new MockHttpServletRequest();
        assertNull(cerez.read(istek));

        istek.setCookies(new Cookie("XSRF-TOKEN", "x"));
        assertNull(cerez.read(istek));

        istek.setCookies(new Cookie("XSRF-TOKEN", "x"), new Cookie(AuthCookie.NAME, "belirtec"));
        assertEquals("belirtec", cerez.read(istek));
    }
}
