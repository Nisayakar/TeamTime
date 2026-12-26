package com.teamtime.unit.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import com.teamtime.config.NulKarakterKorumasi;

class NulKarakterKorumasiTests {

    /** Customizer bean'i paket dışından erişilemez; Spring'in yaptığı gibi context üzerinden alınır. */
    private static ObjectMapper jsonOkuyucu() {
        try (var context = new org.springframework.context.annotation.AnnotationConfigApplicationContext(
                NulKarakterKorumasi.class)) {
            Jackson2ObjectMapperBuilder builder = new Jackson2ObjectMapperBuilder();
            context.getBean(org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer.class)
                    .customize(builder);
            return builder.build();
        }
    }

    private static HandlerInterceptor araKatman() {
        class Kayit extends InterceptorRegistry {
            List<Object> liste() {
                return getInterceptors();
            }
        }
        Kayit kayit = new Kayit();
        new NulKarakterKorumasi().addInterceptors(kayit);
        return (HandlerInterceptor) kayit.liste().get(0);
    }

    @Test
    @DisplayName("JSON metninde NUL reddedilir, diğer değerler aynen okunur")
    void jsonMetni() throws Exception {
        ObjectMapper okuyucu = jsonOkuyucu();

        assertEquals("abc", okuyucu.readValue("\"abc\"", String.class));
        assertNull(okuyucu.readValue("null", String.class));
        assertThrows(MismatchedInputException.class, () -> okuyucu.readValue("\"a\\u0000b\"", String.class));
    }

    @Test
    @DisplayName("İstek parametresinde NUL reddedilir, temiz istek geçer")
    void istekParametresi() throws Exception {
        HandlerInterceptor araKatman = araKatman();
        MockHttpServletRequest temiz = new MockHttpServletRequest();
        temiz.addParameter("query", "ali");
        MockHttpServletRequest nullu = new MockHttpServletRequest();
        nullu.addParameter("query", "ali", "a\u0000b");

        assertTrue(araKatman.preHandle(temiz, new MockHttpServletResponse(), new Object()));
        assertThrows(IllegalArgumentException.class,
                () -> araKatman.preHandle(nullu, new MockHttpServletResponse(), new Object()));
    }
}
