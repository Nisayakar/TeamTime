package com.teamtime.config;

import java.io.IOException;
import java.util.Collections;

import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.deser.std.StringDeserializer;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * PostgreSQL metin sütunları NUL karakterini saklayamaz; böyle bir değer veritabanı hatasıyla 500 üretirdi.
 * İsteklerdeki NUL tek yerden reddedilir (400): JSON gövdeleri ve istek parametreleri.
 */
@Configuration
public class NulKarakterKorumasi implements WebMvcConfigurer {

    private static final String MESAJ = "Metin alanları NUL karakteri içeremez.";

    @Bean
    Jackson2ObjectMapperBuilderCustomizer nulReddedenMetinOkuyucu() {
        return builder -> builder.deserializerByType(String.class, new StringDeserializer() {
            @Override
            public String deserialize(JsonParser parser, DeserializationContext context) throws IOException {
                String deger = super.deserialize(parser, context);
                if (deger != null && deger.indexOf('\0') >= 0) {
                    throw MismatchedInputException.from(parser, String.class, MESAJ);
                }
                return deger;
            }
        });
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                boolean nulVar = Collections.list(request.getParameterNames()).stream()
                        .flatMap(ad -> java.util.Arrays.stream(request.getParameterValues(ad)))
                        .anyMatch(deger -> deger.indexOf('\0') >= 0);
                if (nulVar) {
                    // GlobalExceptionHandler 400'e çevirir
                    throw new IllegalArgumentException(MESAJ);
                }
                return true;
            }
        });
    }
}
