package com.teamtime.ajan.llm;

public interface LlmSaglayici {

    String ad();

    /** Modelin urettigi metni dondurur. Hata mesajlarinda gizli deger bulunmaz. */
    String sor(String istem) throws LlmHatasi;

    final class LlmHatasi extends Exception {
        public LlmHatasi(String mesaj) {
            super(mesaj);
        }
    }
}
