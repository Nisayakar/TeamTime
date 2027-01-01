package com.teamtime.security;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.time.LocalDateTime;

import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teamtime.entity.User;
import com.teamtime.exception.AccountBlockedException;
import com.teamtime.repository.UserRepository;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String AUTHORIZATION_HEADER = "Authorization";
    private static final String BEARER_PREFIX = "Bearer ";
    /** Çerezdeki token reddedildiyse 401 yanıtında kullanılacak mesajın istek özniteliği. */
    public static final String REJECTION_ATTRIBUTE = JwtAuthenticationFilter.class.getName() + ".rejection";
    private static final String INVALID_TOKEN_MESSAGE = "Invalid or expired token";

    private final JwtService jwtService;
    private final ObjectMapper objectMapper;
    private final UserRepository userRepository;

    private final AuthCookie authCookie;

    public JwtAuthenticationFilter(
            JwtService jwtService,
            ObjectMapper objectMapper,
            UserRepository userRepository,
            AuthCookie authCookie
    ) {
        this.authCookie = authCookie;
        this.jwtService = jwtService;
        this.objectMapper = objectMapper;
        this.userRepository = userRepository;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        // Önce çerez (tarayıcı), yoksa Authorization başlığı (AI ajanı, testler gibi tarayıcı dışı istemciler)
        String cookieToken = authCookie.read(request);
        String token = cookieToken != null ? cookieToken : extractBearerToken(request);

        if (token != null) {
            String rejection = authenticate(request, token);

            if (rejection != null) {
                if (cookieToken == null) {
                    writeUnauthorizedResponse(request, response, rejection);
                    return;
                }

                // Çerezi tarayıcı her isteğe kendisi ekler ve JavaScript silemez: süresi dolmuş bir çerez giriş
                // ya da çıkış gibi açık uçları kilitlememeli. İstek kimliksiz sürer; korumalı uçlar 401 döner.
                request.setAttribute(REJECTION_ATTRIBUTE, rejection);
            }
        }

        filterChain.doFilter(request, response);
    }

    /** Geçerli token'ın kullanıcısını SecurityContext'e yerleştirir; reddedilirse gerekçeyi döndürür. */
    private String authenticate(HttpServletRequest request, String token) {
        if (!jwtService.validateToken(token)) {
            return INVALID_TOKEN_MESSAGE;
        }

        if (SecurityContextHolder.getContext().getAuthentication() != null) {
            return null;
        }

        Long userId = jwtService.extractUserId(token);

        // Yetki her istekte veritabanından okunur: engellenen veya silinen kullanıcının
        // süresi dolmamış token'ı da hemen geçersiz olur, rol değişikliği anında yansır.
        Optional<User> user = userRepository.findById(userId);

        if (user.isEmpty()) {
            return INVALID_TOKEN_MESSAGE;
        }

        if (user.get().isBlocked()) {
            return AccountBlockedException.MESSAGE;
        }

        UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                userId,
                null,
                List.of(new SimpleGrantedAuthority("ROLE_" + user.get().getSystemRole().name())));
        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));

        SecurityContextHolder.getContext().setAuthentication(authentication);
        return null;
    }

    private String extractBearerToken(HttpServletRequest request) {
        String authorizationHeader = request.getHeader(AUTHORIZATION_HEADER);

        if (authorizationHeader == null || !authorizationHeader.startsWith(BEARER_PREFIX)) {
            return null;
        }

        return authorizationHeader.substring(BEARER_PREFIX.length());
    }

    private void writeUnauthorizedResponse(
            HttpServletRequest request,
            HttpServletResponse response,
            String message
    ) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");

        objectMapper.writeValue(response.getWriter(), java.util.Map.of(
                "timestamp", LocalDateTime.now().toString(),
                "status", HttpServletResponse.SC_UNAUTHORIZED,
                "error", "Unauthorized",
                "message", message,
                "path", request.getRequestURI()
        ));
    }
}
