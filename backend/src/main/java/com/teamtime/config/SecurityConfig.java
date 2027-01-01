package com.teamtime.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.session.NullAuthenticatedSessionStrategy;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import com.teamtime.security.AuthCookie;
import com.teamtime.security.CookieCsrfMatcher;
import com.teamtime.security.JwtAuthenticationFilter;
import com.teamtime.security.SecurityErrorResponses;
import com.teamtime.security.SpaCsrfTokenRequestHandler;

import java.util.List;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final AuthCookie authCookie;
    private final CookieCsrfMatcher csrfMatcher;
    private final SecurityErrorResponses errorResponses;

    public SecurityConfig(
            JwtAuthenticationFilter jwtAuthenticationFilter,
            AuthCookie authCookie,
            CookieCsrfMatcher csrfMatcher,
            SecurityErrorResponses errorResponses
    ) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.authCookie = authCookie;
        this.csrfMatcher = csrfMatcher;
        this.errorResponses = errorResponses;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                // CSRF yalnızca tarayıcının kendiliğinden gönderdiği oturum çerezi için gerekir. Çerezsiz (Bearer)
                // istekler muaftır; giriş, kayıt ve şifre sıfırlama oturum kullanmaz.
                .csrf(csrf -> csrf
                        .csrfTokenRepository(authCookie.csrfTokenRepository())
                        .csrfTokenRequestHandler(new SpaCsrfTokenRequestHandler())
                        // Oturum durumsuz: token'lı her istek "yeni giriş" sayılıp XSRF-TOKEN silinip yeniden
                        // üretilmesin (paralel istekler ve diğer sekmeler eski değerle 403 alırdı)
                        .sessionAuthenticationStrategy(new NullAuthenticatedSessionStrategy())
                        .requireCsrfProtectionMatcher(csrfMatcher)
                        .ignoringRequestMatchers("/api/login", "/api/register", "/api/auth/register/**", "/api/auth/password/**"))
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint(errorResponses)
                        .accessDeniedHandler(errorResponses))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/api/**").permitAll()
                        .requestMatchers("/api/login", "/api/register", "/api/auth/register/**", "/api/auth/password/**", "/api/users/username-availability", "/api/logout").permitAll()
                        .requestMatchers("/api/media/profile-images/**").permitAll()
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().permitAll())
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(List.of("http://localhost:5173", "http://127.0.0.1:5173"));
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-XSRF-TOKEN"));
        // Oturum çerezi geliştirme kaynaklarından (5173 -> 8085) da gönderilebilsin
        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", configuration);

        return source;
    }
}
