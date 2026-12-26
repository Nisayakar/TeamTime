package com.teamtime.ajan.karar;

import java.util.List;

/** @param ihlaller bos ise ve sonuc KALDI degilse sorun yok */
public record Kural(String kod, String aciklama, Sonuc sonuc, List<String> ihlaller) {

    public enum Sonuc {
        GECTI, KALDI, UYGULANAMADI
    }
}
