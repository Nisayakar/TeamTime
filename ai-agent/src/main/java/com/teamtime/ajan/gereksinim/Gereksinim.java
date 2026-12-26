package com.teamtime.ajan.gereksinim;

/**
 * @param kaynak  gereksinimin gectigi belge(ler) ya da "uygulama (belgede yok)"
 * @param durum   "uygulandi" ya da "kapsam_disi" (belgede var, uygulamada yok)
 * @param dayanak durumun kaynak koddaki dayanagi
 */
public record Gereksinim(String id, String modul, String aciklama, String kaynak, String durum, String dayanak) {

    public static final String UYGULANDI = "uygulandi";
    public static final String KAPSAM_DISI = "kapsam_disi";

    public boolean uygulandi() {
        return !KAPSAM_DISI.equals(durum);
    }
}
