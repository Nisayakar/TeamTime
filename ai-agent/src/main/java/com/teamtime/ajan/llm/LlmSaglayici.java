package com.teamtime.ajan.llm;

public interface LlmSaglayici {

    String ad();

    /** Modelin urettigi metni dondurur. Hata mesajlarinda gizli deger bulunmaz. */
    String sor(String istem) throws LlmHatasi;

    /** Sistem promptunu ayri alan olarak gonderemeyen saglayici icin istemin basina eklenir. */
    default String sor(String sistem, String istem) throws LlmHatasi {
        return sor(sistem + "\n\n" + istem);
    }

    /** Sistem promptu + istem icin karakter siniri; kucuk baglam pencereli saglayici daha dar istem ister. */
    default int istemSiniri() {
        return Integer.MAX_VALUE;
    }

    final class LlmHatasi extends Exception {
        public LlmHatasi(String mesaj) {
            super(mesaj);
        }
    }
}
