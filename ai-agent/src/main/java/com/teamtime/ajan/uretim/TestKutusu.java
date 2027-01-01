package com.teamtime.ajan.uretim;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Uretilen testleri derleyip calistiran yalitilmis ortam. Gercegi {@link UretilenTestCalistirici} (Docker);
 * ajan testlerinde sahtesi verilir.
 */
public interface TestKutusu {

    enum Sonuc {
        GECTI("gecti"), KALDI("kaldi"), AJAN_HATA("AJAN-HATA"), ATLANDI("atlandi"),
        /** Iki kosuda sonucu degisti ya da ikinci kosuda dogrulanamadi. */
        KARARSIZ("kararsiz");

        private final String ad;

        Sonuc(String ad) {
            this.ad = ad;
        }

        public String ad() {
            return ad;
        }
    }

    /** @param sinif tam sinif adi */
    record TestSonucu(String sinif, String metot, Sonuc sonuc, String mesaj) {
    }

    /**
     * @param derlendi        false ise testler calismamistir, {@code derlemeCiktisi} javac ciktisidir
     * @param kapsam          tam test sinifi adi -> o sinifin JaCoCo exec dosyasi (her sinif ayri JVM)
     * @param hata            derleme disindaki sorun (zaman asimi, Docker yok...); yoksa null
     */
    record Kosu(boolean derlendi, String derlemeCiktisi, List<TestSonucu> testler, Map<String, Path> kapsam, String hata) {
    }

    /**
     * @param testKlasoru yalnizca uretilen test kaynaklarini tasiyan klasor
     */
    Kosu calistir(Path testKlasoru, Duration sure) throws IOException;
}
