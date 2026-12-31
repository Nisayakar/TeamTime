package com.teamtime.ajan.uretim;

import java.util.List;

/**
 * Test uretimi adiminin raporlanacak sonucu. Pipeline kararina girmez.
 *
 * @param atlanmaNedeni dolu ise adim test uretmeden bitmistir
 */
public record UretimSonucu(String atlanmaNedeni, List<Hedef> hedefler, List<Dosya> dosyalar,
                           List<TestKutusu.TestSonucu> testler, List<Artis> hedefKapsami, List<Artis> toplamKapsam,
                           List<String> modeller, List<String> notlar, long sureSaniye) {

    /** @param durum "derlendi", "duzeltilip derlendi", "derlenemedi, atildi" ya da "reddedildi" */
    public record Dosya(String yol, String durum, String aciklama) {
    }

    /** Uretilen testlerin gecenleri eklenmeden once ve sonra (kapsanan/toplam). */
    public record Artis(String ad, String dalOnce, String dalSonra, String komutOnce, String komutSonra) {
    }

    public long say(TestKutusu.Sonuc sonuc) {
        return testler.stream().filter(t -> t.sonuc() == sonuc).count();
    }

    public String testOzeti() {
        return testler.size() + " test: " + say(TestKutusu.Sonuc.GECTI) + " gecti, "
                + say(TestKutusu.Sonuc.KALDI) + " kaldi, " + say(TestKutusu.Sonuc.AJAN_HATA) + " AJAN-HATA, "
                + say(TestKutusu.Sonuc.ATLANDI) + " atlandi";
    }
}
