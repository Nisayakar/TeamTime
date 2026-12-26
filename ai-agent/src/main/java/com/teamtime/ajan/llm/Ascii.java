package com.teamtime.ajan.llm;

import java.text.Normalizer;

/** Rapor metinleri ASCII Turkce tutulur. */
public final class Ascii {

    private Ascii() {
    }

    public static String cevir(String metin) {
        String s = metin.replace('ı', 'i').replace('İ', 'I');
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .replaceAll("[‘’]", "'").replaceAll("[“”]", "\"")
                .replaceAll("[–—]", "-").replaceAll("[^\\x20-\\x7E\\n]", " ");
    }
}
