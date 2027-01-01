package com.teamtime.unit.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teamtime.security.AuthCookie;
import com.teamtime.security.CookieCsrfMatcher;
import com.teamtime.security.JwtAuthenticationFilter;
import com.teamtime.security.SecurityErrorResponses;
import com.teamtime.security.SpaCsrfTokenRequestHandler;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.DefaultCsrfToken;
import org.springframework.security.web.csrf.MissingCsrfTokenException;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CsrfKorumasiTests {

    private final AuthCookie oturumCerezi = new AuthCookie(false, 1000L);
    private final CsrfToken token = new DefaultCsrfToken("X-XSRF-TOKEN", "_csrf", "ham-deger");

    private static MockHttpServletRequest istek(String metot, boolean oturumCerezli) {
        MockHttpServletRequest istek = new MockHttpServletRequest(metot, "/api/teams");
        if (oturumCerezli) {
            istek.setCookies(new Cookie(AuthCookie.NAME, "belirtec"));
        }
        return istek;
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "DELETE", "PATCH"})
    @DisplayName("oturum çerezi taşıyan değişiklik istekleri korunur")
    void cerezliDegisiklikKorunur(String metot) {
        assertTrue(new CookieCsrfMatcher(oturumCerezi).matches(istek(metot, true)));
    }

    @Test
    @DisplayName("okuma istekleri ve çerezsiz (Bearer) istekler muaftır")
    void muafIstekler() {
        CookieCsrfMatcher eslestirici = new CookieCsrfMatcher(oturumCerezi);

        assertFalse(eslestirici.matches(istek("GET", true)));
        assertFalse(eslestirici.matches(istek("OPTIONS", true)));
        assertFalse(eslestirici.matches(istek("POST", false)));
    }

    @Test
    @DisplayName("başlıktaki ham değer olduğu gibi okunur ve token hemen yüklenir")
    void basliktanHamDeger() {
        SpaCsrfTokenRequestHandler isleyici = new SpaCsrfTokenRequestHandler();
        MockHttpServletRequest istek = istek("POST", true);
        istek.addHeader("X-XSRF-TOKEN", "ham-deger");
        AtomicInteger yukleme = new AtomicInteger();

        isleyici.handle(istek, new MockHttpServletResponse(), () -> {
            yukleme.incrementAndGet();
            return token;
        });

        assertTrue(yukleme.get() > 0);
        assertEquals("ham-deger", isleyici.resolveCsrfTokenValue(istek, token));
    }

    @Test
    @DisplayName("form parametresindeki maskelenmemiş değer kabul edilmez")
    void parametreMaskeliOkunur() {
        MockHttpServletRequest istek = istek("POST", true);
        istek.addParameter("_csrf", "ham-deger");

        String deger = new SpaCsrfTokenRequestHandler().resolveCsrfTokenValue(istek, token);

        assertFalse("ham-deger".equals(deger));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("XSRF-TOKEN çerezi okunabilir, SameSite=Strict ve ayara göre Secure olur")
    void csrfCerezi(boolean secure) {
        CsrfTokenRepository depo = new AuthCookie(secure, 1000L).csrfTokenRepository();
        MockHttpServletRequest istek = new MockHttpServletRequest();
        MockHttpServletResponse yanit = new MockHttpServletResponse();

        depo.saveToken(depo.generateToken(istek), istek, yanit);

        jakarta.servlet.http.Cookie cerez = yanit.getCookie("XSRF-TOKEN");
        assertFalse(cerez.isHttpOnly());
        assertEquals("Strict", cerez.getAttribute("SameSite"));
        assertEquals(secure, cerez.getSecure());
    }

    @Test
    @DisplayName("CSRF hatası Türkçe mesajla, diğer yetki hataları 'Access denied.' ile 403 döner")
    void yetkiHatasiYanitlari() throws IOException {
        SecurityErrorResponses yanitlar = new SecurityErrorResponses(new ObjectMapper());
        MockHttpServletResponse csrf = new MockHttpServletResponse();
        MockHttpServletResponse yetki = new MockHttpServletResponse();

        yanitlar.handle(istek("POST", true), csrf, new MissingCsrfTokenException("x"));
        yanitlar.handle(istek("GET", true), yetki, new AccessDeniedException("x"));

        assertEquals(403, csrf.getStatus());
        assertTrue(csrf.getContentAsString().contains(SecurityErrorResponses.CSRF_MESSAGE));
        assertEquals(403, yetki.getStatus());
        assertTrue(yetki.getContentAsString().contains("Access denied."));
    }

    @Test
    @DisplayName("401 yanıtı çerezdeki token'ın reddedilme gerekçesini korur")
    void kimlikHatasiYaniti() throws IOException {
        SecurityErrorResponses yanitlar = new SecurityErrorResponses(new ObjectMapper());
        MockHttpServletResponse gerekcesiz = new MockHttpServletResponse();
        MockHttpServletResponse gerekceli = new MockHttpServletResponse();
        MockHttpServletRequest reddedilen = istek("GET", true);
        reddedilen.setAttribute(JwtAuthenticationFilter.REJECTION_ATTRIBUTE, "Invalid or expired token");

        yanitlar.commence(istek("GET", false), gerekcesiz, new BadCredentialsException("x"));
        yanitlar.commence(reddedilen, gerekceli, new BadCredentialsException("x"));

        assertEquals(401, gerekcesiz.getStatus());
        assertTrue(gerekcesiz.getContentAsString().contains("\"Unauthorized\""));
        assertTrue(gerekceli.getContentAsString().contains("Invalid or expired token"));
    }
}
