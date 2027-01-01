package com.teamtime.unit.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teamtime.entity.SystemRole;
import com.teamtime.entity.User;
import com.teamtime.exception.AccountBlockedException;
import com.teamtime.repository.UserRepository;
import com.teamtime.security.AuthCookie;
import com.teamtime.security.JwtAuthenticationFilter;
import com.teamtime.security.JwtService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JwtAuthenticationFilterTests {

    private static final String BELIRTEC = "ornek-belirtec";

    @Mock
    private JwtService jwtServisi;

    @Mock
    private UserRepository kullaniciDeposu;

    @Spy
    private ObjectMapper nesneDonusturucu = new ObjectMapper();

    @Spy
    private AuthCookie oturumCerezi = new AuthCookie(false, 86_400_000L);

    @Mock
    private FilterChain filtreZinciri;

    @InjectMocks
    private JwtAuthenticationFilter filtre;

    private final MockHttpServletRequest istek = new MockHttpServletRequest("GET", "/api/tasks");
    private final MockHttpServletResponse yanit = new MockHttpServletResponse();

    @AfterEach
    void baglamiTemizle() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("geçerli Bearer token ile kullanıcı kimliği SecurityContext'e yerleşir")
    void gecerliBelirtecKullaniciyiYerlestirir() throws ServletException, IOException {
        // Hazırla
        istek.addHeader("Authorization", "Bearer " + BELIRTEC);
        when(jwtServisi.validateToken(BELIRTEC)).thenReturn(true);
        when(jwtServisi.extractUserId(BELIRTEC)).thenReturn(7L);
        when(kullaniciDeposu.findById(7L)).thenReturn(Optional.of(kullanici(7L, SystemRole.USER, false)));

        // Çalıştır
        filtre.doFilter(istek, yanit, filtreZinciri);

        // Kontrol et
        Authentication kimlik = SecurityContextHolder.getContext().getAuthentication();
        assertNotNull(kimlik);
        assertEquals(7L, kimlik.getPrincipal());
        assertTrue(kimlik.isAuthenticated());
        assertEquals(List.of("ROLE_USER"), yetkiler(kimlik));
        assertNotNull(kimlik.getDetails());
        verify(filtreZinciri).doFilter(istek, yanit);
    }

    @Test
    @DisplayName("yönetici kullanıcı ROLE_ADMIN yetkisiyle yerleşir")
    void yoneticiKullaniciAdminYetkisiAlir() throws ServletException, IOException {
        // Hazırla
        istek.addHeader("Authorization", "Bearer " + BELIRTEC);
        when(jwtServisi.validateToken(BELIRTEC)).thenReturn(true);
        when(jwtServisi.extractUserId(BELIRTEC)).thenReturn(3L);
        when(kullaniciDeposu.findById(3L)).thenReturn(Optional.of(kullanici(3L, SystemRole.ADMIN, false)));

        // Çalıştır
        filtre.doFilter(istek, yanit, filtreZinciri);

        // Kontrol et
        Authentication kimlik = SecurityContextHolder.getContext().getAuthentication();
        assertEquals(List.of("ROLE_ADMIN"), yetkiler(kimlik));
        verify(filtreZinciri).doFilter(istek, yanit);
    }

    @Test
    @DisplayName("rolü boş kayıt ROLE_USER sayılır")
    void rolsuzKullaniciUserYetkisiAlir() throws ServletException, IOException {
        // Hazırla
        User rolsuz = kullanici(4L, SystemRole.USER, false);
        rolsuz.setSystemRole(null);
        istek.addHeader("Authorization", "Bearer " + BELIRTEC);
        when(jwtServisi.validateToken(BELIRTEC)).thenReturn(true);
        when(jwtServisi.extractUserId(BELIRTEC)).thenReturn(4L);
        when(kullaniciDeposu.findById(4L)).thenReturn(Optional.of(rolsuz));

        // Çalıştır
        filtre.doFilter(istek, yanit, filtreZinciri);

        // Kontrol et
        assertEquals(List.of("ROLE_USER"), yetkiler(SecurityContextHolder.getContext().getAuthentication()));
    }

    @Test
    @DisplayName("engelli kullanıcının token'ı 401 alır ve zincir devam etmez")
    void engelliKullaniciReddedilir() throws ServletException, IOException {
        // Hazırla
        istek.addHeader("Authorization", "Bearer " + BELIRTEC);
        when(jwtServisi.validateToken(BELIRTEC)).thenReturn(true);
        when(jwtServisi.extractUserId(BELIRTEC)).thenReturn(5L);
        when(kullaniciDeposu.findById(5L)).thenReturn(Optional.of(kullanici(5L, SystemRole.USER, true)));

        // Çalıştır
        filtre.doFilter(istek, yanit, filtreZinciri);

        // Kontrol et
        assertEquals(401, yanit.getStatus());
        assertTrue(yanit.getContentAsString().contains(AccountBlockedException.MESSAGE));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        verifyNoInteractions(filtreZinciri);
    }

    @Test
    @DisplayName("silinmiş kullanıcının token'ı 401 alır ve zincir devam etmez")
    void silinmisKullaniciReddedilir() throws ServletException, IOException {
        // Hazırla
        istek.addHeader("Authorization", "Bearer " + BELIRTEC);
        when(jwtServisi.validateToken(BELIRTEC)).thenReturn(true);
        when(jwtServisi.extractUserId(BELIRTEC)).thenReturn(6L);
        when(kullaniciDeposu.findById(6L)).thenReturn(Optional.empty());

        // Çalıştır
        filtre.doFilter(istek, yanit, filtreZinciri);

        // Kontrol et
        assertEquals(401, yanit.getStatus());
        assertTrue(yanit.getContentAsString().contains("Invalid or expired token"));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        verifyNoInteractions(filtreZinciri);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"Basic abc", "bearer abc", "Bearer", "abc"})
    @DisplayName("token yoksa veya başlık Bearer ile başlamıyorsa bağlam boş kalır")
    void belirtecYoksaBaglamBosKalir(String baslik) throws ServletException, IOException {
        // Hazırla
        if (baslik != null) {
            istek.addHeader("Authorization", baslik);
        }

        // Çalıştır
        filtre.doFilter(istek, yanit, filtreZinciri);

        // Kontrol et
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        verify(filtreZinciri).doFilter(istek, yanit);
        verifyNoInteractions(jwtServisi);
    }

    @ParameterizedTest
    @ValueSource(strings = {BELIRTEC, ""})
    @DisplayName("geçersiz token 401 döndürür, bağlam boş kalır ve zincir devam etmez")
    void gecersizBelirtecReddedilir(String belirtec) throws ServletException, IOException {
        // Hazırla
        istek.addHeader("Authorization", "Bearer " + belirtec);
        when(jwtServisi.validateToken(belirtec)).thenReturn(false);

        // Çalıştır
        filtre.doFilter(istek, yanit, filtreZinciri);

        // Kontrol et
        assertEquals(401, yanit.getStatus());
        assertTrue(yanit.getContentType().startsWith("application/json"));
        assertTrue(yanit.getContentAsString().contains("Invalid or expired token"));
        assertTrue(yanit.getContentAsString().contains("/api/tasks"));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        verifyNoInteractions(filtreZinciri);
    }

    @Test
    @DisplayName("bağlamda kimlik varsa üzerine yazılmaz")
    void mevcutKimlikKorunur() throws ServletException, IOException {
        // Hazırla
        Authentication mevcut = new UsernamePasswordAuthenticationToken(99L, null, List.of());
        SecurityContextHolder.getContext().setAuthentication(mevcut);
        istek.addHeader("Authorization", "Bearer " + BELIRTEC);
        when(jwtServisi.validateToken(BELIRTEC)).thenReturn(true);

        // Çalıştır
        filtre.doFilter(istek, yanit, filtreZinciri);

        // Kontrol et
        assertSame(mevcut, SecurityContextHolder.getContext().getAuthentication());
        verify(filtreZinciri).doFilter(istek, yanit);
        verifyNoInteractions(kullaniciDeposu);
    }

    @Test
    @DisplayName("oturum çerezindeki token ile kimlik doğrulanır ve Bearer başlığından önce gelir")
    void cerezdekiBelirtecOnceKullanilir() throws ServletException, IOException {
        // Hazırla
        istek.setCookies(new Cookie(AuthCookie.NAME, BELIRTEC));
        istek.addHeader("Authorization", "Bearer baska-belirtec");
        when(jwtServisi.validateToken(BELIRTEC)).thenReturn(true);
        when(jwtServisi.extractUserId(BELIRTEC)).thenReturn(7L);
        when(kullaniciDeposu.findById(7L)).thenReturn(Optional.of(kullanici(7L, SystemRole.USER, false)));

        // Çalıştır
        filtre.doFilter(istek, yanit, filtreZinciri);

        // Kontrol et
        assertEquals(7L, SecurityContextHolder.getContext().getAuthentication().getPrincipal());
        verify(filtreZinciri).doFilter(istek, yanit);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @DisplayName("boş oturum çerezi yok sayılır ve Bearer başlığı kullanılır")
    void bosCerezdeBearerKullanilir(String deger) throws ServletException, IOException {
        // Hazırla
        istek.setCookies(new Cookie("baska", "x"), new Cookie(AuthCookie.NAME, deger));
        istek.addHeader("Authorization", "Bearer " + BELIRTEC);
        when(jwtServisi.validateToken(BELIRTEC)).thenReturn(true);
        when(jwtServisi.extractUserId(BELIRTEC)).thenReturn(7L);
        when(kullaniciDeposu.findById(7L)).thenReturn(Optional.of(kullanici(7L, SystemRole.USER, false)));

        // Çalıştır
        filtre.doFilter(istek, yanit, filtreZinciri);

        // Kontrol et
        assertNotNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    @DisplayName("geçersiz çerez isteği kesmez: kimliksiz sürer ve 401 gerekçesi isteğe yazılır")
    void gecersizCerezKimliksizSurer() throws ServletException, IOException {
        // Hazırla
        istek.setCookies(new Cookie(AuthCookie.NAME, BELIRTEC));
        when(jwtServisi.validateToken(BELIRTEC)).thenReturn(false);

        // Çalıştır
        filtre.doFilter(istek, yanit, filtreZinciri);

        // Kontrol et
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        assertEquals("Invalid or expired token", istek.getAttribute(JwtAuthenticationFilter.REJECTION_ATTRIBUTE));
        verify(filtreZinciri).doFilter(istek, yanit);
    }

    @Test
    @DisplayName("engelli kullanıcının çerezi kimlik sağlamaz ve engel mesajı isteğe yazılır")
    void engelliKullanicininCereziKimlikSaglamaz() throws ServletException, IOException {
        // Hazırla
        istek.setCookies(new Cookie(AuthCookie.NAME, BELIRTEC));
        when(jwtServisi.validateToken(BELIRTEC)).thenReturn(true);
        when(jwtServisi.extractUserId(BELIRTEC)).thenReturn(5L);
        when(kullaniciDeposu.findById(5L)).thenReturn(Optional.of(kullanici(5L, SystemRole.USER, true)));

        // Çalıştır
        filtre.doFilter(istek, yanit, filtreZinciri);

        // Kontrol et
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        assertEquals(AccountBlockedException.MESSAGE,
                istek.getAttribute(JwtAuthenticationFilter.REJECTION_ATTRIBUTE));
    }

    private User kullanici(Long id, SystemRole rol, boolean engelli) {
        User kullanici = new User(id, "Ali", "Veli", "ali" + id + "@ornek.com", "sifreli");
        kullanici.setSystemRole(rol);
        kullanici.setBlocked(engelli);
        return kullanici;
    }

    private List<String> yetkiler(Authentication kimlik) {
        return kimlik.getAuthorities().stream().map(yetki -> yetki.getAuthority()).toList();
    }
}
