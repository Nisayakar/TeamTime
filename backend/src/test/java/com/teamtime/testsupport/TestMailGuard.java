package com.teamtime.testsupport;

import java.util.Map;

import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MapPropertySource;

/**
 * application.properties gerçek SMTP sunucusunu gösterir ve backend/.env'deki mail hesabını okur.
 * Bu sınıf test context'lerinde mail sunucusunu kimsenin dinlemediği yerel bir porta çevirir;
 * böylece mock'lanmamış bir gönderim anında reddedilir ve dışarıya mail gitmez.
 * En yüksek öncelikle eklendiği için .env, ortam değişkenleri, sistem özellikleri ve
 * {@code @TestPropertySource} bu değerleri ezemez.
 * META-INF/spring.factories ile tüm test context'lerine uygulanır.
 */
public class TestMailGuard implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    static final String PROPERTY_SOURCE_ADI = "testMailKorumasi";

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource(PROPERTY_SOURCE_ADI, Map.of(
                "spring.mail.host", "127.0.0.1",
                "spring.mail.port", "1",
                "spring.mail.password", "")));
    }
}
