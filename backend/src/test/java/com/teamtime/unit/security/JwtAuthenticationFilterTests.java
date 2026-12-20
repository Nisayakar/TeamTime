package com.teamtime.unit.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teamtime.security.JwtAuthenticationFilter;
import com.teamtime.security.JwtService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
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

    @Spy
    private ObjectMapper nesneDonusturucu = new ObjectMapper();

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

        // Çalıştır
        filtre.doFilter(istek, yanit, filtreZinciri);

        // Kontrol et
        Authentication kimlik = SecurityContextHolder.getContext().getAuthentication();
        assertNotNull(kimlik);
        assertEquals(7L, kimlik.getPrincipal());
        assertTrue(kimlik.isAuthenticated());
        assertTrue(kimlik.getAuthorities().isEmpty());
        assertNotNull(kimlik.getDetails());
        verify(filtreZinciri).doFilter(istek, yanit);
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
    }
}
