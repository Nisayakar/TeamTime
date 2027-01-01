package com.teamtime.security;

import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.HttpServletRequest;

/**
 * CSRF yalnızca tarayıcının kendiliğinden gönderdiği oturum çerezi için gerekir: durumu değiştiren
 * (GET/HEAD/TRACE/OPTIONS dışı) ve oturum çerezi taşıyan istekler korunur. Çerezsiz (Bearer) istekler muaftır.
 */
@Component
public class CookieCsrfMatcher implements RequestMatcher {

    private final AuthCookie authCookie;

    public CookieCsrfMatcher(AuthCookie authCookie) {
        this.authCookie = authCookie;
    }

    @Override
    public boolean matches(HttpServletRequest request) {
        return CsrfFilter.DEFAULT_CSRF_MATCHER.matches(request) && authCookie.read(request) != null;
    }
}
