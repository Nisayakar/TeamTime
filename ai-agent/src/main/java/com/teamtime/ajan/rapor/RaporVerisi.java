package com.teamtime.ajan.rapor;

import com.teamtime.ajan.KabulEdilenSilmeler;
import com.teamtime.ajan.TestEnvanteri;
import com.teamtime.ajan.gereksinim.GereksinimEslestirici;
import com.teamtime.ajan.kapsam.Sayac;
import com.teamtime.ajan.kesif.KesifSonucu;
import com.teamtime.ajan.karar.Kural;
import com.teamtime.ajan.llm.Yorum;

import java.util.List;
import java.util.Map;

/** Uc rapor biciminin (md, html, json) ortak verisi. */
public record RaporVerisi(String olusturma, String karsilastirma, List<String> uyarilar,
                          Map<String, Map<String, Double>> yuzdeler, Map<String, Map<String, Sayac>> sayaclar,
                          List<Satir> hicKapsanmayan, List<Satir> kismen, List<Satir> unitTestiOlmayan,
                          List<Degisen> degisenTestEdilmemis, List<Uc> endpointler,
                          List<TestEnvanteri.Degisiklik> testDegisiklikleri,
                          List<KabulEdilenSilmeler.Kabul> kabulEdilenSilmeler, List<String> gerileyenler,
                          FrontendBolumu frontend, Llm llm, List<Kural> kurallar, Map<String, Iz> metotlar,
                          GereksinimEslestirici.Sonuc gereksinim, KesifSonucu kesif) {

    public record Satir(String id, String yer, String durum, String unitDurumu, double komutYuzdesi) {
    }

    public record Degisen(String id, String yer, String tur, String aciklama) {
    }

    public record Uc(String http, String yol, String metot, String durum, String unitDurumu) {
    }

    public record FrontendBolumu(boolean var, String aciklama, List<FrontendDosya> dosyalar) {
    }

    public record FrontendDosya(String yol, double satirYuzdesi, List<String> fonksiyonlar) {
    }

    public record Llm(List<String> kullanilan, List<String> notlar, int gonderilmeyen, Map<String, Yorum> yorumlar) {
    }

    /** Sonraki kosunun karsilastiracagi metot izi; frontend dosyasinda komut=satir, dal=fonksiyon. */
    public record Iz(Sayac komut, Sayac dal, Sayac unitKomut, Sayac unitDal) {
    }
}
