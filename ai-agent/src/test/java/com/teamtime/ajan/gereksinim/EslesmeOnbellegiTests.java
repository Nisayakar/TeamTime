package com.teamtime.ajan.gereksinim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EslesmeOnbellegiTests {

    private static final TestListesi.Test BIR = new TestListesi.Test("A#bir", "");
    private static final TestListesi.Test IKI = new TestListesi.Test("A#iki", "");

    @TempDir
    Path klasor;

    @Test
    void ozetSiradanBagimsizdirVeGirdiDegisinceDegisir() {
        assertEquals(EslesmeOnbellegi.ozet(List.of(), List.of(BIR, IKI)),
                EslesmeOnbellegi.ozet(List.of(), List.of(IKI, BIR)));
        assertNotEquals(EslesmeOnbellegi.ozet(List.of(), List.of(BIR)),
                EslesmeOnbellegi.ozet(List.of(), List.of(BIR, IKI)));
    }

    @Test
    void kayitYalnizcaAyniOzetleOkunur() throws IOException {
        var onbellek = new EslesmeOnbellegi(klasor.resolve("o.json"));
        onbellek.yaz("abc", "model", Map.of("FG-01", List.of("A#bir")));

        assertEquals(List.of("A#bir"), onbellek.oku("abc").orElseThrow().eslesmeler().get("FG-01"));
        assertTrue(onbellek.oku("baska").isEmpty());
    }
}
