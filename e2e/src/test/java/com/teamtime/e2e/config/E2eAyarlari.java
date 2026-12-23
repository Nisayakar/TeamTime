package com.teamtime.e2e.config;

/** Test ortamı adresleri; hepsi ortam değişkeniyle değiştirilebilir. */
public final class E2eAyarlari {

    /** Tarayıcının (selenium konteyneri) uygulamaya ulaştığı adres: compose ağındaki frontend. */
    public static final String UYGULAMA_URL = al("E2E_BASE_URL", "http://frontend");
    /** Testlerin (ana makine) Selenium'a bağlandığı adres. */
    public static final String SELENIUM_URL = al("SELENIUM_URL", "http://localhost:4455/wd/hub");
    /** Testlerin (ana makine) Mailpit API'sine ulaştığı adres. */
    public static final String MAILPIT_URL = al("MAILPIT_URL", "http://localhost:8026");
    /** Testlerin (ana makine) kullanıcı hazırlamak için çağırdığı API (frontend nginx /api'yi iletir). */
    public static final String API_URL = al("E2E_API_URL", "http://localhost:3100/api");

    /** e2e ortamındaki ilk yönetici (docker-compose.yml ADMIN_EMAIL değeriyle aynı). */
    public static final String YONETICI_EPOSTA = al("E2E_ADMIN_EMAIL", "e2e-admin@teamtime.local");
    /** e2e ortamındaki ilk yöneticinin kullanıcı adı (docker-compose.yml ADMIN_USERNAME değeriyle aynı). */
    public static final String YONETICI_KULLANICI_ADI = al("E2E_ADMIN_USERNAME", "e2e_admin");

    private E2eAyarlari() {
    }

    private static String al(String ad, String varsayilan) {
        String deger = System.getenv(ad);
        String sonuc = (deger == null || deger.isBlank()) ? varsayilan : deger.trim();
        return sonuc.endsWith("/") ? sonuc.substring(0, sonuc.length() - 1) : sonuc;
    }

    /**
     * Yönetici şifresi koda ve loga yazılmaz; run.sh e2e/.env dosyasından E2E_ADMIN_PASSWORD olarak verir.
     * Tanımlı değilse yönetici testleri anlaşılır bir hatayla durur.
     */
    public static String yoneticiSifresi() {
        String deger = System.getenv("E2E_ADMIN_PASSWORD");
        if (deger == null || deger.isBlank()) {
            throw new IllegalStateException(
                    "E2E_ADMIN_PASSWORD tanımlı değil. Testleri e2e/run.sh ile çalıştırın (şifreyi e2e/.env'den okur).");
        }
        return deger;
    }
}
