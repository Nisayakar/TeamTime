package com.teamtime.ajan.uretim;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Collection;
import java.util.List;

/**
 * Uretilen testleri derleyip calistiran yalitilmis ortam. Gercegi {@link UretilenTestCalistirici} (Docker);
 * ajan testlerinde sahtesi verilir.
 */
public interface TestKutusu {

    enum Sonuc {
        GECTI("gecti"), KALDI("kaldi"), AJAN_HATA("AJAN-HATA"), ATLANDI("atlandi");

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
     * @param kapsamDosyasi   JaCoCo exec dosyasi; uretilemediyse null
     * @param hata            derleme disindaki sorun (zaman asimi, Docker yok...); yoksa null
     */
    record Kosu(boolean derlendi, String derlemeCiktisi, List<TestSonucu> testler, Path kapsamDosyasi, String hata) {
    }

    /**
     * @param testKlasoru   yalnizca uretilen test kaynaklarini tasiyan klasor
     * @param haricTestler  "tam.SinifAdi#metot": calistirilmayacak testler
     */
    Kosu calistir(Path testKlasoru, Collection<String> haricTestler, Duration sure) throws IOException;
}
