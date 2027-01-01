package com.teamtime.ajan.uretim;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Son uretimin insan onayina sunulan sonucu: {@code ai-agent/target/uretim-adaylari/aday.json} ve yanindaki
 * test dosyalari. Yerel onay komutu ve Actions'taki PR isi yalnizca bunu okur.
 */
public record AdayListesi(List<String> modeller, List<String> hedefler, String testOzeti,
                          List<UretimSonucu.Dosya> dosyalar, List<TestKutusu.TestSonucu> testler,
                          List<UretimSonucu.Aday> adaylar, List<UretimSonucu.Artis> toplamKapsam) {

    public static final String KLASOR = "ai-agent/target/uretim-adaylari";
    static final String DOSYA = "aday.json";

    /** Aday yoksa hicbir sey yazilmaz. */
    static void yaz(Path kok, UretimSonucu s) throws IOException {
        if (s.adaylar().isEmpty()) {
            return;
        }
        Path klasor = Files.createDirectories(kok.resolve(KLASOR));
        new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT).writeValue(klasor.resolve(DOSYA).toFile(),
                new AdayListesi(s.modeller(), s.hedefler().stream().map(Hedef::kimlik).toList(), s.testOzeti(),
                        s.dosyalar(), s.testler(), s.adaylar(), s.toplamKapsam()));
    }

    /** @return null: son uretimde onaya uygun test yok */
    static AdayListesi oku(Path kok) throws IOException {
        Path dosya = kok.resolve(KLASOR).resolve(DOSYA);
        return Files.isRegularFile(dosya) ? new ObjectMapper().readValue(dosya.toFile(), AdayListesi.class) : null;
    }
}
