package com.teamtime.testsupport;

import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Testler şemayı silip yeniden kurar ve tabloları boşaltır. application.properties,
 * backend/.env dosyasını da okuduğu için DB_URL geliştirme veritabanını gösterebilir.
 * Bu sınıf, adı "_test" ile bitmeyen bir veritabanında context açılmasını, veritabanına
 * bağlanılmadan önce engeller. META-INF/spring.factories ile tüm test context'lerine uygulanır.
 */
public class TestDatabaseGuard implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        String url = context.getEnvironment().getProperty("spring.datasource.url", "");
        String address = url.split("\\?", 2)[0];
        String database = address.substring(address.lastIndexOf('/') + 1);

        if (!url.startsWith("jdbc:postgresql:") || !database.endsWith("_test")) {
            throw new IllegalStateException("Testler yalnızca adı \"_test\" ile biten bir PostgreSQL veritabanında "
                    + "çalışır. Şu anki adres: " + address + ". DB_URL ortam değişkenini ayarlayın, örneğin "
                    + "jdbc:postgresql://localhost:5433/teamtime_test");
        }
    }
}
